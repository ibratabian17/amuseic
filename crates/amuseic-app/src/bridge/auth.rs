use super::page::mock_playlists_list;
use super::qobject;
use super::state::{
    current_locale, is_mock_auth_enabled, log_error, log_info, mark_session_boot_ready,
    mock_auth_state, mock_pins_state, set_shared_locale, set_shared_storefront, shared_client,
    shared_controller, shared_hls_backend, shared_runtime, shared_storekit,
    sync_storefront_supported_languages,
};
use amuseic_api::client::AmpClient;
use amuseic_api::endpoints;
use amuseic_api::pins::{self, PinResultStatus, PollConfig};
use amuseic_core::models::PinItem;
use amuseic_musickit::library_store::LibraryDetailKind;
use amuseic_musickit::storekit::{AuthorizationStatus, StoreKit};
use cxx_qt::Threading;
use cxx_qt_lib::QString;
use serde::Deserialize;
use std::collections::HashSet;
use std::path::PathBuf;
use std::pin::Pin;
use std::process::Command;
use std::sync::{Arc, Mutex, OnceLock};

fn apple_account_2fa_sender() -> &'static Mutex<Option<std::sync::mpsc::Sender<String>>> {
    static TX: OnceLock<Mutex<Option<std::sync::mpsc::Sender<String>>>> = OnceLock::new();
    TX.get_or_init(|| Mutex::new(None))
}

type PlaylistAddKey = (String, Vec<String>);
type LibraryAddKey = (String, String);

fn in_flight_playlist_adds() -> &'static Mutex<HashSet<PlaylistAddKey>> {
    static SET: OnceLock<Mutex<HashSet<PlaylistAddKey>>> = OnceLock::new();
    SET.get_or_init(|| Mutex::new(HashSet::new()))
}

struct InFlightPlaylistAddGuard {
    key: PlaylistAddKey,
}

impl Drop for InFlightPlaylistAddGuard {
    fn drop(&mut self) {
        if let Ok(mut set) = in_flight_playlist_adds().lock() {
            set.remove(&self.key);
        }
    }
}

fn in_flight_library_adds() -> &'static Mutex<HashSet<LibraryAddKey>> {
    static SET: OnceLock<Mutex<HashSet<LibraryAddKey>>> = OnceLock::new();
    SET.get_or_init(|| Mutex::new(HashSet::new()))
}

struct InFlightLibraryAddGuard {
    key: LibraryAddKey,
}

impl Drop for InFlightLibraryAddGuard {
    fn drop(&mut self) {
        if let Ok(mut set) = in_flight_library_adds().lock() {
            set.remove(&self.key);
        }
    }
}

#[derive(Debug, Deserialize)]
struct AuthHelperOutput {
    status: String,
    #[serde(rename = "userToken")]
    user_token: Option<String>,
    restricted: Option<bool>,
    cid: Option<String>,
}

pub struct AuthBridgeRust {
    pub(super) is_authenticated: bool,
    pub(super) authorization_status: i32,
    pub(super) auth_busy: bool,
    pub(super) apple_store_needs_2fa: bool,
    pub(super) auth_error: QString,
    pub(super) storefront: QString,
    pub(super) language: QString,
    pub(super) user_display_name: QString,
    pub(super) user_handle: QString,
    pub(super) user_avatar_url: QString,
    pub(super) has_subscription: bool,
    pub(super) pins_json: QString,
    pub(super) playlists_json: QString,
    pub(super) max_pins_reached: bool,
    pub(super) library_revision: i32,
    pub(super) library_sync_active: bool,
    pub(super) library_sync_stage: QString,
    pub(super) library_sync_progress: f64,
    pub(super) library_sync_completed_steps: i32,
    pub(super) library_sync_total_steps: i32,
    pub(super) library_sync_last_unix: i64,
    pub(super) library_sync_error: QString,
    pub(super) social_profile_editor_json: QString,
    pub(super) social_badging_json: QString,
    pub(super) social_busy: bool,
    pub(super) social_status_message: QString,
    pub(super) social_revision: i32,
    pub(super) social_search_results_json: QString,
    pub(super) social_search_busy: bool,
    pub(super) playlist_search_results_json: QString,
    pub(super) playlist_search_busy: bool,
    pub(super) playlist_edit_busy: bool,
    pub(super) playlist_edit_error: QString,
    pub(super) playlist_edit_revision: i32,
    pub(super) song_tags_busy: bool,
    pub(super) song_tags_loading: bool,
    pub(super) song_tags_json: QString,
    pub(super) song_tags_cover: QString,
    pub(super) song_tags_catalog_cover: QString,
    pub(super) song_tags_error: QString,
    pub(super) song_tags_revision: i32,
    pub(super) song_tags_done: i32,
    pub(super) song_tags_total: i32,
    pub(super) song_upload_current: i32,
    pub(super) song_upload_total: i32,
    pub(super) song_upload_errors: QString,
    pub(super) song_tags_request: std::sync::Arc<std::sync::atomic::AtomicU32>,
    pub(super) song_tags_loaded: Vec<super::song_tags::LoadedSongTags>,
    pub(super) collab_busy: bool,
    pub(super) collab_error: QString,
    pub(super) collab_invite_link: QString,
    pub(super) collab_invite_type: i32,
    pub(super) collab_revision: i32,
}

impl Default for AuthBridgeRust {
    fn default() -> Self {
        let (sf, lang) = current_locale();
        Self {
            is_authenticated: false,
            authorization_status: AuthorizationStatus::NotDetermined as i32,
            auth_busy: false,
            apple_store_needs_2fa: false,
            auth_error: QString::default(),
            storefront: QString::from(&sf),
            language: QString::from(&lang),
            user_display_name: QString::default(),
            user_handle: QString::default(),
            user_avatar_url: QString::default(),
            has_subscription: false,
            pins_json: QString::from("[]"),
            playlists_json: QString::from("[]"),
            max_pins_reached: false,
            library_revision: 0,
            library_sync_active: false,
            library_sync_stage: QString::from("idle"),
            library_sync_progress: 0.0,
            library_sync_completed_steps: 0,
            library_sync_total_steps: 0,
            library_sync_last_unix: 0,
            library_sync_error: QString::default(),
            social_profile_editor_json: QString::from("{}"),
            social_badging_json: QString::from("{}"),
            social_busy: false,
            social_status_message: QString::default(),
            social_revision: 0,
            social_search_results_json: QString::from("[]"),
            social_search_busy: false,
            playlist_search_results_json: QString::from("[]"),
            playlist_search_busy: false,
            playlist_edit_busy: false,
            playlist_edit_error: QString::default(),
            playlist_edit_revision: 0,
            song_tags_busy: false,
            song_tags_loading: false,
            song_tags_json: QString::default(),
            song_tags_cover: QString::default(),
            song_tags_catalog_cover: QString::default(),
            song_tags_error: QString::default(),
            song_tags_revision: 0,
            song_tags_done: 0,
            song_tags_total: 0,
            song_upload_current: 0,
            song_upload_total: 0,
            song_upload_errors: QString::default(),
            song_tags_request: Default::default(),
            song_tags_loaded: Vec::new(),
            collab_busy: false,
            collab_error: QString::default(),
            collab_invite_link: QString::default(),
            collab_invite_type: 1,
            collab_revision: 0,
        }
    }
}

impl qobject::AuthBridge {
    pub fn init_session(self: Pin<&mut Self>) {
        let qt_thread = self.qt_thread();
        super::state::register_auth_bridge_thread(qt_thread.clone());
        let client = Arc::clone(shared_client());
        let sk = Arc::clone(shared_storekit());

        shared_runtime().spawn(async move {
            if is_mock_auth_enabled() {
                *mock_auth_state().write().unwrap_or_else(|e| e.into_inner()) = true;
                mark_session_boot_ready();
                let pins = mock_pins_state().read().unwrap_or_else(|e| e.into_inner()).clone();
                let playlists = mock_playlists_list();
                let pins_json = serde_json::to_string(&pins).unwrap_or_else(|_| "[]".into());
                let playlists_json =
                    serde_json::to_string(&playlists).unwrap_or_else(|_| "[]".into());
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_is_authenticated(true);
                    qobj.as_mut()
                        .set_authorization_status(AuthorizationStatus::Authorized as i32);
                    qobj.as_mut().set_user_display_name(QString::from("Apple Account"));
                    qobj.as_mut().set_user_handle(QString::from("@amuseic"));
                    qobj.as_mut().set_user_avatar_url(QString::from(
                        "https://is1-ssl.mzstatic.com/image/thumb/vJ-FAXn5A8y33QNcOF80wg/120x120bb.jpg"
                    ));
                    qobj.as_mut().set_has_subscription(true);
                    qobj.as_mut().set_pins_json(QString::from(&pins_json));
                    qobj.as_mut().set_playlists_json(QString::from(&playlists_json));
                });
                return;
            }

            if let Ok(dev) = client.developer_token(false).await {
                sk.set_developer_token(dev).await;
                shared_controller().record_online_checkin();
            }
            let status = sk.authorization_status().await;
            let ut = sk.user_token().await;

            if let Some(tok) = ut.filter(|_| status.is_authorized()) {
                let sf = sk.storefront_country_code().await;
                set_shared_storefront(&sf);
                client.set_user_token(Some(tok)).await;
                sync_storefront_supported_languages(&client).await;
                let (eff_sf, eff_lang) = current_locale();
                shared_controller().set_locale(&eff_sf, &eff_lang).await;
                mark_session_boot_ready();
                shared_controller().resume_pending_offline_redownloads();
                let cached_playlists_json = super::state::shared_library_store()
                    .playlists_items()
                    .and_then(|items| serde_json::to_string(&items).ok());
                super::library_sync::spawn_library_sync(false);

                let sf_imm = eff_sf.clone();
                let lang_imm = eff_lang.clone();
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_is_authenticated(true);
                    qobj.as_mut().set_authorization_status(status as i32);
                    qobj.as_mut().set_storefront(QString::from(&sf_imm));
                    qobj.as_mut().set_language(QString::from(&lang_imm));
                    if let Some(json) = cached_playlists_json {
                        qobj.as_mut().set_playlists_json(QString::from(&json));
                    }
                });

                let (cur_sf, lang) = current_locale();
                let daap_signed_in = shared_hls_backend().apple_store().is_signed_in();
                let (summary, pins_res, playlists_res, badging_res) = tokio::join!(
                    sk.me(),
                    pins::get_library_pins(&client, &lang),
                    async {
                        if daap_signed_in {
                            Ok(amuseic_core::models::PageData::default())
                        } else {
                            endpoints::fetch_library_all_playlists(&client, &lang).await
                        }
                    },
                    endpoints::fetch_resolved_social_badging_map(&client, &cur_sf, &lang, false),
                );
                let summary = summary.ok();
                let pins = pins_res.unwrap_or_default();
                let playlists = playlists_res
                    .ok()
                    .and_then(|p| p.shelves.into_iter().next())
                    .map(|s| s.items)
                    .unwrap_or_default();
                if !daap_signed_in && !playlists.is_empty() {
                    super::state::shared_library_store().save_playlists(playlists.clone());
                }
                let social_badging = match badging_res {
                    Ok(v) => v,
                    Err(e) => {
                        log_error("social", &format!("Social badging fetch failed: {e}"));
                        serde_json::json!({})
                    }
                };
                let active_status = sk.authorization_status().await;
                let sf_after = sk.storefront_country_code().await;
                set_shared_storefront(&sf_after);
                let (final_sf, final_lang) = current_locale();
                shared_controller().set_locale(&final_sf, &final_lang).await;

                let pins_json = serde_json::to_string(&pins).unwrap_or_else(|_| "[]".into());
                let playlists_json = if daap_signed_in {
                    None
                } else {
                    Some(serde_json::to_string(&playlists).unwrap_or_else(|_| "[]".into()))
                };
                let social_badging_json =
                    serde_json::to_string(&social_badging).unwrap_or_else(|_| "{}".into());
                let is_auth = active_status.is_authorized();

                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_is_authenticated(is_auth);
                    qobj.as_mut().set_authorization_status(active_status as i32);
                    qobj.as_mut().set_storefront(QString::from(&final_sf));
                    qobj.as_mut().set_language(QString::from(&final_lang));
                    if let Some(s) = summary {
                        qobj.as_mut()
                            .set_user_display_name(QString::from(&s.display_name));
                        qobj.as_mut().set_user_handle(QString::from(&s.handle));
                        qobj.as_mut().set_user_avatar_url(QString::from(&s.avatar_url));
                        qobj.as_mut().set_has_subscription(s.subscription_active);
                    }
                    qobj.as_mut().set_pins_json(QString::from(&pins_json));
                    if let Some(pl_json) = playlists_json {
                        qobj.as_mut().set_playlists_json(QString::from(&pl_json));
                    }
                    qobj.as_mut()
                        .set_social_badging_json(QString::from(&social_badging_json));
                });
            } else {
                mark_session_boot_ready();
            }
        });
    }

    pub fn sign_in_apple_account(
        mut self: Pin<&mut Self>,
        email: &QString,
        password: &QString,
        otp: &QString,
    ) {
        let email = email.to_string();
        let password = password.to_string();
        let mut initial_otp = Some(otp.to_string().trim().to_owned()).filter(|s| !s.is_empty());
        if email.trim().is_empty() || password.is_empty() {
            self.as_mut().set_auth_error(QString::from(
                "Apple Account email and password are required.",
            ));
            return;
        }
        self.as_mut().set_auth_busy(true);
        self.as_mut().set_apple_store_needs_2fa(false);
        self.as_mut().set_auth_error(QString::default());

        let (tx, rx) = std::sync::mpsc::channel::<String>();
        if let Ok(mut slot) = apple_account_2fa_sender().lock() {
            *slot = Some(tx);
        }

        let qt_thread = self.qt_thread();
        let qt_for_2fa = qt_thread.clone();
        let client = Arc::clone(shared_client());
        let sk = Arc::clone(shared_storekit());

        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            let store_login = Arc::clone(&store);
            let login_res = tokio::task::spawn_blocking(move || {
                store_login.login(&email, &password, move || {
                    if let Some(code) = initial_otp.take() {
                        return Some(code);
                    }
                    eprintln!("[amuseic-auth] Apple Account 2FA code requested");
                    let _ = qt_for_2fa.queue(|mut qobj| {
                        qobj.as_mut().set_apple_store_needs_2fa(true);
                    });
                    rx.recv().ok()
                })
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "Apple Account task panicked: {e}"
                )))
            });

            if let Ok(mut slot) = apple_account_2fa_sender().lock() {
                *slot = None;
            }
            let _ = qt_thread.queue(|mut qobj| {
                qobj.as_mut().set_apple_store_needs_2fa(false);
            });

            let (_account_id, storefront) = match login_res {
                Ok(meta) => meta,
                Err(err) => {
                    eprintln!("[amuseic-auth] Apple Account login failed: {err}");
                    queue_auth_error(qt_thread, err.to_string());
                    return;
                }
            };

            shared_hls_backend()
                .fairplay_cdm()
                .set_apple_store(Some(Arc::clone(&store)));

            let dev_tok = match client.developer_token(false).await {
                Ok(t) if !t.is_empty() => t,
                Ok(_) => {
                    queue_auth_error(qt_thread, "Empty Apple Music developer token".into());
                    return;
                }
                Err(e) => {
                    queue_auth_error(qt_thread, format!("Developer token error: {e}"));
                    return;
                }
            };
            sk.set_developer_token(&dev_tok).await;

            let store_tok = Arc::clone(&store);
            let dev_for_tok = dev_tok.clone();
            let token_res =
                tokio::task::spawn_blocking(move || store_tok.exchange_music_token(&dev_for_tok))
                    .await
                    .unwrap_or_else(|e| {
                        Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                            "Music token exchange panicked: {e}"
                        )))
                    });

            let music_token = match token_res {
                Ok(t) => t,
                Err(err) => {
                    queue_auth_error(qt_thread, err.to_string());
                    return;
                }
            };

            let sf_opt = storefront.as_deref().map(str::to_ascii_lowercase);
            match sk
                .apply_credentials(&music_token, None, None, sf_opt.as_deref())
                .await
            {
                Ok(_) => hydrate_after_auth(client, sk, qt_thread).await,
                Err(e) => queue_auth_error(qt_thread, e.to_string()),
            }
        });
    }

    pub fn submit_apple_account_2fa(mut self: Pin<&mut Self>, code: &QString) {
        let trimmed = code.to_string().trim().to_owned();
        if trimmed.is_empty() {
            return;
        }
        self.as_mut().set_apple_store_needs_2fa(false);
        if let Ok(mut slot) = apple_account_2fa_sender().lock()
            && let Some(tx) = slot.take()
        {
            let _ = tx.send(trimmed);
        }
    }

    pub fn cancel_apple_account_2fa(mut self: Pin<&mut Self>) {
        self.as_mut().set_apple_store_needs_2fa(false);
        self.as_mut().set_auth_busy(false);
        if let Ok(mut slot) = apple_account_2fa_sender().lock() {
            slot.take();
        }
    }

    pub fn launch_oauth_sign_in(mut self: Pin<&mut Self>) {
        self.as_mut().set_auth_busy(true);
        self.as_mut().set_auth_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        let sk = Arc::clone(shared_storekit());

        shared_runtime().spawn(async move {
            let dev_tok = client.developer_token(false).await.unwrap_or_default();
            sk.set_developer_token(&dev_tok).await;
            let auth_url = sk.authorize_url().await;

            let helper_res =
                tokio::task::spawn_blocking(move || run_auth_helper(&auth_url, &dev_tok))
                    .await
                    .unwrap_or_else(|e| Err(format!("Auth helper task panicked: {e}")));

            match helper_res {
                Ok(out) if out.status == "authorized" => {
                    if let Some(token) = out.user_token {
                        match sk
                            .apply_credentials(&token, out.restricted, out.cid.as_deref(), None)
                            .await
                        {
                            Ok(_) => {
                                hydrate_after_auth(client, sk, qt_thread).await;
                            }
                            Err(e) => {
                                queue_auth_error(qt_thread, e.to_string());
                            }
                        }
                    } else {
                        queue_auth_error(qt_thread, "Sign-in returned empty user token".into());
                    }
                }
                Ok(out) => {
                    let msg = match out.status.as_str() {
                        "declined" => "Sign in was declined.",
                        "unavailable" => "Apple Music authorization is currently unavailable.",
                        _ => "",
                    };
                    let msg = msg.to_owned();
                    let _ = qt_thread.queue(move |mut qobj| {
                        qobj.as_mut().set_auth_busy(false);
                        qobj.as_mut().set_auth_error(QString::from(&msg));
                    });
                }
                Err(err) => queue_auth_error(qt_thread, err),
            }
        });
    }

    pub fn import_user_token(mut self: Pin<&mut Self>, token: &QString, storefront: &QString) {
        let tok_str = token.to_string().trim().to_owned();
        let sf_str = storefront.to_string().trim().to_ascii_lowercase();
        if tok_str.is_empty() {
            self.as_mut()
                .set_auth_error(QString::from("Please enter a valid Media User Token."));
            return;
        }
        self.as_mut().set_auth_busy(true);
        self.as_mut().set_auth_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        let sk = Arc::clone(shared_storekit());

        shared_runtime().spawn(async move {
            let dev_tok = client.developer_token(false).await.unwrap_or_default();
            sk.set_developer_token(&dev_tok).await;
            let sf_opt = (!sf_str.is_empty()).then_some(sf_str.as_str());
            match sk.apply_credentials(&tok_str, None, None, sf_opt).await {
                Ok(_) => hydrate_after_auth(client, sk, qt_thread).await,
                Err(e) => queue_auth_error(qt_thread, e.to_string()),
            }
        });
    }

    pub fn sign_out(mut self: Pin<&mut Self>) {
        self.as_mut().set_auth_busy(true);
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        let sk = Arc::clone(shared_storekit());

        shared_runtime().spawn(async move {
            *mock_auth_state().write().unwrap_or_else(|e| e.into_inner()) = false;
            let _ = shared_hls_backend().apple_store().logout();
            shared_hls_backend().fairplay_cdm().set_apple_store(None);
            sk.revoke_user_token().await;
            client.set_user_token(None).await;
            // Invalidate a running sync first so it cannot save after the clear.
            super::library_sync::reset_library_sync();
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut().set_auth_busy(false);
                qobj.as_mut().set_is_authenticated(false);
                qobj.as_mut()
                    .set_authorization_status(AuthorizationStatus::NotDetermined as i32);
                qobj.as_mut().set_user_display_name(QString::default());
                qobj.as_mut().set_user_handle(QString::default());
                qobj.as_mut().set_user_avatar_url(QString::default());
                qobj.as_mut().set_has_subscription(false);
                qobj.as_mut().set_pins_json(QString::from("[]"));
                qobj.as_mut().set_playlists_json(QString::from("[]"));
                qobj.as_mut().set_social_badging_json(QString::from("{}"));
                qobj.as_mut()
                    .set_social_profile_editor_json(QString::from("{}"));
                qobj.as_mut().set_social_status_message(QString::default());
                qobj.as_mut()
                    .set_social_search_results_json(QString::from("[]"));
                qobj.as_mut().set_social_search_busy(false);
                qobj.as_mut().set_song_upload_errors(QString::default());
                log_info("auth", "Signed out");
            });
        });
    }

    pub fn set_locale(mut self: Pin<&mut Self>, storefront: &QString, language: &QString) {
        let sf = storefront.to_string().trim().to_ascii_lowercase();
        let lang = language.to_string().trim().to_owned();
        if sf.is_empty() {
            return;
        }
        let (prev_sf, _) = current_locale();
        let sf_changed = prev_sf != sf;
        if lang.is_empty() {
            set_shared_storefront(&sf);
        } else {
            set_shared_locale(&sf, &lang);
        }
        let (eff_sf, eff_lang) = current_locale();
        self.as_mut().set_storefront(QString::from(&eff_sf));
        self.as_mut().set_language(QString::from(&eff_lang));

        let qt_thread = self.qt_thread();
        let sk = Arc::clone(shared_storekit());
        let client = Arc::clone(shared_client());
        let ctrl = Arc::clone(shared_controller());
        shared_runtime().block_on(async {
            client.clear_cache().await;
            ctrl.set_locale(&eff_sf, &eff_lang).await;
        });
        shared_runtime().spawn(async move {
            sk.set_storefront_country_code(&eff_sf).await;
            if sf_changed {
                sync_storefront_supported_languages(&client).await;
                let (synced_sf, synced_lang) = current_locale();
                ctrl.set_locale(&synced_sf, &synced_lang).await;
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_storefront(QString::from(&synced_sf));
                    qobj.as_mut().set_language(QString::from(&synced_lang));
                });
            }
        });
    }

    pub fn refresh_pins(self: Pin<&mut Self>) {
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            if *mock_auth_state().read().unwrap_or_else(|e| e.into_inner()) {
                let pins = mock_pins_state()
                    .read()
                    .unwrap_or_else(|e| e.into_inner())
                    .clone();
                let json = serde_json::to_string(&pins).unwrap_or_else(|_| "[]".into());
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_pins_json(QString::from(&json));
                });
                return;
            }
            let (_, lang) = current_locale();
            if let Ok(pins) = pins::get_library_pins(&client, &lang).await {
                let json = serde_json::to_string(&pins).unwrap_or_else(|_| "[]".into());
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_pins_json(QString::from(&json));
                });
            }
        });
    }

    pub fn pin_item(self: Pin<&mut Self>, item_id: &QString) {
        let id = item_id.to_string();
        if id.is_empty() {
            return;
        }
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            if *mock_auth_state().read().unwrap_or_else(|e| e.into_inner()) {
                let mut pins = mock_pins_state().write().unwrap_or_else(|e| e.into_inner());
                if pins.len() >= 6 {
                    let json = serde_json::to_string(&*pins).unwrap_or_else(|_| "[]".into());
                    let _ = qt_thread.queue(move |mut qobj| {
                        qobj.as_mut().set_pins_json(QString::from(&json));
                        qobj.as_mut().set_max_pins_reached(true);
                    });
                    return;
                }
                if !pins.iter().any(|p| p.id == id) {
                    let next_pos = pins.len() + 1;
                    pins.push(PinItem {
                        id: id.clone(),
                        kind: "albums".into(),
                        title: format!("Pinned {id}"),
                        subtitle: "Library".into(),
                        artwork_url: String::new(),
                        route_path: format!("/album/{id}"),
                        default_action: "play".into(),
                        can_edit: true,
                        is_explicit: false,
                        position_id: format!("pos-{next_pos}"),
                    });
                }
                let json = serde_json::to_string(&*pins).unwrap_or_else(|_| "[]".into());
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_pins_json(QString::from(&json));
                    log_info("pins", "Pinned to Library");
                });
                return;
            }
            let (_, lang) = current_locale();
            match pins::add_library_pin(&client, &lang, &id, PollConfig::default()).await {
                Ok(res) => {
                    let json = serde_json::to_string(&res.pins).unwrap_or_else(|_| "[]".into());
                    let max = res.status == PinResultStatus::MaxPins;
                    let _ = qt_thread.queue(move |mut qobj| {
                        qobj.as_mut().set_pins_json(QString::from(&json));
                        if max {
                            qobj.as_mut().set_max_pins_reached(true);
                        } else {
                            log_info("pins", "Pinned to Library");
                        }
                    });
                }
                Err(e) => log_error("pins", &format!("Pin failed: {e}")),
            }
        });
    }

    pub fn unpin_item(self: Pin<&mut Self>, item_id: &QString) {
        let id = item_id.to_string();
        if id.is_empty() {
            return;
        }
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            if *mock_auth_state().read().unwrap_or_else(|e| e.into_inner()) {
                let mut pins = mock_pins_state().write().unwrap_or_else(|e| e.into_inner());
                pins.retain(|p| p.id != id);
                let json = serde_json::to_string(&*pins).unwrap_or_else(|_| "[]".into());
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_pins_json(QString::from(&json));
                    log_info("pins", "Unpinned");
                });
                return;
            }
            let (_, lang) = current_locale();
            match pins::delete_library_pin(&client, &lang, &id, PollConfig::default()).await {
                Ok(res) => {
                    let json = serde_json::to_string(&res.pins).unwrap_or_else(|_| "[]".into());
                    let _ = qt_thread.queue(move |mut qobj| {
                        qobj.as_mut().set_pins_json(QString::from(&json));
                        log_info("pins", "Unpinned");
                    });
                }
                Err(e) => log_error("pins", &format!("Unpin failed: {e}")),
            }
        });
    }

    pub fn move_pin(self: Pin<&mut Self>, item_id: &QString, after_id: &QString) {
        let id = item_id.to_string();
        let after = after_id.to_string();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let after_opt = (!after.is_empty()).then_some(after.as_str());
            if let Ok(res) =
                pins::move_library_pin(&client, &lang, &id, after_opt, PollConfig::default()).await
            {
                let json = serde_json::to_string(&res.pins).unwrap_or_else(|_| "[]".into());
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_pins_json(QString::from(&json));
                });
            }
        });
    }

    pub fn update_pin_action(self: Pin<&mut Self>, item_id: &QString, action: &QString) {
        let id = item_id.to_string();
        let act = action.to_string();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            if let Ok(res) =
                pins::update_library_pin_action(&client, &lang, &id, &act, PollConfig::default())
                    .await
            {
                let json = serde_json::to_string(&res.pins).unwrap_or_else(|_| "[]".into());
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_pins_json(QString::from(&json));
                });
            }
        });
    }

    pub fn add_to_library(self: Pin<&mut Self>, kind: &QString, id: &QString) {
        let kind_s = normalize_catalog_type(&kind.to_string());
        let id_s = id.to_string().trim().to_owned();
        if id_s.is_empty() {
            return;
        }
        let dedup_key = (kind_s.clone(), id_s.clone());
        if let Ok(mut in_flight) = in_flight_library_adds().lock()
            && !in_flight.insert(dedup_key.clone())
        {
            return;
        }
        let guard = InFlightLibraryAddGuard { key: dedup_key };
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let _guard = guard;
            let (_, lang) = current_locale();
            let store = Arc::clone(shared_hls_backend().apple_store());
            if store.is_signed_in() {
                let added = tokio::task::spawn_blocking(move || {
                    let add = |id: &str| {
                        let target = daap_add_target(&kind_s, id)
                            .ok_or_else(|| format!("unsupported id '{id}'"))?;
                        store
                            .daap_add_to_library(&target)
                            .map_err(|e| format!("{id}: {e}"))
                    };
                    let mut added = 0;
                    for id in id_s.split(',') {
                        match add(id.trim()) {
                            Ok(_) => added += 1,
                            Err(e) => {
                                log_error("library", &format!("DAAP add to library failed: {e}"));
                            }
                        }
                    }
                    added
                })
                .await
                .unwrap_or_else(|e| {
                    log_error(
                        "library",
                        &format!("DAAP add-to-library task panicked: {e}"),
                    );
                    0
                });
                if added > 0 {
                    queue_library_toast(&qt_thread, "Amuseic.Library.Added");
                    queue_library_mutated(qt_thread, "Added to Library (DAAP)".into());
                    super::library_sync::spawn_library_sync_after_change();
                }
                return;
            }
            match endpoints::add_to_library(&client, &lang, &kind_s, &id_s).await {
                Ok(()) => {
                    queue_library_toast(&qt_thread, "Amuseic.Library.Added");
                    queue_library_mutated(qt_thread, "Added to Library".into());
                    super::library_sync::spawn_library_sync_after_change();
                }
                Err(e) => log_error("library", &format!("Could not add to Library: {e}")),
            }
        });
    }

    pub fn song_library_state_json(&self, id: &QString) -> QString {
        let songs = super::state::shared_library_store().playlist_only_songs();
        let state = songs.get(&id.to_string()).map_or_else(
            || serde_json::json!({ "in_library": true }),
            |t| {
                serde_json::json!({
                    "in_library": false,
                    "catalog_id": t.catalog_id,
                    "is_explicit": t.is_explicit,
                })
            },
        );
        QString::from(&state.to_string())
    }

    pub fn delete_from_library(mut self: Pin<&mut Self>, kind: &QString, id: &QString) {
        let kind_s = kind.to_string();
        let ids: Vec<String> = id
            .to_string()
            .split(',')
            .map(str::trim)
            .filter(|s| !s.is_empty() && super::state::shared_library_store().hide_item(s))
            .map(str::to_owned)
            .collect();
        if ids.is_empty() {
            return;
        }
        let next = self.as_ref().library_revision.wrapping_add(1);
        self.as_mut().set_library_revision(next);
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            let apple_store = Arc::clone(shared_hls_backend().apple_store());
            let lib_store = super::state::shared_library_store();
            let mut removed = false;
            let mut failed = 0usize;
            for id_s in &ids {
                if apple_store.is_signed_in() {
                    let hints = lib_store.find_daap_ids_for_ref(id_s);
                    let store_bg = Arc::clone(&apple_store);
                    let kind_bg = kind_s.clone();
                    let id_bg = id_s.clone();
                    let daap_res = tokio::task::spawn_blocking(move || {
                        store_bg.daap_delete_from_library(&kind_bg, &id_bg, &hints)
                    })
                    .await
                    .unwrap_or_else(|e| {
                        Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                            "DAAP delete task panicked: {e}"
                        )))
                    });
                    match daap_res {
                        Ok(_) => {
                            lib_store.remove_item_locally(id_s);
                            removed = true;
                            continue;
                        }
                        Err(e) => {
                            failed += 1;
                            log_error("library", &format!("DAAP delete failed for {id_s}: {e}"));
                            continue;
                        }
                    }
                }
                match endpoints::delete_from_library(&client, &sf, &lang, &kind_s, id_s).await {
                    Ok(()) => {
                        lib_store.remove_item_locally(id_s);
                        removed = true;
                    }
                    Err(e) => {
                        failed += 1;
                        log_error("library", &format!("Could not remove {id_s}: {e}"));
                    }
                }
            }
            for id_s in &ids {
                lib_store.show_item(id_s);
            }
            if failed > 0 {
                queue_library_toast(&qt_thread, "Amuseic.Library.RemoveFailed");
                super::song_tags::publish(&qt_thread).await;
            }
            if !removed {
                return;
            }
            // A track's album_id may be the catalog id, so drop cached pages that could list it.
            if !kind_s.contains("playlist") {
                lib_store.invalidate_details_of_kind(LibraryDetailKind::Album);
                lib_store.invalidate_details_of_kind(LibraryDetailKind::Artist);
            }
            if failed == 0 {
                queue_library_toast(&qt_thread, "Amuseic.Library.Removed");
            }
            queue_library_mutated(qt_thread, "Removed from Library".into());
            super::library_sync::spawn_library_sync(false);
        });
    }

    pub fn toggle_favorite(self: Pin<&mut Self>, kind: &QString, id: &QString, favorited: bool) {
        let kind_s = kind.to_string();
        let id_s = id.to_string();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let apple_store = Arc::clone(shared_hls_backend().apple_store());
            if apple_store.is_signed_in() {
                let liked_state = if favorited { 2u8 } else { 1u8 };
                let daap_res =
                    set_daap_liked_state(&apple_store, &kind_s, &id_s, &lang, liked_state).await;
                match daap_res {
                    Ok(Ok(_)) => {
                        super::state::shared_library_store()
                            .invalidate_detail(LibraryDetailKind::Album, &id_s);
                        super::state::shared_library_store()
                            .invalidate_detail(LibraryDetailKind::Playlist, &id_s);
                        queue_library_mutated(
                            qt_thread,
                            if favorited {
                                "Favourited (DAAP)".into()
                            } else {
                                "Removed Favourite (DAAP)".into()
                            },
                        );
                        super::library_sync::spawn_library_sync(false);
                        return;
                    }
                    Ok(Err(e)) => {
                        log_error("library", &format!("DAAP favorite update failed: {e}"));
                    }
                    Err(e) => {
                        log_error("library", &format!("DAAP favorite task panicked: {e}"));
                    }
                }
                return;
            }
            match endpoints::set_favorite(&client, &lang, &kind_s, &id_s, favorited).await {
                Ok(()) => {
                    super::state::shared_library_store()
                        .invalidate_detail(LibraryDetailKind::Album, &id_s);
                    super::state::shared_library_store()
                        .invalidate_detail(LibraryDetailKind::Playlist, &id_s);
                    queue_library_mutated(
                        qt_thread,
                        if favorited {
                            "Favourited".into()
                        } else {
                            "Removed Favourite".into()
                        },
                    );
                }
                Err(e) => log_error("library", &format!("Favourite update failed: {e}")),
            }
        });
    }

    pub fn set_suggest_less(
        self: Pin<&mut Self>,
        kind: &QString,
        id: &QString,
        suggest_less: bool,
    ) {
        let kind_s = kind.to_string();
        let id_s = id.to_string();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let done = if suggest_less {
                "Updated preference: suggest less like this"
            } else {
                "Cleared suggest-less preference"
            };
            // DAAP can only rate library items, so it is the fallback.
            if client.has_user_token().await && !id_s.starts_with("daap.") {
                let value = suggest_less.then_some(-1);
                match endpoints::set_rating(&client, &lang, &kind_s, &id_s, value).await {
                    Ok(()) => {
                        queue_library_mutated(qt_thread, done.into());
                        return;
                    }
                    Err(e) => log_error("ratings", &format!("Could not update suggest less: {e}")),
                }
            }
            let apple_store = Arc::clone(shared_hls_backend().apple_store());
            if apple_store.is_signed_in() {
                let liked_state = if suggest_less { 3 } else { 1 };
                match set_daap_liked_state(&apple_store, &kind_s, &id_s, &lang, liked_state).await {
                    Ok(Ok(_)) => {
                        queue_library_mutated(qt_thread, format!("{done} (DAAP)"));
                        super::library_sync::spawn_library_sync(false);
                        return;
                    }
                    Ok(Err(e)) => {
                        log_error("ratings", &format!("DAAP suggest less update failed: {e}"));
                    }
                    Err(e) => {
                        log_error("ratings", &format!("DAAP suggest less task panicked: {e}"));
                    }
                }
            }
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut().suggest_less_failed(QString::from(&id_s));
            });
        });
    }

    /// Emits `item_rating_loaded` when the item is a favourite or marked suggest less.
    pub fn load_item_rating(self: Pin<&mut Self>, kind: &QString, id: &QString) {
        let kind_s = kind.to_string();
        let id_s = id.to_string();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            let rating = endpoints::fetch_item_rating(&client, &sf, &lang, &kind_s, &id_s).await;
            if let Some(rating) = rating.filter(|rating| *rating != 0) {
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut()
                        .item_rating_loaded(QString::from(&id_s), i32::from(rating));
                });
            }
        });
    }

    pub fn add_to_playlist(
        self: Pin<&mut Self>,
        playlist_id: &QString,
        track_id: &QString,
        track_kind: &QString,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let tkind = track_kind.to_string();
        let mut seen = HashSet::new();
        let id_strings: Vec<String> = track_id
            .to_string()
            .split(',')
            .map(str::trim)
            .filter(|s| !s.is_empty() && seen.insert((*s).to_owned()))
            .map(str::to_owned)
            .collect();
        if pid.is_empty() || id_strings.is_empty() {
            log_error("library", "Add to Playlist failed: no track ids");
            return;
        }
        let dedup_key = (pid.clone(), id_strings.clone());
        if let Ok(mut in_flight) = in_flight_playlist_adds().lock()
            && !in_flight.insert(dedup_key.clone())
        {
            return;
        }
        let guard = InFlightPlaylistAddGuard { key: dedup_key };
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let _guard = guard;
            let (_, lang) = current_locale();
            let meta = resolve_playlist_collab_meta(&pid, &lang);
            let store = Arc::clone(shared_hls_backend().apple_store());
            if store.is_signed_in() {
                let adam_ids =
                    resolve_numeric_adam_ids(&client, &lang, &id_strings, &meta.cached_tracks)
                        .await;
                if !adam_ids.is_empty() {
                    let store_bg = Arc::clone(&store);
                    let gid = meta.global_id.clone();
                    let name = meta.playlist_name.clone();
                    if meta.is_collaborative {
                        let daap_res = tokio::task::spawn_blocking(move || {
                            store_bg.daap_add_collaborative_tracks(
                                &gid,
                                &name,
                                &adam_ids,
                                amuseic_apple_auth::daap::CollaborativePosition::End,
                            )
                        })
                        .await
                        .unwrap_or_else(|e| {
                            Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                                "Collaborative add task panicked: {e}"
                            )))
                        });
                        match daap_res {
                            Ok(_) => {
                                invalidate_playlist_caches(&client, &pid).await;
                                queue_library_mutated(
                                    qt_thread,
                                    "Added to collaborative playlist".into(),
                                );
                                return;
                            }
                            Err(e) => {
                                log_error(
                                    "library",
                                    &format!("DAAP collaborative add failed: {e}"),
                                );
                            }
                        }
                    } else {
                        let u64_ids: Vec<u64> = adam_ids
                            .iter()
                            .filter_map(|&id| u64::try_from(id).ok().filter(|&v| v > 0))
                            .collect();
                        if !u64_ids.is_empty() {
                            let store_norm = Arc::clone(&store_bg);
                            let gid_norm = gid.clone();
                            let name_norm = name.clone();
                            let daap_res = tokio::task::spawn_blocking(move || {
                                store_norm.daap_add_tracks_to_playlist(&gid_norm, &name_norm, &u64_ids)
                            })
                            .await
                            .unwrap_or_else(|e| {
                                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                                    "DAAP playlist add task panicked: {e}"
                                )))
                            });
                            match daap_res {
                                Ok(_) => {
                                    invalidate_playlist_caches(&client, &pid).await;
                                    queue_library_mutated(
                                        qt_thread,
                                        "Added to Playlist (DAAP)".into(),
                                    );
                                    super::library_sync::spawn_library_sync(false);
                                    return;
                                }
                                Err(e) => {
                                    log_error(
                                        "library",
                                        &format!(
                                            "DAAP add to playlist failed, trying DAAP collaborative add: {e}"
                                        ),
                                    );
                                }
                            }
                        }
                        let daap_collab_res = tokio::task::spawn_blocking(move || {
                            store_bg.daap_add_collaborative_tracks(
                                &gid,
                                &name,
                                &adam_ids,
                                amuseic_apple_auth::daap::CollaborativePosition::End,
                            )
                        })
                        .await;
                        match daap_collab_res {
                            Ok(Ok(_)) => {
                                invalidate_playlist_caches(&client, &pid).await;
                                queue_library_mutated(
                                    qt_thread,
                                    "Added to collaborative playlist".into(),
                                );
                                super::library_sync::spawn_library_sync(false);
                            }
                            Ok(Err(e)) => {
                                log_error("library", &format!("DAAP add to playlist failed: {e}"));
                            }
                            Err(e) => {
                                log_error("library", &format!("DAAP add task panicked: {e}"));
                            }
                        }
                    }
                } else {
                    log_error(
                        "library",
                        "DAAP add to playlist failed: could not resolve numeric Adam IDs",
                    );
                }
                return;
            }

            let ids: Vec<&str> = id_strings.iter().map(String::as_str).collect();
            match endpoints::add_to_playlist(&client, &lang, &pid, &ids, &tkind).await {
                Ok(()) => {
                    invalidate_playlist_caches(&client, &pid).await;
                    queue_library_mutated(qt_thread, "Added to Playlist".into());
                }
                Err(amp_err) => {
                    log_error("library", &format!("Add to Playlist failed: {amp_err}"));
                }
            }
        });
    }

    pub fn create_playlist_with_item(
        self: Pin<&mut Self>,
        name: &QString,
        description: &QString,
        track_id: &QString,
        track_kind: &QString,
    ) {
        let pl_name = name.to_string().trim().to_owned();
        if pl_name.is_empty() {
            return;
        }
        let pl_desc = description.to_string();
        let tid = track_id.to_string().trim().to_owned();
        let tkind = track_kind.to_string();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let raw_track_ids: Vec<String> = if tid.is_empty() {
                Vec::new()
            } else {
                tid.split(',')
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(str::to_owned)
                    .collect()
            };
            let apple_store = Arc::clone(shared_hls_backend().apple_store());
            if apple_store.is_signed_in() {
                let adam_ids: Vec<u64> = if raw_track_ids.is_empty() {
                    Vec::new()
                } else {
                    resolve_numeric_adam_ids(&client, &lang, &raw_track_ids, &[])
                        .await
                        .into_iter()
                        .filter_map(|id| u64::try_from(id).ok().filter(|&v| v > 0))
                        .collect()
                };
                let store_bg = Arc::clone(&apple_store);
                let name_bg = pl_name.clone();
                let desc_bg = pl_desc.clone();
                let daap_res = tokio::task::spawn_blocking(move || {
                    store_bg.daap_create_playlist(&name_bg, &desc_bg, &adam_ids)
                })
                .await
                .unwrap_or_else(|e| {
                    Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                        "DAAP create playlist task panicked: {e}"
                    )))
                });
                match daap_res {
                    Ok(_) => {
                        super::state::shared_library_store()
                            .invalidate_details_of_kind(LibraryDetailKind::PlaylistFolder);
                        queue_library_mutated(
                            qt_thread,
                            format!("Created playlist “{pl_name}” (DAAP)"),
                        );
                        super::library_sync::spawn_library_sync(false);
                        return;
                    }
                    Err(e) => {
                        log_error("library", &format!("DAAP create playlist failed: {e}"));
                    }
                }
                return;
            }
            let track_ids: Vec<&str> = raw_track_ids.iter().map(String::as_str).collect();
            match endpoints::create_playlist_with_tracks(
                &client, &lang, &pl_name, &pl_desc, false, &track_ids, &tkind,
            )
            .await
            {
                Ok(_) => {
                    if let Ok(pl_page) =
                        endpoints::fetch_library_all_playlists(&client, &lang).await
                    {
                        let items: Vec<amuseic_core::models::LockupItem> =
                            pl_page.shelves.into_iter().flat_map(|s| s.items).collect();
                        super::state::shared_library_store().save_playlists(items.clone());
                        let pl_json = serde_json::to_string(&items).unwrap_or_else(|_| "[]".into());
                        let _ = qt_thread.queue(move |mut qobj| {
                            qobj.as_mut().set_playlists_json(QString::from(&pl_json));
                        });
                    }
                    super::state::shared_library_store()
                        .invalidate_details_of_kind(LibraryDetailKind::PlaylistFolder);
                    queue_library_mutated(qt_thread, format!("Created playlist “{pl_name}”"));
                }
                Err(e) => log_error("library", &format!("Create playlist failed: {e}")),
            }
        });
    }

    pub fn remove_from_playlist(self: Pin<&mut Self>, playlist_id: &QString, track_ids: &QString) {
        let pid = playlist_id.to_string().trim().to_owned();
        let id_strings: Vec<String> = track_ids
            .to_string()
            .split(',')
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_owned)
            .collect();
        if pid.is_empty() || id_strings.is_empty() {
            return;
        }
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let meta = resolve_playlist_collab_meta(&pid, &lang);
            let store = Arc::clone(shared_hls_backend().apple_store());
            if store.is_signed_in() {
                if meta.is_collaborative {
                    let targets = resolve_collab_remove_targets(&id_strings, &meta.cached_tracks);
                    let store_bg = Arc::clone(&store);
                    let gid = meta.global_id.clone();
                    let name = meta.playlist_name.clone();
                    let daap_res = tokio::task::spawn_blocking(move || {
                        for (idx, adam_hint) in targets {
                            store_bg.daap_remove_collaborative_track(&gid, &name, idx, adam_hint)?;
                        }
                        Ok::<(), amuseic_apple_auth::AppleStoreError>(())
                    })
                    .await;
                    match daap_res {
                        Ok(Ok(())) => {
                            invalidate_playlist_caches(&client, &pid).await;
                            queue_library_mutated(
                                qt_thread,
                                "Removed track(s) from collaborative playlist".into(),
                            );
                            return;
                        }
                        Ok(Err(e)) => log_error(
                            "library",
                            &format!("DAAP collaborative remove failed: {e}"),
                        ),
                        Err(e) => log_error("library", &format!("DAAP remove task panicked: {e}")),
                    }
                } else {
                    if !meta.cached_tracks.is_empty() {
                        let remove_set: HashSet<&str> =
                            id_strings.iter().map(String::as_str).collect();
                        let remaining: Vec<amuseic_core::models::TrackItem> = meta
                            .cached_tracks
                            .iter()
                            .filter(|t| {
                                !remove_set.contains(t.id.as_str())
                                    && (t.catalog_id.is_empty()
                                        || !remove_set.contains(t.catalog_id.as_str()))
                            })
                            .cloned()
                            .collect();
                        if remaining.len() < meta.cached_tracks.len() {
                            let refs = resolve_daap_playlist_track_refs_from_tracks(&remaining);
                            if refs.len() == remaining.len() {
                                let store_bg = Arc::clone(&store);
                                let gid = meta.global_id.clone();
                                let name = meta.playlist_name.clone();
                                let daap_res = tokio::task::spawn_blocking(move || {
                                    store_bg.daap_edit_playlist_tracks(&gid, &name, &refs)
                                })
                                .await;
                                match daap_res {
                                    Ok(Ok(_)) => {
                                        invalidate_playlist_caches(&client, &pid).await;
                                        queue_library_mutated(
                                            qt_thread,
                                            "Removed track(s) from playlist (DAAP)".into(),
                                        );
                                        super::library_sync::spawn_library_sync(false);
                                        return;
                                    }
                                    Ok(Err(e)) => log_error(
                                        "library",
                                        &format!(
                                            "DAAP playlist remove failed, trying DAAP collaborative remove: {e}"
                                        ),
                                    ),
                                    Err(e) => {
                                        log_error("library", &format!("DAAP remove task panicked: {e}"))
                                    }
                                }
                            }
                        }
                    }
                    let targets = resolve_collab_remove_targets(&id_strings, &meta.cached_tracks);
                    let store_bg = Arc::clone(&store);
                    let gid = meta.global_id.clone();
                    let name = meta.playlist_name.clone();
                    let daap_res = tokio::task::spawn_blocking(move || {
                        for (idx, adam_hint) in targets {
                            store_bg
                                .daap_remove_collaborative_track(&gid, &name, idx, adam_hint)?;
                        }
                        Ok::<(), amuseic_apple_auth::AppleStoreError>(())
                    })
                    .await;
                    match daap_res {
                        Ok(Ok(())) => {
                            invalidate_playlist_caches(&client, &pid).await;
                            queue_library_mutated(
                                qt_thread,
                                "Removed track(s) from collaborative playlist".into(),
                            );
                            super::library_sync::spawn_library_sync(false);
                        }
                        Ok(Err(e)) => log_error(
                            "library",
                            &format!("DAAP remove from playlist failed: {e}"),
                        ),
                        Err(e) => log_error("library", &format!("DAAP remove task panicked: {e}")),
                    }
                }
                return;
            }

            let ids: Vec<&str> = id_strings.iter().map(String::as_str).collect();
            match amuseic_api::extended_endpoints::remove_library_playlist_tracks(
                &client, &lang, &pid, &ids,
            )
            .await
            {
                Ok(()) => {
                    invalidate_playlist_caches(&client, &pid).await;
                    queue_library_mutated(qt_thread, "Removed track(s) from playlist".into());
                }
                Err(amp_err) => {
                    log_error(
                        "library",
                        &format!("Remove from playlist failed: {amp_err}"),
                    );
                }
            }
        });
    }

    pub fn update_playlist(
        self: Pin<&mut Self>,
        playlist_id: &QString,
        name: &QString,
        description: &QString,
        is_public: bool,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let pl_name = name.to_string().trim().to_owned();
        if pid.is_empty() || pl_name.is_empty() {
            return;
        }
        let pl_desc = description.to_string();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let meta = resolve_playlist_collab_meta(&pid, &lang);
            let store = Arc::clone(shared_hls_backend().apple_store());
            if store.is_signed_in() {
                let gid = meta.global_id.clone();
                let old_name = meta.playlist_name.clone();
                let new_name = pl_name.clone();
                let new_desc = pl_desc.clone();
                let store_bg = Arc::clone(&store);
                let daap_ok = if meta.is_collaborative {
                    matches!(
                        tokio::task::spawn_blocking(move || {
                            let upd = amuseic_apple_auth::daap::CollaborativeMetadataUpdate {
                                name: Some(new_name),
                                description: Some(new_desc),
                                ..Default::default()
                            };
                            store_bg.daap_update_collaborative_metadata(&gid, &old_name, &upd)
                        })
                        .await,
                        Ok(Ok(_))
                    )
                } else {
                    matches!(
                        tokio::task::spawn_blocking(move || {
                            store_bg.daap_update_playlist_metadata_with_options(
                                &gid,
                                &old_name,
                                Some(&new_name),
                                Some(&new_desc),
                                &amuseic_apple_auth::DaapPlaylistMetadataOptions {
                                    is_public: Some(is_public),
                                    is_visible: Some(is_public),
                                    parent_id: None,
                                },
                            )
                        })
                        .await,
                        Ok(Ok(_))
                    )
                };
                let mut daap_ok = daap_ok;
                if !daap_ok && !meta.is_collaborative {
                    let gid = meta.global_id.clone();
                    let old_name = meta.playlist_name.clone();
                    let new_name = pl_name.clone();
                    let new_desc = pl_desc.clone();
                    let store_bg = Arc::clone(&store);
                    daap_ok = matches!(
                        tokio::task::spawn_blocking(move || {
                            let upd = amuseic_apple_auth::daap::CollaborativeMetadataUpdate {
                                name: Some(new_name),
                                description: Some(new_desc),
                                ..Default::default()
                            };
                            store_bg.daap_update_collaborative_metadata(&gid, &old_name, &upd)
                        })
                        .await,
                        Ok(Ok(_))
                    );
                }
                if daap_ok {
                    refresh_playlists_after_mutation(&client, &lang, &pid, None, false, &qt_thread)
                        .await;
                    queue_library_mutated(
                        qt_thread,
                        format!("Updated playlist “{pl_name}” (DAAP)"),
                    );
                } else {
                    log_error("library", "DAAP update playlist failed");
                }
                return;
            }

            match amuseic_api::extended_endpoints::update_library_playlist(
                &client,
                &lang,
                &pid,
                Some(&pl_name),
                Some(&pl_desc),
                Some(is_public),
            )
            .await
            {
                Ok(_) => {
                    refresh_playlists_after_mutation(&client, &lang, &pid, None, false, &qt_thread)
                        .await;
                    queue_library_mutated(qt_thread, format!("Updated playlist “{pl_name}”"));
                }
                Err(amp_err) => {
                    log_error("library", &format!("Update playlist failed: {amp_err}"));
                }
            }
        });
    }

    pub fn upload_playlist_artwork(
        self: Pin<&mut Self>,
        playlist_id: &QString,
        playlist_name: &QString,
        image_path: &QString,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let pl_name = playlist_name.to_string().trim().to_owned();
        let raw_path = image_path.to_string().trim().to_owned();
        if pid.is_empty() || raw_path.is_empty() {
            return;
        }
        let local_path = resolve_local_file_path(&raw_path);
        log_info("library", &format!("Uploading playlist artwork for {pid}…"));
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                log_error(
                    "library",
                    "Playlist cover upload requires an active Apple Account Store session",
                );
                return;
            }
            let pid_bg = pid.clone();
            let name_bg = pl_name.clone();
            let upload_res = tokio::task::spawn_blocking(move || {
                store.upload_playlist_artwork(&pid_bg, &name_bg, &local_path)
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "Artwork upload task panicked: {e}"
                )))
            });

            match upload_res {
                Ok(token) => {
                    super::state::shared_library_store().clear_playlist_bg_color(&pid);
                    client
                        .invalidate_cache_containing("/me/library/playlist-folders")
                        .await;
                    client
                        .invalidate_cache_containing("/me/library/playlists")
                        .await;
                    client.invalidate_cache_containing(&pid).await;
                    queue_library_mutated(
                        qt_thread,
                        format!("Updated playlist artwork (token={token})"),
                    );
                    super::library_sync::spawn_library_sync(false);
                }
                Err(e) => log_error("library", &format!("Playlist artwork upload failed: {e}")),
            }
        });
    }

    pub fn set_playlist_cover_recipe(
        self: Pin<&mut Self>,
        playlist_id: &QString,
        playlist_name: &QString,
        recipe_id: i32,
        palette_json: &QString,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let pl_name = playlist_name.to_string().trim().to_owned();
        let palette_bg = palette_json.to_string();
        if pid.is_empty() {
            return;
        }
        log_info(
            "library",
            &format!("Applying playlist cover preset ({recipe_id}) for {pid}…"),
        );
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                log_error(
                    "library",
                    "Playlist cover preset requires an active Apple Account Store session",
                );
                return;
            }
            let pid_bg = pid.clone();
            let name_bg = pl_name.clone();
            let res = tokio::task::spawn_blocking(move || {
                let palette_opt = (!palette_bg.trim().is_empty()).then_some(palette_bg.as_str());
                store.set_playlist_cover_recipe(&pid_bg, &name_bg, recipe_id, palette_opt)
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "Cover preset task panicked: {e}"
                )))
            });

            match res {
                Ok(()) => {
                    super::state::shared_library_store().clear_playlist_bg_color(&pid);
                    client
                        .invalidate_cache_containing("/me/library/playlist-folders")
                        .await;
                    client
                        .invalidate_cache_containing("/me/library/playlists")
                        .await;
                    client.invalidate_cache_containing(&pid).await;
                    queue_library_mutated(
                        qt_thread,
                        format!("Updated playlist cover preset ({recipe_id})"),
                    );
                    super::library_sync::spawn_library_sync(false);
                }
                Err(e) => log_error("library", &format!("Playlist cover preset failed: {e}")),
            }
        });
    }

    pub fn clear_playlist_edit_error(mut self: Pin<&mut Self>) {
        self.as_mut().set_playlist_edit_error(QString::default());
    }

    pub fn clear_collab_error(mut self: Pin<&mut Self>) {
        self.as_mut().set_collab_error(QString::default());
    }

    pub fn start_playlist_collaboration(
        mut self: Pin<&mut Self>,
        playlist_id: &QString,
        playlist_name: &QString,
        require_approval: bool,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let pl_name = playlist_name.to_string().trim().to_owned();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_collab_busy(true);
        self.as_mut().set_collab_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                queue_collab_error(
                    qt_thread,
                    "Collaboration requires an active Apple Account Store session".into(),
                );
                return;
            }
            let (_, lang) = current_locale();
            let (global_id, resolved_name) =
                resolve_playlist_global_id_async(&client, &lang, &pid, &pl_name).await;
            let invite_type = if require_approval {
                amuseic_apple_auth::daap::CollaboratorInviteType::ApprovalRequired
            } else {
                amuseic_apple_auth::daap::CollaboratorInviteType::Open
            };
            let res = tokio::task::spawn_blocking(move || {
                store.daap_start_collaboration(&global_id, &resolved_name, invite_type)
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "Start collaboration task panicked: {e}"
                )))
            });
            match res {
                Ok(resp) => {
                    let link = (!resp.invite_link.is_empty()).then_some(resp.invite_link);
                    let itype = if resp.invite_type != 0 {
                        resp.invite_type as i32
                    } else {
                        invite_type.as_u32() as i32
                    };
                    super::state::shared_library_store().update_playlist_collaboration_invite(
                        &pid,
                        link.as_deref(),
                        Some(itype as u32),
                    );
                    refresh_playlists_after_mutation(
                        &client,
                        &lang,
                        &pid,
                        Some(true),
                        true,
                        &qt_thread,
                    )
                    .await;
                    queue_collab_success(
                        qt_thread,
                        link,
                        Some(itype),
                        "Started playlist collaboration".into(),
                    );
                }
                Err(e) => {
                    queue_collab_error(qt_thread, format!("Could not start collaboration: {e}"))
                }
            }
        });
    }

    pub fn end_playlist_collaboration(
        mut self: Pin<&mut Self>,
        playlist_id: &QString,
        playlist_name: &QString,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let pl_name = playlist_name.to_string().trim().to_owned();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_collab_busy(true);
        self.as_mut().set_collab_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                queue_collab_error(
                    qt_thread,
                    "Collaboration requires an active Apple Account Store session".into(),
                );
                return;
            }
            let (_, lang) = current_locale();
            let (global_id, resolved_name) =
                resolve_playlist_global_id_async(&client, &lang, &pid, &pl_name).await;
            let res = tokio::task::spawn_blocking(move || {
                store.daap_end_collaboration(&global_id, &resolved_name)
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "End collaboration task panicked: {e}"
                )))
            });
            match res {
                Ok(_) => {
                    refresh_playlists_after_mutation(
                        &client,
                        &lang,
                        &pid,
                        Some(false),
                        true,
                        &qt_thread,
                    )
                    .await;
                    queue_collab_success(
                        qt_thread,
                        Some(String::new()),
                        None,
                        "Stopped playlist collaboration".into(),
                    );
                }
                Err(e) => {
                    queue_collab_error(qt_thread, format!("Could not stop collaboration: {e}"))
                }
            }
        });
    }

    pub fn join_playlist_collaboration(
        mut self: Pin<&mut Self>,
        playlist_id: &QString,
        invite_url: &QString,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let invite = invite_url.to_string().trim().to_owned();
        if pid.is_empty() && invite.is_empty() {
            return;
        }
        self.as_mut().set_collab_busy(true);
        self.as_mut().set_collab_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                queue_collab_error(
                    qt_thread,
                    "Collaboration requires an active Apple Account Store session".into(),
                );
                return;
            }
            let (_, lang) = current_locale();
            let (global_id, _) = if pid.is_empty() {
                (String::new(), String::new())
            } else {
                resolve_playlist_global_id_async(&client, &lang, &pid, "").await
            };
            let res = tokio::task::spawn_blocking(move || {
                store.daap_join_collaboration(&global_id, &invite)
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "Join collaboration task panicked: {e}"
                )))
            });
            match res {
                Ok(_) => {
                    if !pid.is_empty() {
                        refresh_playlists_after_mutation(
                            &client, &lang, &pid, None, false, &qt_thread,
                        )
                        .await;
                    }
                    queue_collab_success(
                        qt_thread,
                        None,
                        None,
                        "Joined collaborative playlist".into(),
                    );
                }
                Err(e) => {
                    queue_collab_error(qt_thread, format!("Could not join collaboration: {e}"))
                }
            }
        });
    }

    pub fn leave_playlist_collaboration(mut self: Pin<&mut Self>, playlist_id: &QString) {
        let pid = playlist_id.to_string().trim().to_owned();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_collab_busy(true);
        self.as_mut().set_collab_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                queue_collab_error(
                    qt_thread,
                    "Collaboration requires an active Apple Account Store session".into(),
                );
                return;
            }
            let (_, lang) = current_locale();
            let meta = resolve_playlist_collab_meta(&pid, &lang);
            let is_host = meta.is_collaborative_host;
            let can_edit = meta.can_edit;
            let (global_id, resolved_name) =
                resolve_playlist_global_id_async(&client, &lang, &pid, &meta.playlist_name).await;
            let res = tokio::task::spawn_blocking(move || {
                if is_host {
                    store
                        .daap_end_collaboration(&global_id, &resolved_name)
                        .map(|_| true)
                } else {
                    match store.daap_leave_collaboration(&global_id, &[]) {
                        Ok(_) => Ok(false),
                        Err(err) if can_edit && err.to_string().contains("500") => store
                            .daap_end_collaboration(&global_id, &resolved_name)
                            .map(|_| true),
                        Err(err) => Err(err),
                    }
                }
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "Leave collaboration task panicked: {e}"
                )))
            });
            match res {
                Ok(ended_as_host) => {
                    refresh_playlists_after_mutation(
                        &client,
                        &lang,
                        &pid,
                        Some(false),
                        true,
                        &qt_thread,
                    )
                    .await;
                    queue_collab_success(
                        qt_thread,
                        Some(String::new()),
                        None,
                        if ended_as_host {
                            "Stopped playlist collaboration".into()
                        } else {
                            "Left collaborative playlist".into()
                        },
                    );
                }
                Err(e) => {
                    queue_collab_error(qt_thread, format!("Could not leave collaboration: {e}"))
                }
            }
        });
    }

    pub fn remove_playlist_collaborator(
        mut self: Pin<&mut Self>,
        playlist_id: &QString,
        social_profile_id: &QString,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let spid = social_profile_id.to_string().trim().to_owned();
        if pid.is_empty() || spid.is_empty() {
            return;
        }
        self.as_mut().set_collab_busy(true);
        self.as_mut().set_collab_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                queue_collab_error(
                    qt_thread,
                    "Collaboration requires an active Apple Account Store session".into(),
                );
                return;
            }
            let (_, lang) = current_locale();
            let (global_id, _) = resolve_playlist_global_id_async(&client, &lang, &pid, "").await;
            let res = tokio::task::spawn_blocking(move || {
                store.daap_leave_collaboration(&global_id, &[spid.as_str()])
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "Remove collaborator task panicked: {e}"
                )))
            });
            match res {
                Ok(_) => {
                    invalidate_playlist_caches(&client, &pid).await;
                    queue_collab_success(qt_thread, None, None, "Removed collaborator".into());
                }
                Err(e) => {
                    queue_collab_error(qt_thread, format!("Could not remove collaborator: {e}"))
                }
            }
        });
    }

    pub fn approve_playlist_collaborator(
        mut self: Pin<&mut Self>,
        playlist_id: &QString,
        social_profile_id: &QString,
        approve: bool,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let spid = social_profile_id.to_string().trim().to_owned();
        if pid.is_empty() || spid.is_empty() {
            return;
        }
        self.as_mut().set_collab_busy(true);
        self.as_mut().set_collab_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                queue_collab_error(
                    qt_thread,
                    "Collaboration requires an active Apple Account Store session".into(),
                );
                return;
            }
            let (_, lang) = current_locale();
            let (global_id, _) = resolve_playlist_global_id_async(&client, &lang, &pid, "").await;
            let res = tokio::task::spawn_blocking(move || {
                store.daap_approve_collaborator(&global_id, &spid, approve)
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "Approve collaborator task panicked: {e}"
                )))
            });
            match res {
                Ok(_) => {
                    invalidate_playlist_caches(&client, &pid).await;
                    queue_collab_success(
                        qt_thread,
                        None,
                        None,
                        if approve {
                            "Approved collaborator".into()
                        } else {
                            "Declined collaborator".into()
                        },
                    );
                }
                Err(e) => queue_collab_error(
                    qt_thread,
                    format!("Could not update collaborator request: {e}"),
                ),
            }
        });
    }

    pub fn change_playlist_invite_type(
        mut self: Pin<&mut Self>,
        playlist_id: &QString,
        playlist_name: &QString,
        require_approval: bool,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let pl_name = playlist_name.to_string().trim().to_owned();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_collab_busy(true);
        self.as_mut().set_collab_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                queue_collab_error(
                    qt_thread,
                    "Collaboration requires an active Apple Account Store session".into(),
                );
                return;
            }
            let (_, lang) = current_locale();
            let (global_id, resolved_name) =
                resolve_playlist_global_id_async(&client, &lang, &pid, &pl_name).await;
            let invite_type = if require_approval {
                amuseic_apple_auth::daap::CollaboratorInviteType::ApprovalRequired
            } else {
                amuseic_apple_auth::daap::CollaboratorInviteType::Open
            };
            let res = tokio::task::spawn_blocking(move || {
                store.daap_change_collaboration_invite_type(&global_id, &resolved_name, invite_type)
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "Change invite type task panicked: {e}"
                )))
            });
            match res {
                Ok(resp) => {
                    invalidate_playlist_caches(&client, &pid).await;
                    let link = (!resp.invite_link.is_empty()).then_some(resp.invite_link);
                    let itype = if resp.invite_type != 0 {
                        resp.invite_type as i32
                    } else {
                        invite_type.as_u32() as i32
                    };
                    super::state::shared_library_store().update_playlist_collaboration_invite(
                        &pid,
                        link.as_deref(),
                        Some(itype as u32),
                    );
                    queue_collab_success(
                        qt_thread,
                        link,
                        Some(itype),
                        "Updated collaboration invite setting".into(),
                    );
                }
                Err(e) => {
                    queue_collab_error(qt_thread, format!("Could not update invite setting: {e}"))
                }
            }
        });
    }

    pub fn reset_playlist_invite_link(mut self: Pin<&mut Self>, playlist_id: &QString) {
        let pid = playlist_id.to_string().trim().to_owned();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_collab_busy(true);
        self.as_mut().set_collab_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let store = Arc::clone(shared_hls_backend().apple_store());
            if !store.is_signed_in() {
                queue_collab_error(
                    qt_thread,
                    "Collaboration requires an active Apple Account Store session".into(),
                );
                return;
            }
            let (_, lang) = current_locale();
            let (global_id, _) = resolve_playlist_global_id_async(&client, &lang, &pid, "").await;
            let res = tokio::task::spawn_blocking(move || {
                store.daap_refresh_collaboration_invite_link(&global_id)
            })
            .await
            .unwrap_or_else(|e| {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "Refresh invite link task panicked: {e}"
                )))
            });
            match res {
                Ok(resp) => {
                    invalidate_playlist_caches(&client, &pid).await;
                    let link = (!resp.invite_link.is_empty()).then_some(resp.invite_link);
                    let itype = (resp.invite_type != 0).then_some(resp.invite_type as i32);
                    super::state::shared_library_store().update_playlist_collaboration_invite(
                        &pid,
                        link.as_deref(),
                        itype.map(|v| v as u32),
                    );
                    queue_collab_success(
                        qt_thread,
                        link,
                        itype,
                        "Refreshed collaboration invite link".into(),
                    );
                }
                Err(e) => {
                    queue_collab_error(qt_thread, format!("Could not refresh invite link: {e}"))
                }
            }
        });
    }

    pub fn react_to_playlist_track(
        self: Pin<&mut Self>,
        playlist_id: &QString,
        track_id: &QString,
        emoji: &QString,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let tid = track_id.to_string().trim().to_owned();
        let emo = emoji.to_string().trim().to_owned();
        if pid.is_empty() || tid.is_empty() || emo.is_empty() {
            return;
        }
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            let apple_store = shared_hls_backend().apple_store();
            if apple_store.is_signed_in() {
                let meta = resolve_playlist_collab_meta(&pid, &lang);
                let (idx, adam_hint) =
                    resolve_collab_remove_targets(std::slice::from_ref(&tid), &meta.cached_tracks)
                        .into_iter()
                        .next()
                        .unwrap_or((None, tid.parse::<i64>().ok()));
                let store_bg = Arc::clone(apple_store);
                let gid = meta.global_id.clone();
                let name = meta.playlist_name.clone();
                let emo_bg = emo.clone();
                match tokio::task::spawn_blocking(move || {
                    store_bg.daap_react_to_collaborative_track(
                        &gid,
                        &name,
                        idx,
                        adam_hint,
                        Some(&emo_bg),
                        None,
                    )
                })
                .await
                {
                    Ok(Ok(_)) => {
                        invalidate_playlist_caches(&client, &pid).await;
                        queue_collab_success(qt_thread, None, None, "Reaction sent (DAAP)".into());
                        return;
                    }
                    Ok(Err(e)) => {
                        log_error(
                            "collab",
                            &format!("DAAP reaction failed, falling back to API: {e}"),
                        );
                    }
                    Err(e) => {
                        log_error("collab", &format!("DAAP reaction task join failed: {e}"));
                    }
                }
            }
            match amuseic_api::extended_endpoints::send_playlist_track_reaction(
                &client, &sf, &lang, &pid, &tid, &emo,
            )
            .await
            {
                Ok(_) => {
                    invalidate_playlist_caches(&client, &pid).await;
                    queue_collab_success(qt_thread, None, None, "Reaction sent".into());
                }
                Err(e) => {
                    log_error("collab", &format!("Failed to send reaction: {e}"));
                }
            }
        });
    }

    pub fn prepare_cropped_artwork_path(&self) -> QString {
        let ts_ms = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap_or_default()
            .as_millis();
        let pid = std::process::id();
        let path = std::env::temp_dir().join(format!("amuseic-playlist-crop-{pid}-{ts_ms}.png"));
        QString::from(path.to_string_lossy().as_ref())
    }

    pub fn save_playlist_edits(
        mut self: Pin<&mut Self>,
        playlist_id: &QString,
        title: &QString,
        description: &QString,
        is_public: bool,
        metadata_changed: bool,
        cover_mode: &QString,
        image_path: &QString,
        recipe_id: i32,
        palette_json: &QString,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let pl_name = title.to_string().trim().to_owned();
        let pl_desc = description.to_string();
        let mode = cover_mode.to_string().trim().to_owned();
        let raw_path = image_path.to_string().trim().to_owned();
        let palette_bg = palette_json.to_string();

        if pid.is_empty() || pl_name.is_empty() {
            return;
        }
        if !metadata_changed && mode != "custom" && mode != "preset" {
            let next = self.as_ref().playlist_edit_revision.wrapping_add(1);
            self.as_mut().set_playlist_edit_error(QString::default());
            self.as_mut().set_playlist_edit_busy(false);
            self.as_mut().set_playlist_edit_revision(next);
            return;
        }

        self.as_mut().set_playlist_edit_busy(true);
        self.as_mut().set_playlist_edit_error(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());

        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();

            if metadata_changed {
                let meta = resolve_playlist_collab_meta(&pid, &lang);
                let store = Arc::clone(shared_hls_backend().apple_store());
                let mut updated_via_daap = false;
                if store.is_signed_in() {
                    let gid = meta.global_id.clone();
                    let old_name = meta.playlist_name.clone();
                    let new_name = pl_name.clone();
                    let new_desc = pl_desc.clone();
                    let store_bg = Arc::clone(&store);
                    let daap_ok = if meta.is_collaborative {
                        matches!(
                            tokio::task::spawn_blocking(move || {
                                let upd = amuseic_apple_auth::daap::CollaborativeMetadataUpdate {
                                    name: Some(new_name),
                                    description: Some(new_desc),
                                    ..Default::default()
                                };
                                store_bg.daap_update_collaborative_metadata(&gid, &old_name, &upd)
                            })
                            .await,
                            Ok(Ok(_))
                        )
                    } else {
                        matches!(
                            tokio::task::spawn_blocking(move || {
                                store_bg.daap_update_playlist_metadata_with_options(
                                    &gid,
                                    &old_name,
                                    Some(&new_name),
                                    Some(&new_desc),
                                    &amuseic_apple_auth::DaapPlaylistMetadataOptions {
                                        is_public: Some(is_public),
                                        is_visible: Some(is_public),
                                        parent_id: None,
                                    },
                                )
                            })
                            .await,
                            Ok(Ok(_))
                        )
                    };
                    let mut daap_ok = daap_ok;
                    if !daap_ok && !meta.is_collaborative {
                        let gid = meta.global_id.clone();
                        let old_name = meta.playlist_name.clone();
                        let new_name = pl_name.clone();
                        let new_desc = pl_desc.clone();
                        let store_bg = Arc::clone(&store);
                        daap_ok = matches!(
                            tokio::task::spawn_blocking(move || {
                                let upd = amuseic_apple_auth::daap::CollaborativeMetadataUpdate {
                                    name: Some(new_name),
                                    description: Some(new_desc),
                                    ..Default::default()
                                };
                                store_bg.daap_update_collaborative_metadata(&gid, &old_name, &upd)
                            })
                            .await,
                            Ok(Ok(_))
                        );
                    }
                    if !daap_ok {
                        queue_playlist_edit_error(qt_thread, "DAAP update playlist failed".into());
                        return;
                    }
                    updated_via_daap = true;
                }
                if !updated_via_daap
                    && let Err(e) = amuseic_api::extended_endpoints::update_library_playlist(
                        &client,
                        &lang,
                        &pid,
                        Some(&pl_name),
                        Some(&pl_desc),
                        Some(is_public),
                    )
                    .await
                {
                    queue_playlist_edit_error(qt_thread, format!("Update playlist failed: {e}"));
                    return;
                }
            }

            if mode == "custom" && !raw_path.is_empty() {
                let local_path = resolve_local_file_path(&raw_path);
                let store = Arc::clone(shared_hls_backend().apple_store());
                if !store.is_signed_in() {
                    cleanup_temp_cropped_artwork(&local_path);
                    queue_playlist_edit_error(
                        qt_thread,
                        "Playlist cover upload requires an active Apple Account Store session"
                            .into(),
                    );
                    return;
                }
                log_info("library", &format!("Uploading playlist artwork for {pid}…"));
                let pid_bg = pid.clone();
                let name_bg = pl_name.clone();
                let path_for_upload = local_path.clone();
                let upload_res = tokio::task::spawn_blocking(move || {
                    store.upload_playlist_artwork(&pid_bg, &name_bg, &path_for_upload)
                })
                .await
                .unwrap_or_else(|e| {
                    Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                        "Artwork upload task panicked: {e}"
                    )))
                });
                cleanup_temp_cropped_artwork(&local_path);
                match upload_res {
                    Ok(token) => log_info(
                        "library",
                        &format!("Updated playlist artwork (token={token})"),
                    ),
                    Err(e) => {
                        queue_playlist_edit_error(
                            qt_thread,
                            format!("Playlist artwork upload failed: {e}"),
                        );
                        return;
                    }
                }
            } else if mode == "preset" {
                let store = Arc::clone(shared_hls_backend().apple_store());
                if !store.is_signed_in() {
                    queue_playlist_edit_error(
                        qt_thread,
                        "Playlist cover preset requires an active Apple Account Store session"
                            .into(),
                    );
                    return;
                }
                log_info(
                    "library",
                    &format!("Applying playlist cover preset ({recipe_id}) for {pid}…"),
                );
                let pid_bg = pid.clone();
                let name_bg = pl_name.clone();
                let res = tokio::task::spawn_blocking(move || {
                    let palette_opt =
                        (!palette_bg.trim().is_empty()).then_some(palette_bg.as_str());
                    store.set_playlist_cover_recipe(&pid_bg, &name_bg, recipe_id, palette_opt)
                })
                .await
                .unwrap_or_else(|e| {
                    Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                        "Cover preset task panicked: {e}"
                    )))
                });
                if let Err(e) = res {
                    queue_playlist_edit_error(
                        qt_thread,
                        format!("Playlist cover preset failed: {e}"),
                    );
                    return;
                }
            }

            if mode == "custom" || mode == "preset" {
                super::state::shared_library_store().clear_playlist_bg_color(&pid);
            } else {
                super::state::shared_library_store()
                    .invalidate_detail(LibraryDetailKind::Playlist, &pid);
            }
            client
                .invalidate_cache_containing("/me/library/playlist-folders")
                .await;
            client
                .invalidate_cache_containing("/me/library/playlists")
                .await;
            client.invalidate_cache_containing(&pid).await;

            let is_daap = shared_hls_backend().apple_store().is_signed_in();
            let mut has_artwork = false;
            let mut refreshed_playlists_json: Option<String> = None;
            if !is_daap
                && let Ok(pl_page) = endpoints::fetch_library_all_playlists(&client, &lang).await
            {
                let items: Vec<amuseic_core::models::LockupItem> =
                    pl_page.shelves.into_iter().flat_map(|s| s.items).collect();
                has_artwork = playlist_has_artwork(&items, &pid);
                super::state::shared_library_store().save_playlists(items.clone());
                refreshed_playlists_json = serde_json::to_string(&items).ok();
            }

            let qt_done = qt_thread.clone();
            let _ = qt_done.queue(move |mut qobj| {
                if let Some(pl_json) = refreshed_playlists_json {
                    qobj.as_mut().set_playlists_json(QString::from(&pl_json));
                }
                qobj.as_mut().set_playlist_edit_busy(false);
                qobj.as_mut().set_playlist_edit_error(QString::default());
                let next_edit = qobj.as_ref().playlist_edit_revision.wrapping_add(1);
                qobj.as_mut().set_playlist_edit_revision(next_edit);
                let next_lib = qobj.as_ref().library_revision.wrapping_add(1);
                qobj.as_mut().set_library_revision(next_lib);
            });
            log_info("library", &format!("Saved playlist edits for “{pl_name}”"));

            if is_daap {
                super::library_sync::spawn_library_sync(false);
            }

            // Apple renders preset covers asynchronously after DAAP containers/edit.
            if !is_daap && mode == "preset" && !has_artwork {
                for delay_secs in [2u64, 3, 5] {
                    tokio::time::sleep(std::time::Duration::from_secs(delay_secs)).await;
                    super::state::shared_library_store()
                        .invalidate_detail(LibraryDetailKind::Playlist, &pid);
                    client
                        .invalidate_cache_containing("/me/library/playlist-folders")
                        .await;
                    client
                        .invalidate_cache_containing("/me/library/playlists")
                        .await;
                    client.invalidate_cache_containing(&pid).await;
                    if let Ok(pl_page) =
                        endpoints::fetch_library_all_playlists(&client, &lang).await
                    {
                        let items: Vec<amuseic_core::models::LockupItem> =
                            pl_page.shelves.into_iter().flat_map(|s| s.items).collect();
                        let ready = playlist_has_artwork(&items, &pid);
                        super::state::shared_library_store().save_playlists(items.clone());
                        let pl_json = serde_json::to_string(&items).unwrap_or_else(|_| "[]".into());
                        let _ = qt_thread.queue(move |mut qobj| {
                            qobj.as_mut().set_playlists_json(QString::from(&pl_json));
                        });
                        if ready {
                            queue_library_mutated(
                                qt_thread.clone(),
                                format!("Refreshed playlist cover preset ({recipe_id})"),
                            );
                            break;
                        }
                    }
                }
            }
        });
    }

    pub fn reorder_playlist_tracks(
        self: Pin<&mut Self>,
        playlist_id: &QString,
        from_index: i32,
        to_index: i32,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        if pid.is_empty() || from_index < 0 || to_index < 0 || from_index == to_index {
            return;
        }
        let from_idx = from_index as usize;
        let to_idx = to_index as usize;
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let meta = resolve_playlist_collab_meta(&pid, &lang);
            let store = Arc::clone(shared_hls_backend().apple_store());
            if store.is_signed_in() {
                if meta.is_collaborative {
                    let store_bg = Arc::clone(&store);
                    let gid = meta.global_id.clone();
                    let name = meta.playlist_name.clone();
                    let daap_res = tokio::task::spawn_blocking(move || {
                        store_bg.daap_move_collaborative_track(&gid, &name, from_idx, to_idx)
                    })
                    .await;
                    match daap_res {
                        Ok(Ok(_)) => {
                            invalidate_playlist_caches(&client, &pid).await;
                            queue_library_mutated(
                                qt_thread,
                                "Reordered collaborative playlist tracks".into(),
                            );
                            return;
                        }
                        Ok(Err(e)) => log_error(
                            "library",
                            &format!("DAAP collaborative move failed: {e}"),
                        ),
                        Err(e) => log_error("library", &format!("DAAP move task panicked: {e}")),
                    }
                } else {
                    if from_idx < meta.cached_tracks.len() && to_idx < meta.cached_tracks.len() {
                        let mut reordered = meta.cached_tracks.clone();
                        let moved = reordered.remove(from_idx);
                        reordered.insert(to_idx, moved);
                        let refs = resolve_daap_playlist_track_refs_from_tracks(&reordered);
                        if refs.len() == reordered.len() {
                            let store_bg = Arc::clone(&store);
                            let gid = meta.global_id.clone();
                            let name = meta.playlist_name.clone();
                            let daap_res = tokio::task::spawn_blocking(move || {
                                store_bg.daap_edit_playlist_tracks(&gid, &name, &refs)
                            })
                            .await;
                            match daap_res {
                                Ok(Ok(_)) => {
                                    invalidate_playlist_caches(&client, &pid).await;
                                    queue_library_mutated(
                                        qt_thread,
                                        "Reordered playlist tracks (DAAP)".into(),
                                    );
                                    super::library_sync::spawn_library_sync(false);
                                    return;
                                }
                                Ok(Err(e)) => log_error(
                                    "library",
                                    &format!(
                                        "DAAP playlist reorder failed, trying DAAP collaborative move: {e}"
                                    ),
                                ),
                                Err(e) => {
                                    log_error("library", &format!("DAAP reorder task panicked: {e}"))
                                }
                            }
                        }
                    }
                    let store_bg = Arc::clone(&store);
                    let gid = meta.global_id.clone();
                    let name = meta.playlist_name.clone();
                    let daap_res = tokio::task::spawn_blocking(move || {
                        store_bg.daap_move_collaborative_track(&gid, &name, from_idx, to_idx)
                    })
                    .await;
                    match daap_res {
                        Ok(Ok(_)) => {
                            invalidate_playlist_caches(&client, &pid).await;
                            queue_library_mutated(
                                qt_thread,
                                "Reordered collaborative playlist tracks".into(),
                            );
                            super::library_sync::spawn_library_sync(false);
                        }
                        Ok(Err(e)) => {
                            log_error("library", &format!("DAAP reorder playlist failed: {e}"));
                        }
                        Err(e) => {
                            log_error("library", &format!("DAAP reorder task panicked: {e}"));
                        }
                    }
                }
                return;
            }

            match amuseic_api::extended_endpoints::fetch_library_playlist_track_ids(
                &client, &lang, &pid,
            )
            .await
            {
                Ok(mut items) => {
                    if from_idx >= items.len() || to_idx >= items.len() {
                        return;
                    }
                    let moved = items.remove(from_idx);
                    items.insert(to_idx, moved);
                    let pairs: Vec<(&str, &str)> = items
                        .iter()
                        .map(|(id, kind)| (id.as_str(), kind.as_str()))
                        .collect();
                    match amuseic_api::extended_endpoints::reorder_library_playlist_tracks(
                        &client, &lang, &pid, &pairs,
                    )
                    .await
                    {
                        Ok(_) => {
                            invalidate_playlist_caches(&client, &pid).await;
                            queue_library_mutated(qt_thread, "Reordered playlist tracks".into());
                        }
                        Err(amp_err) => {
                            log_error("library", &format!("Reorder playlist failed: {amp_err}"));
                        }
                    }
                }
                Err(e) => log_error(
                    "library",
                    &format!("Fetch playlist track IDs for reorder failed: {e}"),
                ),
            }
        });
    }

    pub fn replace_playlist_tracks(
        self: Pin<&mut Self>,
        playlist_id: &QString,
        tracks_json: &QString,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let raw = tracks_json.to_string();
        if pid.is_empty() {
            return;
        }
        #[derive(Deserialize)]
        struct TrackRef {
            id: String,
            #[serde(default)]
            kind: String,
            #[serde(default)]
            catalog_id: String,
        }
        let parsed: Vec<TrackRef> = match serde_json::from_str(&raw) {
            Ok(v) => v,
            Err(e) => {
                log_error(
                    "library",
                    &format!("Invalid tracks_json for replace_playlist_tracks: {e}"),
                );
                return;
            }
        };
        let owned_entries: Vec<(String, String, String)> = parsed
            .into_iter()
            .filter(|t| !t.id.trim().is_empty())
            .map(|t| {
                let id = t.id.trim().to_owned();
                let kind = match t.kind.trim() {
                    "library-songs" | "library-music-videos" | "songs" | "music-videos" => {
                        t.kind.trim().to_owned()
                    }
                    _ => {
                        if id.starts_with("i.") {
                            "library-songs".to_owned()
                        } else {
                            "songs".to_owned()
                        }
                    }
                };
                (id, kind, t.catalog_id.trim().to_owned())
            })
            .collect();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let meta = resolve_playlist_collab_meta(&pid, &lang);
            let store = Arc::clone(shared_hls_backend().apple_store());
            if store.is_signed_in() {
                if meta.is_collaborative {
                    let raw_ids: Vec<String> = owned_entries
                        .iter()
                        .map(|(id, _, cid)| {
                            if !cid.is_empty() {
                                cid.clone()
                            } else {
                                id.clone()
                            }
                        })
                        .collect();
                    let adam_ids =
                        resolve_numeric_adam_ids(&client, &lang, &raw_ids, &meta.cached_tracks)
                            .await;
                    let store_bg = Arc::clone(&store);
                    let gid = meta.global_id.clone();
                    let name = meta.playlist_name.clone();
                    let daap_res = tokio::task::spawn_blocking(move || {
                        store_bg.daap_replace_collaborative_tracks(&gid, &name, &adam_ids, None)
                    })
                    .await;
                    match daap_res {
                        Ok(Ok(_)) => {
                            invalidate_playlist_caches(&client, &pid).await;
                            queue_library_mutated(
                                qt_thread,
                                "Updated collaborative playlist tracks".into(),
                            );
                            return;
                        }
                        Ok(Err(e)) => log_error(
                            "library",
                            &format!("DAAP collaborative replace failed: {e}"),
                        ),
                        Err(e) => log_error("library", &format!("DAAP replace task panicked: {e}")),
                    }
                } else {
                    let mut refs = Vec::with_capacity(owned_entries.len());
                    let lib_store = super::state::shared_library_store();
                    let mut all_resolved = true;
                    for (id, _, cid) in &owned_entries {
                        if let Some(daap_id) = lib_store.find_daap_ids_for_ref(id).into_iter().next() {
                            refs.push(amuseic_apple_auth::DaapPlaylistTrackRef::DaapId(daap_id));
                        } else if let Ok(n) = cid.parse::<u64>()
                            && n > 0
                        {
                            refs.push(amuseic_apple_auth::DaapPlaylistTrackRef::AdamId(n));
                        } else if let Ok(n) = id.parse::<u64>()
                            && n > 0
                        {
                            refs.push(amuseic_apple_auth::DaapPlaylistTrackRef::AdamId(n));
                        } else {
                            let fallback_ids = resolve_numeric_adam_ids(
                                &client,
                                &lang,
                                std::slice::from_ref(id),
                                &meta.cached_tracks,
                            )
                            .await;
                            if let Some(&n) = fallback_ids.first()
                                && let Ok(u) = u64::try_from(n)
                                && u > 0
                            {
                                refs.push(amuseic_apple_auth::DaapPlaylistTrackRef::AdamId(u));
                            } else {
                                all_resolved = false;
                                break;
                            }
                        }
                    }
                    if all_resolved {
                        let store_bg = Arc::clone(&store);
                        let gid = meta.global_id.clone();
                        let name = meta.playlist_name.clone();
                        let daap_res = tokio::task::spawn_blocking(move || {
                            store_bg.daap_edit_playlist_tracks(&gid, &name, &refs)
                        })
                        .await;
                        match daap_res {
                            Ok(Ok(_)) => {
                                invalidate_playlist_caches(&client, &pid).await;
                                queue_library_mutated(
                                    qt_thread,
                                    "Updated playlist tracks (DAAP)".into(),
                                );
                                super::library_sync::spawn_library_sync(false);
                                return;
                            }
                            Ok(Err(e)) => log_error(
                                "library",
                                &format!(
                                    "DAAP playlist replace failed, trying DAAP collaborative replace: {e}"
                                ),
                            ),
                            Err(e) => {
                                log_error("library", &format!("DAAP replace task panicked: {e}"))
                            }
                        }
                    }
                    let raw_ids: Vec<String> = owned_entries
                        .iter()
                        .map(|(id, _, cid)| {
                            if !cid.is_empty() {
                                cid.clone()
                            } else {
                                id.clone()
                            }
                        })
                        .collect();
                    let adam_ids =
                        resolve_numeric_adam_ids(&client, &lang, &raw_ids, &meta.cached_tracks)
                            .await;
                    let store_bg = Arc::clone(&store);
                    let gid = meta.global_id.clone();
                    let name = meta.playlist_name.clone();
                    let daap_res = tokio::task::spawn_blocking(move || {
                        store_bg.daap_replace_collaborative_tracks(&gid, &name, &adam_ids, None)
                    })
                    .await;
                    match daap_res {
                        Ok(Ok(_)) => {
                            invalidate_playlist_caches(&client, &pid).await;
                            queue_library_mutated(
                                qt_thread,
                                "Updated collaborative playlist tracks".into(),
                            );
                            super::library_sync::spawn_library_sync(false);
                        }
                        Ok(Err(e)) => log_error(
                            "library",
                            &format!("DAAP replace playlist tracks failed: {e}"),
                        ),
                        Err(e) => log_error("library", &format!("DAAP replace task panicked: {e}")),
                    }
                }
                return;
            }

            let pairs: Vec<(&str, &str)> = owned_entries
                .iter()
                .map(|(id, kind, _)| (id.as_str(), kind.as_str()))
                .collect();
            match amuseic_api::extended_endpoints::reorder_library_playlist_tracks(
                &client, &lang, &pid, &pairs,
            )
            .await
            {
                Ok(_) => {
                    invalidate_playlist_caches(&client, &pid).await;
                    queue_library_mutated(qt_thread, "Updated playlist tracks".into());
                }
                Err(amp_err) => {
                    log_error(
                        "library",
                        &format!("Replace playlist tracks failed: {amp_err}"),
                    );
                }
            }
        });
    }

    pub fn delete_playlist(self: Pin<&mut Self>, playlist_id: &QString) {
        let pid = playlist_id.to_string().trim().to_owned();
        if pid.is_empty() {
            return;
        }
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let apple_store = Arc::clone(shared_hls_backend().apple_store());
            if apple_store.is_signed_in() {
                let meta = resolve_playlist_collab_meta(&pid, &lang);
                let store_bg = Arc::clone(&apple_store);
                let gid = meta.global_id.clone();
                let name = meta.playlist_name.clone();
                let daap_res =
                    tokio::task::spawn_blocking(move || store_bg.daap_delete_playlist(&gid, &name))
                        .await
                        .unwrap_or_else(|e| {
                            Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                                "DAAP delete playlist task panicked: {e}"
                            )))
                        });
                match daap_res {
                    Ok(_) => {
                        let store = super::state::shared_library_store();
                        store.remove_item_locally(&pid);
                        store.invalidate_detail(LibraryDetailKind::Playlist, &pid);
                        store.invalidate_details_of_kind(LibraryDetailKind::PlaylistFolder);
                        if let Some(items) = store.playlists_items() {
                            let pl_json =
                                serde_json::to_string(&items).unwrap_or_else(|_| "[]".into());
                            let _ = qt_thread.queue(move |mut qobj| {
                                qobj.as_mut().set_playlists_json(QString::from(&pl_json));
                            });
                        }
                        queue_library_mutated(qt_thread, "Deleted playlist (DAAP)".into());
                        super::library_sync::spawn_library_sync(false);
                        return;
                    }
                    Err(e) => {
                        log_error("library", &format!("DAAP delete playlist failed: {e}"));
                    }
                }
                return;
            }
            match amuseic_api::extended_endpoints::delete_library_playlist(&client, &lang, &pid)
                .await
            {
                Ok(()) => {
                    let store = super::state::shared_library_store();
                    store.remove_item_locally(&pid);
                    store.invalidate_detail(LibraryDetailKind::Playlist, &pid);
                    store.invalidate_details_of_kind(LibraryDetailKind::PlaylistFolder);
                    if let Ok(pl_page) =
                        endpoints::fetch_library_all_playlists(&client, &lang).await
                    {
                        let items: Vec<amuseic_core::models::LockupItem> =
                            pl_page.shelves.into_iter().flat_map(|s| s.items).collect();
                        store.save_playlists(items.clone());
                        let pl_json = serde_json::to_string(&items).unwrap_or_else(|_| "[]".into());
                        let _ = qt_thread.queue(move |mut qobj| {
                            qobj.as_mut().set_playlists_json(QString::from(&pl_json));
                        });
                    }
                    queue_library_mutated(qt_thread, "Deleted playlist".into());
                }
                Err(e) => log_error("library", &format!("Delete playlist failed: {e}")),
            }
        });
    }

    pub fn search_playlist_add_tracks(mut self: Pin<&mut Self>, term: &QString) {
        let query = term.to_string().trim().to_owned();
        if query.is_empty() {
            self.as_mut().set_playlist_search_busy(false);
            self.as_mut()
                .set_playlist_search_results_json(QString::from("[]"));
            return;
        }
        self.as_mut().set_playlist_search_busy(true);
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            let json_str = match amuseic_api::extended_endpoints::search_songs_for_playlist(
                &client, &sf, &lang, &query,
            )
            .await
            {
                Ok(val) => serde_json::to_string(&val).unwrap_or_else(|_| "[]".into()),
                Err(e) => {
                    log_error("library", &format!("Playlist add-songs search failed: {e}"));
                    "[]".to_owned()
                }
            };
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut()
                    .set_playlist_search_results_json(QString::from(&json_str));
                qobj.as_mut().set_playlist_search_busy(false);
            });
        });
    }

    pub fn clear_playlist_search(mut self: Pin<&mut Self>) {
        self.as_mut().set_playlist_search_busy(false);
        self.as_mut()
            .set_playlist_search_results_json(QString::from("[]"));
    }

    pub fn move_playlist_to_folder(
        self: Pin<&mut Self>,
        playlist_id: &QString,
        folder_id: &QString,
    ) {
        let pid = playlist_id.to_string().trim().to_owned();
        let fid = folder_id.to_string().trim().to_owned();
        if pid.is_empty() || fid.is_empty() {
            return;
        }
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            match amuseic_api::extended_endpoints::move_library_playlist_to_folder(
                &client, &lang, &pid, &fid,
            )
            .await
            {
                Ok(_) => {
                    super::state::shared_library_store()
                        .invalidate_details_of_kind(LibraryDetailKind::PlaylistFolder);
                    if shared_hls_backend().apple_store().is_signed_in() {
                        super::library_sync::spawn_library_sync(false);
                    } else if let Ok(pl_page) =
                        endpoints::fetch_library_all_playlists(&client, &lang).await
                    {
                        let items: Vec<amuseic_core::models::LockupItem> =
                            pl_page.shelves.into_iter().flat_map(|s| s.items).collect();
                        super::state::shared_library_store().save_playlists(items.clone());
                        let pl_json = serde_json::to_string(&items).unwrap_or_else(|_| "[]".into());
                        let _ = qt_thread.queue(move |mut qobj| {
                            qobj.as_mut().set_playlists_json(QString::from(&pl_json));
                        });
                    }
                    queue_library_mutated(qt_thread, "Moved playlist to folder".into());
                }
                Err(e) => log_error("library", &format!("Move playlist to folder failed: {e}")),
            }
        });
    }

    pub fn create_playlist_folder(self: Pin<&mut Self>, name: &QString) {
        let folder_name = name.to_string().trim().to_owned();
        if folder_name.is_empty() {
            return;
        }
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            match amuseic_api::extended_endpoints::create_library_playlist_folder(
                &client,
                &lang,
                &folder_name,
            )
            .await
            {
                Ok(_) => {
                    if shared_hls_backend().apple_store().is_signed_in() {
                        super::library_sync::spawn_library_sync(false);
                    } else if let Ok(pl_page) =
                        endpoints::fetch_library_all_playlists(&client, &lang).await
                    {
                        let items: Vec<amuseic_core::models::LockupItem> =
                            pl_page.shelves.into_iter().flat_map(|s| s.items).collect();
                        let pl_json = serde_json::to_string(&items).unwrap_or_else(|_| "[]".into());
                        let _ = qt_thread.queue(move |mut qobj| {
                            qobj.as_mut().set_playlists_json(QString::from(&pl_json));
                        });
                    }
                    queue_library_mutated(qt_thread, format!("Created folder “{folder_name}”"));
                }
                Err(e) => log_error("library", &format!("Create playlist folder failed: {e}")),
            }
        });
    }

    pub fn update_notification_settings(
        self: Pin<&mut Self>,
        artists_and_shows: bool,
        friends: bool,
    ) {
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            if let Err(e) = amuseic_api::extended_endpoints::update_notification_settings(
                &client,
                &lang,
                artists_and_shows,
                friends,
            )
            .await
            {
                log_error(
                    "settings",
                    &format!("Update notification settings failed: {e}"),
                );
            }
        });
    }

    pub fn follow_social_profile(mut self: Pin<&mut Self>, profile_id: &QString, follow: bool) {
        let pid = profile_id.to_string();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_social_busy(true);
        self.as_mut().set_social_status_message(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let res = if follow {
                amuseic_api::extended_endpoints::follow_social_profiles(
                    &client,
                    &lang,
                    &[pid.as_str()],
                )
                .await
            } else {
                amuseic_api::extended_endpoints::unfollow_social_profile(&client, &lang, &pid).await
            };
            match res {
                Ok(()) => {
                    client.invalidate_cache_containing("/social").await;
                    queue_social_mutated(
                        qt_thread,
                        if follow {
                            "Followed profile".into()
                        } else {
                            "Unfollowed profile".into()
                        },
                    );
                }
                Err(e) => {
                    queue_social_error(qt_thread, format!("Social follow update failed: {e}"))
                }
            }
        });
    }

    /// Emits `library_share_url_resolved`, with an empty url when the item has no public link.
    pub fn resolve_library_share_url(
        self: Pin<&mut Self>,
        action_id: &QString,
        kind: &QString,
        id: &QString,
        catalog_id: &QString,
    ) {
        let (action_id, kind) = (action_id.clone(), kind.clone());
        let (kind_name, id, catalog_id) =
            (kind.to_string(), id.to_string(), catalog_id.to_string());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            let mut result = endpoints::fetch_library_share_url(
                &client,
                &sf,
                &lang,
                &kind_name,
                &id,
                &catalog_id,
            )
            .await;
            if matches!(result, Ok(None))
                && kind_name.ends_with("albums")
                && let Some(album) = super::state::shared_library_store().local_album_detail(&id)
            {
                result =
                    endpoints::fetch_album_share_url_from_songs(&client, &sf, &lang, &album.tracks)
                        .await;
            }
            let url = match result {
                Ok(url) => url.unwrap_or_default(),
                Err(e) => {
                    log_error("share", &format!("share link for {id} failed: {e}"));
                    queue_library_toast(&qt_thread, "Amuseic.Share.Failed");
                    return;
                }
            };
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut()
                    .library_share_url_resolved(action_id, kind, QString::from(&url));
            });
        });
    }

    pub fn cancel_follow_request(mut self: Pin<&mut Self>, profile_id: &QString) {
        let pid = profile_id.to_string();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_social_busy(true);
        self.as_mut().set_social_status_message(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            match amuseic_api::extended_endpoints::cancel_follow_request(&client, &lang, &pid).await
            {
                Ok(()) => {
                    client.invalidate_cache_containing("/social").await;
                    queue_social_mutated(qt_thread, "Cancelled follow request".into());
                }
                Err(e) => {
                    queue_social_error(qt_thread, format!("Cancel follow request failed: {e}"))
                }
            }
        });
    }

    pub fn accept_follow_request(mut self: Pin<&mut Self>, profile_id: &QString) {
        let pid = profile_id.to_string();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_social_busy(true);
        self.as_mut().set_social_status_message(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            match amuseic_api::extended_endpoints::accept_follow_request(&client, &lang, &pid).await
            {
                Ok(()) => {
                    client.invalidate_cache_containing("/social").await;
                    queue_social_mutated(qt_thread, "Accepted follow request".into());
                }
                Err(e) => {
                    queue_social_error(qt_thread, format!("Accept follow request failed: {e}"))
                }
            }
        });
    }

    pub fn accept_all_follow_requests(mut self: Pin<&mut Self>, profile_ids_json: &QString) {
        let ids: Vec<String> = serde_json::from_str::<Vec<String>>(&profile_ids_json.to_string())
            .unwrap_or_default()
            .into_iter()
            .filter(|s| !s.trim().is_empty())
            .collect();
        if ids.is_empty() {
            return;
        }
        self.as_mut().set_social_busy(true);
        self.as_mut().set_social_status_message(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let refs: Vec<&str> = ids.iter().map(String::as_str).collect();
            match amuseic_api::extended_endpoints::accept_follow_requests_batch(
                &client, &lang, &refs,
            )
            .await
            {
                Ok(()) => {
                    client.invalidate_cache_containing("/social").await;
                    queue_social_mutated(qt_thread, "Accepted all follow requests".into());
                }
                Err(e) => {
                    queue_social_error(qt_thread, format!("Accept all follow requests failed: {e}"))
                }
            }
        });
    }

    pub fn reject_follow_request(mut self: Pin<&mut Self>, profile_id: &QString) {
        let pid = profile_id.to_string();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_social_busy(true);
        self.as_mut().set_social_status_message(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            match amuseic_api::extended_endpoints::reject_follow_request(&client, &lang, &pid).await
            {
                Ok(()) => {
                    client.invalidate_cache_containing("/social").await;
                    queue_social_mutated(qt_thread, "Declined follow request".into());
                }
                Err(e) => {
                    queue_social_error(qt_thread, format!("Decline follow request failed: {e}"))
                }
            }
        });
    }

    pub fn remove_follower(mut self: Pin<&mut Self>, profile_id: &QString) {
        let pid = profile_id.to_string();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_social_busy(true);
        self.as_mut().set_social_status_message(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            match amuseic_api::extended_endpoints::remove_follower(&client, &lang, &pid).await {
                Ok(()) => {
                    client.invalidate_cache_containing("/social").await;
                    queue_social_mutated(qt_thread, "Removed follower".into());
                }
                Err(e) => queue_social_error(qt_thread, format!("Remove follower failed: {e}")),
            }
        });
    }

    pub fn block_social_profile(mut self: Pin<&mut Self>, profile_id: &QString, block: bool) {
        let pid = profile_id.to_string();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_social_busy(true);
        self.as_mut().set_social_status_message(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let res = if block {
                amuseic_api::extended_endpoints::block_social_profile(&client, &lang, &pid).await
            } else {
                amuseic_api::extended_endpoints::unblock_social_profile(&client, &lang, &pid).await
            };
            match res {
                Ok(()) => {
                    client.invalidate_cache_containing("/social").await;
                    queue_social_mutated(
                        qt_thread,
                        if block {
                            "Blocked profile".into()
                        } else {
                            "Unblocked profile".into()
                        },
                    );
                }
                Err(e) => queue_social_error(qt_thread, format!("Social block update failed: {e}")),
            }
        });
    }

    pub fn remove_recommended_friend(mut self: Pin<&mut Self>, profile_id: &QString) {
        let pid = profile_id.to_string();
        if pid.is_empty() {
            return;
        }
        self.as_mut().set_social_busy(true);
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            match amuseic_api::extended_endpoints::remove_recommended_friend(&client, &lang, &pid)
                .await
            {
                Ok(()) => {
                    client.invalidate_cache_containing("/social").await;
                    queue_social_mutated(qt_thread, "Removed recommended friend".into());
                }
                Err(e) => {
                    queue_social_error(qt_thread, format!("Remove recommended friend failed: {e}"))
                }
            }
        });
    }

    pub fn refresh_social_badging(self: Pin<&mut Self>, force_refresh: bool) {
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            if let Ok(map) =
                endpoints::fetch_resolved_social_badging_map(&client, &sf, &lang, force_refresh)
                    .await
            {
                let json = serde_json::to_string(&map).unwrap_or_else(|_| "{}".into());
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_social_badging_json(QString::from(&json));
                });
            }
        });
    }

    pub fn search_social_profiles(mut self: Pin<&mut Self>, term: &QString) {
        let query = term.to_string().trim().to_owned();
        if query.is_empty() {
            self.as_mut().set_social_search_busy(false);
            self.as_mut()
                .set_social_search_results_json(QString::from("[]"));
            return;
        }
        self.as_mut().set_social_search_busy(true);
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            let json_str = match amuseic_api::extended_endpoints::search_social_profiles(
                &client, &sf, &lang, &query,
            )
            .await
            {
                Ok(val) => serde_json::to_string(&val).unwrap_or_else(|_| "[]".into()),
                Err(e) => {
                    log_error("social", &format!("Social profile search failed: {e}"));
                    "[]".to_owned()
                }
            };
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut()
                    .set_social_search_results_json(QString::from(&json_str));
                qobj.as_mut().set_social_search_busy(false);
            });
        });
    }

    pub fn clear_social_search(mut self: Pin<&mut Self>) {
        self.as_mut().set_social_search_busy(false);
        self.as_mut()
            .set_social_search_results_json(QString::from("[]"));
    }

    pub fn load_social_profile_editor(mut self: Pin<&mut Self>) {
        self.as_mut().set_social_busy(true);
        self.as_mut().set_social_status_message(QString::default());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            match endpoints::fetch_social_profile_editor_data(&client, &lang).await {
                Ok(val) => {
                    let json = serde_json::to_string(&val).unwrap_or_else(|_| "{}".into());
                    let _ = qt_thread.queue(move |mut qobj| {
                        qobj.as_mut()
                            .set_social_profile_editor_json(QString::from(&json));
                        qobj.as_mut().set_social_busy(false);
                    });
                }
                Err(e) => {
                    queue_social_error(qt_thread, format!("Could not load profile editor: {e}"))
                }
            }
        });
    }

    #[allow(clippy::too_many_arguments)]
    pub fn save_social_profile(
        mut self: Pin<&mut Self>,
        name: &QString,
        handle: &QString,
        is_private: bool,
        hide_listening_to: bool,
        shared_playlist_ids_json: &QString,
        avatar_mode: &QString,
        avatar_image_path: &QString,
    ) {
        let clean_name = name.to_string().trim().to_owned();
        let clean_handle = handle.to_string().trim().trim_start_matches('@').to_owned();
        let shared_ids: Vec<String> =
            serde_json::from_str(&shared_playlist_ids_json.to_string()).unwrap_or_default();
        let mode = avatar_mode.to_string().trim().to_owned();
        let raw_avatar_path = avatar_image_path.to_string().trim().to_owned();

        self.as_mut().set_social_busy(true);
        self.as_mut().set_social_status_message(QString::default());
        let qt_thread = self.qt_thread();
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
                    cleanup_temp_cropped_artwork(&local_path);
                    queue_social_error(
                        qt_thread,
                        "Profile photo upload requires an active Apple Account Store session"
                            .into(),
                    );
                    return;
                }
                let path_for_upload = local_path.clone();
                let upload_res = tokio::task::spawn_blocking(move || {
                    store.upload_profile_artwork(&path_for_upload)
                })
                .await
                .unwrap_or_else(|e| {
                    Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                        "Profile photo upload task panicked: {e}"
                    )))
                });
                cleanup_temp_cropped_artwork(&local_path);
                match upload_res {
                    Ok(token) => {
                        attrs.insert("artworkToken".into(), serde_json::Value::String(token));
                    }
                    Err(e) => {
                        queue_social_error(qt_thread, format!("Profile photo upload failed: {e}"));
                        return;
                    }
                }
            } else if mode == "remove" {
                // Apple Music clears the profile avatar when artworkToken is a single space.
                attrs.insert("artworkToken".into(), serde_json::Value::String(" ".into()));
            }

            if let Err(e) = amuseic_api::extended_endpoints::update_me_social_profile(
                &client,
                &lang,
                serde_json::Value::Object(attrs),
                false,
            )
            .await
            {
                let raw_err = e.to_string();
                let mut err_msg = format!("Could not update profile: {raw_err}");
                if raw_err.to_ascii_lowercase().contains("handle")
                    && let Ok(sug) =
                        amuseic_api::extended_endpoints::fetch_suggested_handles(&client, &lang)
                            .await
                    && let Some(alt) = sug
                        .pointer("/results/suggestedHandles/0")
                        .and_then(serde_json::Value::as_str)
                {
                    err_msg = format!("Handle unavailable. Try @{alt}");
                }
                queue_social_error(qt_thread, err_msg);
                return;
            }

            // Apple Music rejects `hideListeningTo` when bundled with other profile attributes (40007).
            if let Err(e) = amuseic_api::extended_endpoints::update_me_social_profile(
                &client,
                &lang,
                serde_json::json!({ "hideListeningTo": hide_listening_to }),
                false,
            )
            .await
            {
                queue_social_error(
                    qt_thread,
                    format!("Updated profile, but Listening To setting failed: {e}"),
                );
                return;
            }

            let id_refs: Vec<&str> = shared_ids.iter().map(String::as_str).collect();
            if let Err(e) =
                amuseic_api::extended_endpoints::update_shared_playlists(&client, &lang, &id_refs)
                    .await
            {
                queue_social_error(
                    qt_thread,
                    format!("Updated profile, but shared playlists failed: {e}"),
                );
                return;
            }

            client.invalidate_cache_containing("/social").await;
            let updated_avatar = if mode == "remove" {
                Some(String::new())
            } else if mode == "upload" {
                endpoints::fetch_social_profile_editor_data(&client, &lang)
                    .await
                    .ok()
                    .and_then(|v| {
                        v.get("artwork_url")
                            .and_then(serde_json::Value::as_str)
                            .map(str::to_owned)
                    })
            } else {
                None
            };

            let _ = qt_thread.queue(move |mut qobj| {
                if !clean_name.is_empty() {
                    qobj.as_mut()
                        .set_user_display_name(QString::from(&clean_name));
                }
                if !clean_handle.is_empty() {
                    qobj.as_mut().set_user_handle(QString::from(&clean_handle));
                }
                if let Some(avatar_url) = updated_avatar {
                    qobj.as_mut()
                        .set_user_avatar_url(QString::from(&avatar_url));
                }
                qobj.as_mut().set_social_busy(false);
                qobj.as_mut()
                    .set_social_status_message(QString::from("Profile updated"));
                let next = qobj.as_ref().social_revision.wrapping_add(1);
                qobj.as_mut().set_social_revision(next);
            });
            log_info("social", "Updated social profile");
        });
    }

    pub fn clear_max_pins_warning(mut self: Pin<&mut Self>) {
        self.as_mut().set_max_pins_reached(false);
    }

    pub fn sync_library_now(self: Pin<&mut Self>) {
        super::state::register_auth_bridge_thread(self.qt_thread());
        super::library_sync::spawn_library_sync(true);
    }
}

async fn hydrate_after_auth(
    client: Arc<AmpClient>,
    sk: Arc<StoreKit>,
    qt_thread: cxx_qt::CxxQtThread<qobject::AuthBridge>,
) {
    super::state::register_auth_bridge_thread(qt_thread.clone());
    if let Some(tok) = sk.user_token().await {
        client.set_user_token(Some(tok)).await;
    }
    let summary = sk.me().await.ok();
    let sf = sk.storefront_country_code().await;
    set_shared_storefront(&sf);
    // A fresh sign-in may be a different account: drop the cached library and
    // build this account's snapshot from scratch.
    super::library_sync::reset_library_sync();
    super::library_sync::spawn_library_sync(true);
    sync_storefront_supported_languages(&client).await;
    let (sf, lang) = current_locale();
    shared_controller().set_locale(&sf, &lang).await;
    let pins = pins::get_library_pins(&client, &lang)
        .await
        .unwrap_or_default();
    let daap_signed_in = shared_hls_backend().apple_store().is_signed_in();
    let playlists = if daap_signed_in {
        Vec::new()
    } else {
        let list = endpoints::fetch_library_all_playlists(&client, &lang)
            .await
            .ok()
            .and_then(|p| p.shelves.into_iter().next())
            .map(|s| s.items)
            .unwrap_or_default();
        if !list.is_empty() {
            super::state::shared_library_store().save_playlists(list.clone());
        }
        list
    };
    let status = sk.authorization_status().await;

    let social_badging = endpoints::fetch_resolved_social_badging_map(&client, &sf, &lang, false)
        .await
        .unwrap_or_else(|_| serde_json::json!({}));
    let pins_json = serde_json::to_string(&pins).unwrap_or_else(|_| "[]".into());
    let playlists_json = if daap_signed_in {
        None
    } else {
        Some(serde_json::to_string(&playlists).unwrap_or_else(|_| "[]".into()))
    };
    let social_badging_json =
        serde_json::to_string(&social_badging).unwrap_or_else(|_| "{}".into());
    let is_auth = status.is_authorized();

    let _ = qt_thread.queue(move |mut qobj| {
        qobj.as_mut().set_auth_busy(false);
        qobj.as_mut().set_auth_error(QString::default());
        qobj.as_mut().set_is_authenticated(is_auth);
        qobj.as_mut().set_authorization_status(status as i32);
        qobj.as_mut().set_storefront(QString::from(&sf));
        qobj.as_mut().set_language(QString::from(&lang));
        if let Some(s) = summary {
            qobj.as_mut()
                .set_user_display_name(QString::from(&s.display_name));
            qobj.as_mut().set_user_handle(QString::from(&s.handle));
            qobj.as_mut()
                .set_user_avatar_url(QString::from(&s.avatar_url));
            qobj.as_mut().set_has_subscription(s.subscription_active);
        }
        qobj.as_mut().set_pins_json(QString::from(&pins_json));
        if let Some(pl_json) = playlists_json {
            qobj.as_mut().set_playlists_json(QString::from(&pl_json));
        }
        qobj.as_mut()
            .set_social_badging_json(QString::from(&social_badging_json));
        log_info("auth", "Signed in");
    });
}

fn queue_auth_error(qt_thread: cxx_qt::CxxQtThread<qobject::AuthBridge>, msg: String) {
    log_error("auth", &msg);
    let _ = qt_thread.queue(move |mut qobj| {
        qobj.as_mut().set_auth_busy(false);
        qobj.as_mut().set_auth_error(QString::from(&msg));
    });
}

pub(super) fn queue_library_toast(
    qt_thread: &cxx_qt::CxxQtThread<qobject::AuthBridge>,
    key: &'static str,
) {
    let _ = qt_thread.queue(move |mut qobj| {
        qobj.as_mut().library_toast(QString::from(key));
    });
}

/// `liked_state` is the DAAP value: 1 none, 2 favourite, 3 suggest less.
async fn set_daap_liked_state(
    apple_store: &Arc<amuseic_apple_auth::AppleMusicStore>,
    kind: &str,
    id: &str,
    lang: &str,
    liked_state: u8,
) -> Result<
    Result<amuseic_apple_auth::daap::DaapMutationResult, amuseic_apple_auth::AppleStoreError>,
    tokio::task::JoinError,
> {
    let favorited = liked_state == 2;
    let is_playlist = kind.contains("playlist") || id.starts_with("p.") || id.starts_with("pl.");
    let is_artist = kind.contains("artist") || id.starts_with("r.");
    if is_playlist {
        let meta = resolve_playlist_collab_meta(id, lang);
        let store_bg = Arc::clone(apple_store);
        let gid = meta.global_id.clone();
        let name = meta.playlist_name.clone();
        let id_bg = id.to_owned();
        tokio::task::spawn_blocking(move || {
            store_bg
                .daap_set_playlist_liked_state(&gid, &name, liked_state)
                .or_else(|err| {
                    if favorited {
                        store_bg.daap_add_favorite(&id_bg)
                    } else {
                        Err(err)
                    }
                })
        })
        .await
    } else if is_artist {
        let daap_hint = super::state::shared_library_store()
            .find_daap_ids_for_ref(id)
            .into_iter()
            .next();
        let store_bg = Arc::clone(apple_store);
        let id_bg = id.to_owned();
        tokio::task::spawn_blocking(move || {
            if let Some(artist_cloud_id) = daap_hint {
                store_bg
                    .daap_set_artist_liked_state(artist_cloud_id, liked_state)
                    .or_else(|err| {
                        if favorited {
                            store_bg.daap_add_favorite(&id_bg)
                        } else {
                            Err(err)
                        }
                    })
            } else if favorited {
                store_bg.daap_add_favorite(&id_bg)
            } else {
                Err(amuseic_apple_auth::AppleStoreError::Store(format!(
                    "DAAP artist cloud id not found for {id_bg}"
                )))
            }
        })
        .await
    } else {
        let daap_hint = super::state::shared_library_store()
            .find_daap_ids_for_ref(id)
            .into_iter()
            .next();
        let store_bg = Arc::clone(apple_store);
        let id_bg = id.to_owned();
        tokio::task::spawn_blocking(move || {
            if favorited && daap_hint.is_none() && id_bg.bytes().all(|b| b.is_ascii_digit()) {
                store_bg.daap_add_favorite(&id_bg)
            } else {
                store_bg
                    .daap_set_item_liked_state(&id_bg, daap_hint, liked_state)
                    .or_else(|err| {
                        if favorited {
                            store_bg.daap_add_favorite(&id_bg)
                        } else {
                            Err(err)
                        }
                    })
            }
        })
        .await
    }
}

fn queue_library_mutated(qt_thread: cxx_qt::CxxQtThread<qobject::AuthBridge>, msg: String) {
    log_info("library", &msg);
    let _ = qt_thread.queue(move |mut qobj| {
        let next = qobj.as_ref().library_revision.wrapping_add(1);
        qobj.as_mut().set_library_revision(next);
    });
}

fn queue_social_mutated(qt_thread: cxx_qt::CxxQtThread<qobject::AuthBridge>, msg: String) {
    log_info("social", &msg);
    let _ = qt_thread.queue(move |mut qobj| {
        qobj.as_mut().set_social_busy(false);
        qobj.as_mut().set_social_status_message(QString::default());
        let next = qobj.as_ref().social_revision.wrapping_add(1);
        qobj.as_mut().set_social_revision(next);
    });
}

fn queue_social_error(qt_thread: cxx_qt::CxxQtThread<qobject::AuthBridge>, msg: String) {
    log_error("social", &msg);
    let _ = qt_thread.queue(move |mut qobj| {
        qobj.as_mut().set_social_busy(false);
        qobj.as_mut().set_social_status_message(QString::from(&msg));
    });
}

fn daap_add_target(kind: &str, id: &str) -> Option<amuseic_apple_auth::DaapAddTarget> {
    let is_container = kind.contains("playlist") || id.starts_with("pl.");
    match id.parse::<u64>() {
        Ok(adam_id) if adam_id > 0 => Some(amuseic_apple_auth::DaapAddTarget::AdamId {
            adam_id,
            is_container,
        }),
        _ if is_container => Some(amuseic_apple_auth::DaapAddTarget::PlaylistGlobalId(
            id.to_owned(),
        )),
        _ => None,
    }
}

fn normalize_catalog_type(kind: &str) -> String {
    match kind {
        "library-albums" => "albums".into(),
        "library-songs" => "songs".into(),
        "library-playlists" => "playlists".into(),
        "library-music-videos" => "music-videos".into(),
        other => other.to_owned(),
    }
}

pub(super) fn resolve_local_file_path(raw: &str) -> PathBuf {
    let trimmed = raw.trim();
    if let Some(rest) = trimmed.strip_prefix("file://") {
        let stripped =
            if cfg!(windows) && rest.starts_with('/') && rest.as_bytes().get(2) == Some(&b':') {
                &rest[1..]
            } else {
                rest
            };
        let mut out = Vec::with_capacity(stripped.len());
        let bytes = stripped.as_bytes();
        let mut i = 0;
        while i < bytes.len() {
            if bytes[i] == b'%'
                && i + 2 < bytes.len()
                && let (Some(hi), Some(lo)) = (
                    (bytes[i + 1] as char).to_digit(16),
                    (bytes[i + 2] as char).to_digit(16),
                )
            {
                out.push(((hi << 4) | lo) as u8);
                i += 3;
                continue;
            }
            out.push(bytes[i]);
            i += 1;
        }
        return PathBuf::from(String::from_utf8_lossy(&out).into_owned());
    }
    PathBuf::from(trimmed)
}

fn locate_auth_helper_bin() -> Option<PathBuf> {
    let bin_name = format!("amuseic-auth-helper{}", std::env::consts::EXE_SUFFIX);
    if let Ok(exe) = std::env::current_exe()
        && let Some(dir) = exe.parent()
    {
        let candidate = dir.join(&bin_name);
        if candidate.exists() {
            return Some(candidate);
        }
    }
    None
}

fn run_auth_helper(auth_url: &str, dev_token: &str) -> Result<AuthHelperOutput, String> {
    let output = if let Some(bin) = locate_auth_helper_bin() {
        let mut cmd = Command::new(bin);
        cmd.args(["--url", auth_url, "--dev-token", dev_token]);
        #[cfg(target_os = "windows")]
        {
            use std::os::windows::process::CommandExt;
            const CREATE_NO_WINDOW: u32 = 0x0800_0000;
            cmd.creation_flags(CREATE_NO_WINDOW);
        }
        cmd.output()
            .map_err(|e| format!("Failed to spawn amuseic-auth-helper: {e}"))?
    } else {
        let mut cmd = Command::new("cargo");
        cmd.args([
            "run",
            "-q",
            "-p",
            "amuseic-auth-helper",
            "--",
            "--url",
            auth_url,
            "--dev-token",
            dev_token,
        ]);
        #[cfg(target_os = "windows")]
        {
            use std::os::windows::process::CommandExt;
            const CREATE_NO_WINDOW: u32 = 0x0800_0000;
            cmd.creation_flags(CREATE_NO_WINDOW);
        }
        cmd.output()
            .map_err(|e| format!("Failed to run amuseic-auth-helper: {e}"))?
    };

    let stdout = String::from_utf8_lossy(&output.stdout);
    let last_line = stdout
        .lines()
        .rev()
        .find(|l| l.trim().starts_with('{'))
        .ok_or_else(|| {
            let stderr = String::from_utf8_lossy(&output.stderr);
            format!("Auth helper exited without JSON payload: {stderr}")
        })?;
    serde_json::from_str::<AuthHelperOutput>(last_line.trim())
        .map_err(|e| format!("Invalid auth helper JSON: {e}"))
}

fn queue_playlist_edit_error(qt_thread: cxx_qt::CxxQtThread<qobject::AuthBridge>, msg: String) {
    log_error("library", &msg);
    let _ = qt_thread.queue(move |mut qobj| {
        qobj.as_mut().set_playlist_edit_busy(false);
        qobj.as_mut().set_playlist_edit_error(QString::from(&msg));
    });
}

fn cleanup_temp_cropped_artwork(path: &std::path::Path) {
    let temp_dir = std::env::temp_dir();
    let is_temp_crop = path.parent() == Some(temp_dir.as_path())
        && path
            .file_name()
            .and_then(|n| n.to_str())
            .is_some_and(|n| n.starts_with("amuseic-playlist-crop-"));
    if is_temp_crop {
        let _ = std::fs::remove_file(path);
    }
}

fn playlist_has_artwork(items: &[amuseic_core::models::LockupItem], playlist_id: &str) -> bool {
    for item in items {
        if item.id == playlist_id {
            return !item.artwork_url.trim().is_empty();
        }
        if !item.children.is_empty() && playlist_has_artwork(&item.children, playlist_id) {
            return true;
        }
    }
    false
}

struct PlaylistCollabMeta {
    is_collaborative: bool,
    is_collaborative_host: bool,
    can_edit: bool,
    playlist_name: String,
    global_id: String,
    cached_tracks: Vec<amuseic_core::models::TrackItem>,
}

fn find_lockup_item<'a>(
    items: &'a [amuseic_core::models::LockupItem],
    id: &str,
) -> Option<&'a amuseic_core::models::LockupItem> {
    for item in items {
        if item.id == id {
            return Some(item);
        }
        if !item.children.is_empty()
            && let Some(found) = find_lockup_item(&item.children, id)
        {
            return Some(found);
        }
    }
    None
}

fn resolve_playlist_collab_meta(playlist_id: &str, lang: &str) -> PlaylistCollabMeta {
    let lib = super::state::shared_library_store();
    let detail = lib.get_detail(LibraryDetailKind::Playlist, playlist_id, lang);
    let mut is_collaborative = detail.as_ref().is_some_and(|d| d.has_collaboration);
    let mut is_collaborative_host = detail.as_ref().is_some_and(|d| d.is_collaborative_host);
    let mut can_edit = detail.as_ref().is_some_and(|d| d.can_edit);
    let mut playlist_name = detail.as_ref().map(|d| d.title.clone()).unwrap_or_default();
    let mut global_id = detail
        .as_ref()
        .map(|d| d.catalog_id.clone())
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| playlist_id.to_owned());
    let cached_tracks = detail.map(|d| d.tracks).unwrap_or_default();

    if let Some(items) = lib.playlists_items()
        && let Some(item) = find_lockup_item(&items, playlist_id)
    {
        if item.has_collaboration {
            is_collaborative = true;
        }
        if item.is_collaborative_host {
            is_collaborative_host = true;
        }
        if item.can_edit {
            can_edit = true;
        }
        if !global_id.starts_with("pl.") && item.catalog_id.starts_with("pl.") {
            global_id = item.catalog_id.clone();
        }
        if playlist_name.is_empty() {
            playlist_name = item.title.clone();
        }
    }
    if global_id.is_empty() {
        global_id = playlist_id.to_owned();
    }
    PlaylistCollabMeta {
        is_collaborative,
        is_collaborative_host,
        can_edit,
        playlist_name,
        global_id,
        cached_tracks,
    }
}

async fn resolve_playlist_global_id_async(
    client: &AmpClient,
    lang: &str,
    playlist_id: &str,
    name_hint: &str,
) -> (String, String) {
    let meta = resolve_playlist_collab_meta(playlist_id, lang);
    let mut global_id = meta.global_id;
    let mut name = if !name_hint.trim().is_empty() {
        name_hint.trim().to_owned()
    } else {
        meta.playlist_name
    };
    if global_id.starts_with("pl.") || shared_hls_backend().apple_store().is_signed_in() {
        return (global_id, name);
    }
    let (sf, _) = current_locale();
    if let Ok(page) =
        endpoints::fetch_library_playlist_detail_for_storefront(client, &sf, lang, playlist_id)
            .await
    {
        if !page.catalog_id.is_empty() {
            global_id = page.catalog_id;
        }
        if name.is_empty() {
            name = page.title;
        }
    }
    (global_id, name)
}

fn resolve_collab_remove_targets(
    track_ids: &[String],
    cached_tracks: &[amuseic_core::models::TrackItem],
) -> Vec<(Option<usize>, Option<i64>)> {
    let mut out = Vec::with_capacity(track_ids.len());
    for raw in track_ids {
        let trimmed = raw.trim();
        let idx = cached_tracks
            .iter()
            .position(|t| t.id == trimmed || (!t.catalog_id.is_empty() && t.catalog_id == trimmed));
        let adam_hint = idx
            .and_then(|i| cached_tracks.get(i))
            .and_then(|t| {
                t.catalog_id
                    .trim()
                    .parse::<i64>()
                    .ok()
                    .or_else(|| t.id.trim().parse::<i64>().ok())
            })
            .or_else(|| trimmed.parse::<i64>().ok())
            .filter(|&id| id > 0);
        out.push((idx, adam_hint));
    }
    out
}

fn resolve_daap_playlist_track_refs_from_tracks(
    tracks: &[amuseic_core::models::TrackItem],
) -> Vec<amuseic_apple_auth::DaapPlaylistTrackRef> {
    let lib_store = super::state::shared_library_store();
    let mut out = Vec::with_capacity(tracks.len());
    for t in tracks {
        if let Some(daap_id) = lib_store.find_daap_ids_for_ref(&t.id).into_iter().next() {
            out.push(amuseic_apple_auth::DaapPlaylistTrackRef::DaapId(daap_id));
        } else if let Ok(n) = t.catalog_id.trim().parse::<u64>()
            && n > 0
        {
            out.push(amuseic_apple_auth::DaapPlaylistTrackRef::AdamId(n));
        } else if let Ok(n) = t.id.trim().parse::<u64>()
            && n > 0
        {
            out.push(amuseic_apple_auth::DaapPlaylistTrackRef::AdamId(n));
        }
    }
    out
}

async fn resolve_numeric_adam_ids(
    client: &AmpClient,
    lang: &str,
    raw_ids: &[String],
    cached_tracks: &[amuseic_core::models::TrackItem],
) -> Vec<i64> {
    let mut out = Vec::with_capacity(raw_ids.len());
    for raw in raw_ids {
        let trimmed = raw.trim();
        if let Ok(n) = trimmed.parse::<i64>()
            && n > 0
        {
            out.push(n);
            continue;
        }
        if let Some(found) = cached_tracks.iter().find(|t| t.id == trimmed)
            && let Ok(n) = found.catalog_id.trim().parse::<i64>()
            && n > 0
        {
            out.push(n);
            continue;
        }
        let lib_store = super::state::shared_library_store();
        if let Some(songs) = lib_store.songs_all()
            && let Some(found) = songs.iter().find(|song| song.id() == trimmed)
            && let Ok(n) = found.catalog_id().trim().parse::<i64>()
            && n > 0
        {
            out.push(n);
            continue;
        }
        if let Some(mv_page) = lib_store.music_videos_page()
            && let Some(found) = mv_page.tracks.iter().find(|t| t.id == trimmed)
            && let Ok(n) = found.catalog_id.trim().parse::<i64>()
            && n > 0
        {
            out.push(n);
            continue;
        }
        if trimmed.starts_with("i.") && !shared_hls_backend().apple_store().is_signed_in() {
            let query = amuseic_api::query::AmpQuery::new(lang).param("include", "catalog");
            if let Ok(val) = client
                .get_json(&format!("/v1/me/library/songs/{trimmed}"), &query)
                .await
                && let Some(cat_id) = val
                    .pointer("/data/0/relationships/catalog/data/0/id")
                    .or_else(|| val.pointer("/data/0/attributes/playParams/catalogId"))
                    .and_then(serde_json::Value::as_str)
                && let Ok(n) = cat_id.trim().parse::<i64>()
                && n > 0
            {
                out.push(n);
            }
        }
    }
    out
}

async fn invalidate_playlist_caches(client: &AmpClient, pid: &str) {
    super::state::shared_library_store().invalidate_detail(LibraryDetailKind::Playlist, pid);
    client
        .invalidate_cache_containing("/me/library/playlist-folders")
        .await;
    client
        .invalidate_cache_containing("/me/library/playlists")
        .await;
    client.invalidate_cache_containing(pid).await;
}

async fn refresh_playlists_after_mutation(
    client: &AmpClient,
    lang: &str,
    pid: &str,
    expected_collab: Option<bool>,
    trigger_full_sync: bool,
    qt_thread: &cxx_qt::CxxQtThread<qobject::AuthBridge>,
) {
    let (sf, _) = current_locale();
    let lib = super::state::shared_library_store();
    invalidate_playlist_caches(client, pid).await;

    if shared_hls_backend().apple_store().is_signed_in() {
        super::library_sync::spawn_library_sync(trigger_full_sync);
        return;
    }

    // Poll until AMP reflects the updated playlist detail (especially after start/stop collaboration)
    // so reloading the route never lands on an empty transitional response.
    let max_attempts = if expected_collab.is_some() { 6 } else { 2 };
    let mut latest_detail: Option<amuseic_core::models::PageData> = None;
    for attempt in 0..max_attempts {
        if attempt > 0 {
            tokio::time::sleep(std::time::Duration::from_millis(500)).await;
            invalidate_playlist_caches(client, pid).await;
        }
        let fetched = if pid.starts_with("p.") {
            endpoints::fetch_library_playlist_detail_for_storefront(client, &sf, lang, pid).await
        } else {
            endpoints::fetch_playlist(client, &sf, lang, pid).await
        };
        if let Ok(page) = fetched
            && !page.title.trim().is_empty()
        {
            let settled = expected_collab.is_none_or(|exp| page.has_collaboration == exp);
            latest_detail = Some(page);
            if settled {
                break;
            }
        }
    }
    if let Some(detail) = latest_detail
        && pid.starts_with("p.")
    {
        lib.save_detail(LibraryDetailKind::Playlist, pid, lang, detail);
    }

    if let Ok(pl_page) = endpoints::fetch_library_all_playlists(client, lang).await {
        let items: Vec<amuseic_core::models::LockupItem> =
            pl_page.shelves.into_iter().flat_map(|s| s.items).collect();
        if !items.is_empty() {
            lib.save_playlists(items.clone());
            let pl_json = serde_json::to_string(&items).unwrap_or_else(|_| "[]".into());
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut().set_playlists_json(QString::from(&pl_json));
            });
        }
    }

    if trigger_full_sync {
        super::library_sync::spawn_library_sync(true);
    }
}

fn queue_collab_success(
    qt_thread: cxx_qt::CxxQtThread<qobject::AuthBridge>,
    invite_link: Option<String>,
    invite_type: Option<i32>,
    msg: String,
) {
    log_info("library", &msg);
    let _ = qt_thread.queue(move |mut qobj| {
        qobj.as_mut().set_collab_busy(false);
        qobj.as_mut().set_collab_error(QString::default());
        if let Some(link) = invite_link {
            qobj.as_mut().set_collab_invite_link(QString::from(&link));
        }
        if let Some(itype) = invite_type {
            qobj.as_mut().set_collab_invite_type(itype);
        }
        let next_collab = qobj.as_ref().collab_revision.wrapping_add(1);
        qobj.as_mut().set_collab_revision(next_collab);
        let next_lib = qobj.as_ref().library_revision.wrapping_add(1);
        qobj.as_mut().set_library_revision(next_lib);
    });
}

fn queue_collab_error(qt_thread: cxx_qt::CxxQtThread<qobject::AuthBridge>, msg: String) {
    log_error("library", &msg);
    let _ = qt_thread.queue(move |mut qobj| {
        qobj.as_mut().set_collab_busy(false);
        qobj.as_mut().set_collab_error(QString::from(&msg));
    });
}
