use super::qobject;
use super::state::{
    current_locale, is_mock_auth_enabled, log_error, mock_auth_state, shared_client,
    shared_hls_backend, shared_library_store, shared_runtime, shared_storekit,
    wait_for_session_boot,
};
use amuseic_api::endpoints;
use amuseic_core::models::{LockupItem, PageData, ShelfSection, TrackItem};
use amuseic_core::pool::PagedText;
use amuseic_core::router::Route;
pub(super) use amuseic_engine::page::mock_playlists_list;
use amuseic_engine::page::{
    FOUND_SONGS_LIMIT, LIBRARY_SONGS_WINDOW, RouteLoadOutcome, catalog_path,
    enrich_library_album_with_catalog, load_route_page, merge_catalog_album_metadata,
    missing_from_library, new_songs_json, page_route, route_kind_name, search_path, track_ids,
};
use amuseic_musickit::library_store::{LibraryDetailKind, SongSort};
use cxx_qt::{CxxQtType, Threading};
use cxx_qt_lib::QString;
use serde::{Deserialize, Serialize};
use std::path::{Path, PathBuf};
use std::pin::Pin;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::{Duration, Instant};

const HOME_CACHE_VERSION: u32 = 2;
const HOME_SIGNED_OUT_KEY: &str = "signed-out";
const HOME_PREFETCH_TTL: Duration = Duration::from_secs(30);
const HOME_PREFETCH_WAIT: Duration = Duration::from_secs(8);

/// Held across the account check and the write, so a save cannot land after sign-out clears the file.
static HOME_CACHE_LOCK: Mutex<()> = Mutex::new(());

#[derive(Serialize, Deserialize)]
struct HomePageCache {
    version: u32,
    account: String,
    storefront: String,
    language: String,
    data: PageData,
}

fn home_cache_path() -> Option<PathBuf> {
    super::state::app_support_dir().map(|dir| dir.join("cache").join("home-page.json"))
}

fn current_home_cache_key() -> (String, String, String) {
    let account = shared_storekit().cached_account_key();
    let (storefront, language) = current_locale();
    (account, storefront, language)
}

fn load_home_cache_from(
    path: &Path,
    account: &str,
    storefront: &str,
    language: &str,
) -> Option<PageData> {
    let raw = std::fs::read(path).ok()?;
    let cache: HomePageCache = serde_json::from_slice(&raw).ok()?;
    if cache.version != HOME_CACHE_VERSION
        || cache.account != account
        || cache.storefront != storefront
        || cache.language != language
    {
        return None;
    }
    Some(cache.data)
}

fn load_home_cache(account: &str, storefront: &str, language: &str) -> Option<PageData> {
    load_home_cache_from(&home_cache_path()?, account, storefront, language)
}

fn save_home_cache_to(
    path: &Path,
    data: &PageData,
    account: &str,
    storefront: &str,
    language: &str,
) -> Result<(), String> {
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)
            .map_err(|e| format!("create cache dir {}: {e}", parent.display()))?;
    }
    let cache = HomePageCache {
        version: HOME_CACHE_VERSION,
        account: account.to_owned(),
        storefront: storefront.to_owned(),
        language: language.to_owned(),
        data: data.clone(),
    };
    let bytes = serde_json::to_vec(&cache).map_err(|e| format!("encode home cache: {e}"))?;
    let tmp = path.with_extension(format!("tmp.{}", std::process::id()));
    if let Err(e) = std::fs::write(&tmp, bytes) {
        let _ = std::fs::remove_file(&tmp);
        return Err(format!("write home cache {}: {e}", tmp.display()));
    }
    if let Err(e) = std::fs::rename(&tmp, path) {
        let _ = std::fs::remove_file(&tmp);
        return Err(format!("replace home cache {}: {e}", path.display()));
    }
    Ok(())
}

fn save_home_cache_if_current(
    path: &Path,
    data: &PageData,
    account: &str,
    storefront: &str,
    language: &str,
    current_account: impl FnOnce() -> String,
) -> Result<(), String> {
    let _guard = HOME_CACHE_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    if current_account() != account {
        return Ok(());
    }
    save_home_cache_to(path, data, account, storefront, language)
}

fn save_home_cache(
    data: &PageData,
    account: &str,
    storefront: &str,
    language: &str,
) -> Result<(), String> {
    let path =
        home_cache_path().ok_or_else(|| "no app support directory for home cache".to_owned())?;
    save_home_cache_if_current(&path, data, account, storefront, language, || {
        shared_storekit().cached_account_key()
    })
}

pub(super) fn clear_home_cache() {
    let Some(path) = home_cache_path() else {
        return;
    };
    let _guard = HOME_CACHE_LOCK.lock().unwrap_or_else(|e| e.into_inner());
    match std::fs::remove_file(&path) {
        Ok(()) => {}
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => {}
        Err(e) => log_error(
            "page",
            &format!("delete home cache {}: {e}", path.display()),
        ),
    }
}

#[derive(Clone)]
struct PrefetchedHome {
    fetched_at: Instant,
    result: Arc<Result<PageData, String>>,
}

struct HomePrefetch {
    key: (String, String, String),
    tx: tokio::sync::watch::Sender<Option<PrefetchedHome>>,
    consumed: AtomicBool,
}

static HOME_PREFETCH: OnceLock<HomePrefetch> = OnceLock::new();

fn prefetched_home_is_fresh(fetched_at: Instant, now: Instant) -> bool {
    now.saturating_duration_since(fetched_at) <= HOME_PREFETCH_TTL
}

fn home_prefetch_eligible(startup_route: &str, signed_in: bool, has_cache: bool) -> bool {
    signed_in && startup_route.trim() == "/home" && !has_cache
}

async fn fetch_home_data(
    client: &amuseic_api::client::AmpClient,
    language: &str,
) -> Result<PageData, String> {
    endpoints::fetch_home_recommendations(client, language)
        .await
        .map_err(|e| e.to_string())
}

/// Starts the first Home fetch while the QML engine is still loading so the network request
/// overlaps QML initialization, and the first `load_route("/home")` can reuse it.
pub(super) fn prefetch_home_cache() {
    if is_mock_auth_enabled() || HOME_PREFETCH.get().is_some() {
        return;
    }
    let startup_route = super::state::settings_file_path()
        .filter(|path| path.exists())
        .map(|path| {
            crate::settings::AppSettings::load_from_path(&path)
                .startup_route
                .clone()
        })
        .unwrap_or_else(|| "/home".to_owned());
    let client = Arc::clone(shared_client());
    let has_user = shared_runtime().block_on(client.has_user_token());
    let (account, sf, lang) = current_home_cache_key();
    let signed_in = has_user && account != HOME_SIGNED_OUT_KEY;
    let has_cache = signed_in && load_home_cache(&account, &sf, &lang).is_some();
    if !home_prefetch_eligible(&startup_route, signed_in, has_cache) {
        return;
    }
    let (tx, _) = tokio::sync::watch::channel(None);
    let key = (account.clone(), sf.clone(), lang.clone());
    if HOME_PREFETCH
        .set(HomePrefetch {
            key,
            tx: tx.clone(),
            consumed: AtomicBool::new(false),
        })
        .is_err()
    {
        return;
    }
    shared_runtime().spawn(async move {
        let data = fetch_home_data(&client, &lang).await;
        if let Ok(ref page) = data
            && let Err(err) = save_home_cache(page, &account, &sf, &lang)
        {
            log_error("page", &err);
        }
        let _ = tx.send(Some(PrefetchedHome {
            fetched_at: Instant::now(),
            result: Arc::new(data),
        }));
    });
}

async fn prefetched_home_result(
    account: &str,
    storefront: &str,
    language: &str,
) -> Option<Result<PageData, String>> {
    let prefetch = HOME_PREFETCH.get()?;
    if prefetch.key.0 != account || prefetch.key.1 != storefront || prefetch.key.2 != language {
        return None;
    }
    if prefetch.consumed.swap(true, Ordering::AcqRel) {
        return None;
    }
    let mut rx = prefetch.tx.subscribe();
    loop {
        if let Some(prefetched) = rx.borrow_and_update().clone() {
            if !prefetched_home_is_fresh(prefetched.fetched_at, Instant::now()) {
                return None;
            }
            return Some((*prefetched.result).clone());
        }
        match tokio::time::timeout(HOME_PREFETCH_WAIT, rx.changed()).await {
            Ok(Ok(())) => continue,
            _ => return None,
        }
    }
}

pub struct PageModelRust {
    pub(super) loading: bool,
    pub(super) error_message: QString,
    pub(super) refresh_error: QString,
    pub(super) route_kind: QString,
    pub(super) title: QString,
    pub(super) subtitle: QString,
    pub(super) artist_id: QString,
    pub(super) artists_json: QString,
    pub(super) artwork_url: QString,
    pub(super) hero_artwork_url: QString,
    pub(super) logo_artwork_url: QString,
    pub(super) video_url: QString,
    pub(super) video_url_mobile: QString,
    pub(super) bg_color: QString,
    pub(super) key_color: QString,
    pub(super) is_dark_ambient: bool,
    pub(super) editorial_notes: QString,
    pub(super) genre: QString,
    pub(super) release_date: QString,
    pub(super) audio_traits_json: QString,
    pub(super) copyright: QString,
    pub(super) resource_id: QString,
    pub(super) resource_kind: QString,
    pub(super) catalog_id: QString,
    pub(super) share_url: QString,
    pub(super) classical_url: QString,
    pub(super) replay_summary_json: QString,
    pub(super) in_library: bool,
    pub(super) is_favorited: bool,
    pub(super) can_edit: bool,
    pub(super) is_public: bool,
    pub(super) has_collaboration: bool,
    pub(super) is_collaborative_host: bool,
    pub(super) collaboration_invite_url: QString,
    pub(super) collaboration_invite_type: i32,
    pub(super) collaborators_json: QString,
    pub(super) follow_state: QString,
    pub(super) is_own_profile: bool,
    pub(super) is_private_profile: bool,
    pub(super) is_verified_profile: bool,
    pub(super) hide_listening_to: bool,
    pub(super) pending_followers_count: i32,
    pub(super) concert_start_iso: QString,
    pub(super) concert_timezone: QString,
    pub(super) concert_venue_name: QString,
    pub(super) concert_venue_address: QString,
    pub(super) concert_ticket_url: QString,
    pub(super) concert_ticket_provider: QString,
    pub(super) concert_tickets_json: QString,
    pub(super) concert_geo_hash: QString,
    pub(super) concert_location_name: QString,
    pub(super) concert_date_preset: QString,
    pub(super) concert_genres_json: QString,
    pub(super) shelves_json: QString,
    pub(super) tracks_json: QString,
    pub(super) suggestions_json: QString,
    pub(super) selected_artist_json: QString,
    pub(super) selected_artist_loading: bool,
    pub(super) library_more_available: bool,
    pub(super) loading_more: bool,
    pub(super) songs_sort: SongSort,
    /// Path of the last `load_route`.
    pub(super) requested_path: String,
    parked: Option<ParkedLists>,
    pub(super) active_request_id: u64,
    pub(super) active_suggestion_id: u64,
    pub(super) active_artist_detail_req_id: u64,
    pub(super) active_find_id: u64,
}

impl Default for PageModelRust {
    fn default() -> Self {
        Self {
            loading: false,
            error_message: QString::default(),
            refresh_error: QString::default(),
            route_kind: QString::from("new"),
            title: QString::default(),
            subtitle: QString::default(),
            artist_id: QString::default(),
            artists_json: QString::from("[]"),
            artwork_url: QString::default(),
            hero_artwork_url: QString::default(),
            logo_artwork_url: QString::default(),
            video_url: QString::default(),
            video_url_mobile: QString::default(),
            bg_color: QString::default(),
            key_color: QString::default(),
            is_dark_ambient: false,
            editorial_notes: QString::default(),
            genre: QString::default(),
            release_date: QString::default(),
            audio_traits_json: QString::from("[]"),
            copyright: QString::default(),
            resource_id: QString::default(),
            resource_kind: QString::default(),
            catalog_id: QString::default(),
            share_url: QString::default(),
            classical_url: QString::default(),
            replay_summary_json: QString::default(),
            in_library: false,
            is_favorited: false,
            can_edit: false,
            is_public: false,
            has_collaboration: false,
            is_collaborative_host: false,
            collaboration_invite_url: QString::default(),
            collaboration_invite_type: 0,
            collaborators_json: QString::from("[]"),
            follow_state: QString::default(),
            is_own_profile: false,
            is_private_profile: false,
            is_verified_profile: false,
            hide_listening_to: false,
            pending_followers_count: 0,
            concert_start_iso: QString::default(),
            concert_timezone: QString::default(),
            concert_venue_name: QString::default(),
            concert_venue_address: QString::default(),
            concert_ticket_url: QString::default(),
            concert_ticket_provider: QString::default(),
            concert_tickets_json: QString::from("[]"),
            concert_geo_hash: QString::default(),
            concert_location_name: QString::default(),
            concert_date_preset: QString::from("all"),
            concert_genres_json: QString::from("[]"),
            shelves_json: QString::from("[]"),
            tracks_json: QString::from("[]"),
            suggestions_json: QString::from("[]"),
            selected_artist_json: QString::default(),
            selected_artist_loading: false,
            library_more_available: false,
            loading_more: false,
            songs_sort: SongSort::default(),
            requested_path: String::new(),
            parked: None,
            active_request_id: 0,
            active_suggestion_id: 0,
            active_artist_detail_req_id: 0,
            active_find_id: 0,
        }
    }
}

/// The lists of a page that is off screen.
struct ParkedLists {
    shelves: PagedText,
    tracks: PagedText,
}

/// Cards without the fields that equal those of `blank`.
struct SlimItems<'a> {
    items: Vec<LockupItem>,
    blank: &'a serde_json::Value,
}

impl serde::Serialize for SlimItems<'_> {
    fn serialize<S: serde::Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        use serde::ser::{Error, SerializeSeq};
        let mut seq = serializer.serialize_seq(Some(self.items.len()))?;
        for item in &self.items {
            let mut item = serde_json::to_value(item).map_err(S::Error::custom)?;
            if let Some(fields) = item.as_object_mut() {
                fields.retain(|key, value| self.blank.get(key) != Some(value));
            }
            seq.serialize_element(&item)?;
        }
        seq.end()
    }
}

#[derive(serde::Serialize)]
struct SlimShelf<'a> {
    #[serde(flatten)]
    shelf: serde_json::Value,
    blank_item: &'a serde_json::Value,
    items: SlimItems<'a>,
}

/// Library lists run to thousands of cards, so their blank fields are written once as `blank_item`.
/// `LibraryPage.qml` fills them back in for the cards it shows.
fn library_shelves_json(shelves: Vec<ShelfSection>) -> serde_json::Result<String> {
    let blank = serde_json::to_value(LockupItem::default())?;
    let slim = shelves
        .into_iter()
        .map(|mut shelf| {
            let items = std::mem::take(&mut shelf.items);
            let mut shelf = serde_json::to_value(shelf)?;
            if let Some(fields) = shelf.as_object_mut() {
                fields.remove("items");
            }
            Ok(SlimShelf {
                shelf,
                blank_item: &blank,
                items: SlimItems {
                    items,
                    blank: &blank,
                },
            })
        })
        .collect::<serde_json::Result<Vec<_>>>()?;
    serde_json::to_string(&slim)
}

fn shelves_to_json(shelves: Vec<ShelfSection>, route_kind: &str) -> String {
    let encoded = if route_kind == "library" {
        library_shelves_json(shelves)
    } else {
        serde_json::to_string(&shelves)
    };
    encoded.unwrap_or_else(|e| {
        log_error("page", &format!("encoding shelves failed: {e}"));
        "[]".into()
    })
}

fn apply_page_data_to_qt(
    mut qobj: Pin<&mut qobject::PageModel>,
    data: &PageData,
    shelves: &str,
    tracks: &str,
) {
    qobj.as_mut().set_title(QString::from(&data.title));
    qobj.as_mut().set_subtitle(QString::from(&data.subtitle));
    qobj.as_mut().set_artist_id(QString::from(&data.artist_id));
    let artists_json = serde_json::to_string(&data.artists).unwrap_or_else(|_| "[]".into());
    qobj.as_mut().set_artists_json(QString::from(&artists_json));
    qobj.as_mut()
        .set_artwork_url(QString::from(&data.artwork_url));
    qobj.as_mut()
        .set_hero_artwork_url(QString::from(&data.hero_artwork_url));
    qobj.as_mut()
        .set_logo_artwork_url(QString::from(&data.logo_artwork_url));
    qobj.as_mut().set_video_url(QString::from(&data.video_url));
    qobj.as_mut()
        .set_video_url_mobile(QString::from(&data.video_url_mobile));
    qobj.as_mut().set_bg_color(QString::from(&data.bg_color));
    qobj.as_mut().set_key_color(QString::from(&data.key_color));
    qobj.as_mut().set_is_dark_ambient(data.is_dark_ambient);
    qobj.as_mut()
        .set_editorial_notes(QString::from(&data.editorial_notes));
    qobj.as_mut().set_genre(QString::from(&data.genre));
    qobj.as_mut()
        .set_release_date(QString::from(&data.release_date));
    let audio_traits_json =
        serde_json::to_string(&data.audio_traits).unwrap_or_else(|_| "[]".into());
    qobj.as_mut()
        .set_audio_traits_json(QString::from(&audio_traits_json));
    qobj.as_mut().set_copyright(QString::from(&data.copyright));
    qobj.as_mut()
        .set_resource_id(QString::from(&data.resource_id));
    qobj.as_mut()
        .set_resource_kind(QString::from(&data.resource_kind));
    qobj.as_mut()
        .set_catalog_id(QString::from(&data.catalog_id));
    qobj.as_mut().set_share_url(QString::from(&data.share_url));
    qobj.as_mut()
        .set_classical_url(QString::from(&data.classical_url));
    qobj.as_mut()
        .set_replay_summary_json(QString::from(&data.replay_summary_json));
    qobj.as_mut().set_in_library(data.in_library);
    qobj.as_mut().set_is_favorited(data.is_favorited);
    qobj.as_mut().set_can_edit(data.can_edit);
    qobj.as_mut().set_is_public(data.is_public);
    qobj.as_mut().set_has_collaboration(data.has_collaboration);
    qobj.as_mut()
        .set_is_collaborative_host(data.is_collaborative_host);
    qobj.as_mut()
        .set_collaboration_invite_url(QString::from(&data.collaboration_invite_url));
    qobj.as_mut()
        .set_collaboration_invite_type(data.collaboration_invite_type as i32);
    let collaborators_json =
        serde_json::to_string(&data.collaborators).unwrap_or_else(|_| "[]".into());
    qobj.as_mut()
        .set_collaborators_json(QString::from(&collaborators_json));
    qobj.as_mut()
        .set_follow_state(QString::from(&data.follow_state));
    qobj.as_mut().set_is_own_profile(data.is_own_profile);
    qobj.as_mut()
        .set_is_private_profile(data.is_private_profile);
    qobj.as_mut()
        .set_is_verified_profile(data.is_verified_profile);
    qobj.as_mut().set_hide_listening_to(data.hide_listening_to);
    qobj.as_mut()
        .set_pending_followers_count(data.pending_followers_count as i32);
    qobj.as_mut()
        .set_concert_start_iso(QString::from(&data.concert_start_iso));
    qobj.as_mut()
        .set_concert_timezone(QString::from(&data.concert_timezone));
    qobj.as_mut()
        .set_concert_venue_name(QString::from(&data.concert_venue_name));
    qobj.as_mut()
        .set_concert_venue_address(QString::from(&data.concert_venue_address));
    qobj.as_mut()
        .set_concert_ticket_url(QString::from(&data.concert_ticket_url));
    qobj.as_mut()
        .set_concert_ticket_provider(QString::from(&data.concert_ticket_provider));
    qobj.as_mut().set_concert_tickets_json(QString::from(
        if data.concert_tickets_json.is_empty() {
            "[]"
        } else {
            &data.concert_tickets_json
        },
    ));
    qobj.as_mut()
        .set_concert_geo_hash(QString::from(&data.concert_geo_hash));
    qobj.as_mut()
        .set_concert_location_name(QString::from(&data.concert_location_name));
    qobj.as_mut()
        .set_concert_date_preset(QString::from(if data.concert_date_preset.is_empty() {
            "all"
        } else {
            &data.concert_date_preset
        }));
    qobj.as_mut()
        .set_concert_genres_json(QString::from(if data.concert_genres_json.is_empty() {
            "[]"
        } else {
            &data.concert_genres_json
        }));
    qobj.as_mut().rust_mut().parked = None;
    qobj.as_mut().set_shelves_json(QString::from(shelves));
    qobj.as_mut().set_tracks_json(QString::from(tracks));
    mirror_page(qobj.as_ref());
}

fn append_json_array(target: &mut QString, more: &QString) {
    if target.len() <= 2 {
        *target = more.clone();
        return;
    }
    let more = more.to_string();
    let body = QString::from(&format!(",{}", &more[1..more.len() - 1]));
    let end = target.len() - 1;
    target.insert(end, &body);
}

/// Mirrors the page for the debug channel.
fn mirror_page(qobj: Pin<&qobject::PageModel>) {
    if !super::debug_server::is_enabled() {
        return;
    }
    super::debug_server::update_page(|page| {
        page.route_kind = qobj.route_kind().to_string();
        page.title = qobj.title().to_string();
        page.subtitle = qobj.subtitle().to_string();
        page.loading = *qobj.loading();
        page.error_message = qobj.error_message().to_string();
        page.shelves_json = qobj.shelves_json().clone();
        page.tracks_json = qobj.tracks_json().clone();
    });
}

impl qobject::PageModel {
    pub fn load_route(mut self: Pin<&mut Self>, path: &QString) {
        let path_str = path.to_string();
        let route = Route::parse(&path_str);
        // The page on screen stays visible while it reloads.
        let reloads_shown_page =
            self.requested_path == path_str && !self.loading && self.error_message.is_empty();
        self.as_mut()
            .rust_mut()
            .requested_path
            .clone_from(&path_str);
        let next_id = self.active_request_id.wrapping_add(1);
        let next_sug_id = self.active_suggestion_id.wrapping_add(1);
        self.as_mut().rust_mut().active_request_id = next_id;
        self.as_mut().rust_mut().active_suggestion_id = next_sug_id;
        self.as_mut().set_error_message(QString::default());
        self.as_mut().set_refresh_error(QString::default());
        self.as_mut().set_suggestions_json(QString::from("[]"));
        let route_kind = route_kind_name(&route);
        self.as_mut().set_route_kind(QString::from(route_kind));

        if let Route::LibraryAlbum { id } = &route {
            let is_mock = *mock_auth_state().read().unwrap_or_else(|e| e.into_inner());
            if !is_mock {
                let prefer_local =
                    shared_hls_backend().apple_store().is_signed_in() || id.starts_with("daap-");
                let (sf, lang) = current_locale();
                if prefer_local {
                    if let Some(mut local) = shared_library_store().local_album_detail(id) {
                        let already_enriched = if let Some(cached) =
                            shared_library_store().get_detail(LibraryDetailKind::Album, id, &lang)
                            && !cached.catalog_id.is_empty()
                            && (!cached.bg_color.is_empty()
                                || !cached.shelves.is_empty()
                                || !cached.release_date.is_empty())
                        {
                            merge_catalog_album_metadata(&mut local, &cached);
                            true
                        } else {
                            false
                        };

                        let shelves =
                            serde_json::to_string(&local.shelves).unwrap_or_else(|_| "[]".into());
                        let tracks =
                            serde_json::to_string(&local.tracks).unwrap_or_else(|_| "[]".into());
                        apply_page_data_to_qt(self.as_mut(), &local, &shelves, &tracks);
                        self.as_mut().set_library_more_available(false);
                        self.as_mut().set_loading_more(false);
                        self.as_mut().set_loading(false);
                        super::debug_server::update_page(|page| page.path = path_str);
                        mirror_page(self.as_ref());

                        if !already_enriched {
                            let qt_thread = self.qt_thread();
                            let client = Arc::clone(shared_client());
                            let album_id = id.clone();
                            shared_runtime().spawn(async move {
                                wait_for_session_boot().await;
                                let enriched = enrich_library_album_with_catalog(
                                    &client, &sf, &lang, &album_id, local,
                                )
                                .await;
                                let has_enrichment = !enriched.bg_color.is_empty()
                                    || !enriched.shelves.is_empty()
                                    || !enriched.release_date.is_empty()
                                    || !enriched.copyright.is_empty()
                                    || !enriched.audio_traits.is_empty()
                                    || !enriched.video_url.is_empty()
                                    || !enriched.artists.is_empty();
                                if !has_enrichment {
                                    return;
                                }
                                let shelves = serde_json::to_string(&enriched.shelves)
                                    .unwrap_or_else(|_| "[]".into());
                                let tracks = serde_json::to_string(&enriched.tracks)
                                    .unwrap_or_else(|_| "[]".into());
                                let _ = qt_thread.queue(move |mut qobj| {
                                    if qobj.as_ref().active_request_id != next_id {
                                        return;
                                    }
                                    apply_page_data_to_qt(
                                        qobj.as_mut(),
                                        &enriched,
                                        &shelves,
                                        &tracks,
                                    );
                                });
                            });
                        }
                        return;
                    }
                } else if let Some(cached) =
                    shared_library_store().get_detail(LibraryDetailKind::Album, id, &lang)
                {
                    let shelves =
                        serde_json::to_string(&cached.shelves).unwrap_or_else(|_| "[]".into());
                    let tracks =
                        serde_json::to_string(&cached.tracks).unwrap_or_else(|_| "[]".into());
                    apply_page_data_to_qt(self.as_mut(), &cached, &shelves, &tracks);
                    self.as_mut().set_library_more_available(false);
                    self.as_mut().set_loading_more(false);
                    self.as_mut().set_loading(false);
                    super::debug_server::update_page(|page| page.path = path_str);
                    mirror_page(self.as_ref());
                    return;
                }
            }
        }

        if let Route::LibraryPlaylist { id } = &route {
            let is_mock = *mock_auth_state().read().unwrap_or_else(|e| e.into_inner());
            if !is_mock {
                let (sf, lang) = current_locale();
                let is_daap_session = shared_hls_backend().apple_store().is_signed_in();
                let cached_local = shared_library_store()
                    .get_detail(LibraryDetailKind::Playlist, id, &lang)
                    .map(|p| (p, true))
                    .or_else(|| {
                        is_daap_session
                            .then(|| shared_library_store().local_playlist_detail_from_db(id))
                            .flatten()
                            .map(|p| (p, false))
                    });
                if let Some((mut local, from_detail_cache)) = cached_local {
                    local.tracks = shared_library_store().without_hidden_songs(local.tracks);
                    let shelves =
                        serde_json::to_string(&local.shelves).unwrap_or_else(|_| "[]".into());
                    let tracks =
                        serde_json::to_string(&local.tracks).unwrap_or_else(|_| "[]".into());
                    apply_page_data_to_qt(self.as_mut(), &local, &shelves, &tracks);
                    self.as_mut().set_library_more_available(false);
                    self.as_mut().set_loading_more(false);
                    self.as_mut().set_loading(false);
                    super::debug_server::update_page(|page| page.path = path_str);
                    mirror_page(self.as_ref());

                    let needs_enrichment = !from_detail_cache
                        || local.tracks.iter().any(|t| {
                            t.title.trim().is_empty() || (!t.in_library && t.artwork_url.is_empty())
                        })
                        || (local.has_collaboration && local.collaborators.is_empty());
                    let needs_bg_refresh = local.bg_color.is_empty();

                    if needs_enrichment || needs_bg_refresh {
                        let qt_thread = self.qt_thread();
                        let client = Arc::clone(shared_client());
                        let pid = id.clone();
                        let mut catalog_id = local.catalog_id.clone();
                        let mut artwork_url = local.artwork_url.clone();
                        let mut current_bg_color = local.bg_color.clone();
                        shared_runtime().spawn(async move {
                            wait_for_session_boot().await;
                            if needs_enrichment
                                && shared_hls_backend().apple_store().is_signed_in()
                                && let Ok(mut enriched) =
                                    super::library_sync::load_daap_playlist_detail(
                                        &client, &sf, &lang, &pid,
                                    )
                                    .await
                            {
                                enriched.tracks =
                                    shared_library_store().without_hidden_songs(enriched.tracks);
                                catalog_id = enriched.catalog_id.clone();
                                artwork_url = enriched.artwork_url.clone();
                                current_bg_color = enriched.bg_color.clone();
                                let shelves = serde_json::to_string(&enriched.shelves)
                                    .unwrap_or_else(|_| "[]".into());
                                let tracks = serde_json::to_string(&enriched.tracks)
                                    .unwrap_or_else(|_| "[]".into());
                                let _ = qt_thread.queue(move |mut qobj| {
                                    if qobj.as_ref().active_request_id != next_id {
                                        return;
                                    }
                                    apply_page_data_to_qt(
                                        qobj.as_mut(),
                                        &enriched,
                                        &shelves,
                                        &tracks,
                                    );
                                    mirror_page(qobj.as_ref());
                                });
                            }

                            if current_bg_color.is_empty() {
                                let mut resolved = endpoints::fetch_playlist_bg_color(
                                    &client,
                                    &sf,
                                    &lang,
                                    &pid,
                                    &catalog_id,
                                )
                                .await;
                                if resolved.is_none()
                                    && !artwork_url.is_empty()
                                    && let Some(hex) =
                                        crate::artwork_color::extract_dominant_hex_from_url(
                                            &artwork_url,
                                        )
                                        .await
                                {
                                    let is_dark =
                                        amuseic_musickit::library_store::is_hex_color_dark(&hex);
                                    resolved = Some((hex, is_dark));
                                }
                                if let Some((hex, is_dark)) = resolved
                                    && !hex.eq_ignore_ascii_case(&current_bg_color)
                                {
                                    shared_library_store().update_playlist_bg_color(&pid, &hex);
                                    let _ = qt_thread.queue(move |mut qobj| {
                                        if qobj.as_ref().active_request_id != next_id {
                                            return;
                                        }
                                        qobj.as_mut().set_bg_color(QString::from(&hex));
                                        qobj.as_mut().set_is_dark_ambient(is_dark);
                                        mirror_page(qobj.as_ref());
                                    });
                                }
                            }
                        });
                    }
                    return;
                }
            }
        }

        let is_home_route = matches!(&route, Route::Home) && !is_mock_auth_enabled();
        let home_cache_key = is_home_route.then(current_home_cache_key);
        let cache_shown = if let Some((account, sf_cache, lang_cache)) = home_cache_key.as_ref() {
            if let Some(data) = load_home_cache(account, sf_cache, lang_cache) {
                let shelves = serde_json::to_string(&data.shelves).unwrap_or_else(|_| "[]".into());
                let tracks = serde_json::to_string(&data.tracks).unwrap_or_else(|_| "[]".into());
                apply_page_data_to_qt(self.as_mut(), &data, &shelves, &tracks);
                self.as_mut().set_loading(false);
                self.as_mut().set_loading_more(false);
                self.as_mut().set_library_more_available(false);
                mirror_page(self.as_ref());
                true
            } else {
                false
            }
        } else {
            false
        };

        if !reloads_shown_page && !cache_shown {
            self.as_mut().set_loading(true);
        }
        super::debug_server::update_page(|page| page.path = path_str);
        mirror_page(self.as_ref());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        let songs_sort = self.songs_sort;

        shared_runtime().spawn(async move {
            let is_library_songs = matches!(route, Route::LibrarySongs);
            let is_library_playlist = matches!(route, Route::LibraryPlaylist { .. });
            let playlist_bg_target: Option<(Option<String>, String)> = match &route {
                Route::LibraryPlaylist { id } => Some((Some(id.clone()), id.clone())),
                Route::Playlist { id } => Some((None, id.clone())),
                _ => None,
            };
            let outcome = if let Some((account, sf_key, lang_key)) = &home_cache_key {
                if let Some(result) = prefetched_home_result(account, sf_key, lang_key).await {
                    RouteLoadOutcome {
                        result,
                        library_songs_raw_count: None,
                        storefront: sf_key.clone(),
                        language: lang_key.clone(),
                    }
                } else {
                    load_route_page(route, songs_sort).await
                }
            } else {
                load_route_page(route, songs_sort).await
            };
            let res = outcome.result;
            let library_songs_raw_count = outcome.library_songs_raw_count;
            let sf = outcome.storefront;
            let lang = outcome.language;
            let extract_bg_job =
                playlist_bg_target.and_then(|(lib_playlist_id, route_playlist_id)| {
                    res.as_ref().ok().and_then(|data| {
                        let needs_server_refresh =
                            data.bg_color.is_empty() || lib_playlist_id.is_some();
                        needs_server_refresh.then(|| {
                            (
                                lib_playlist_id,
                                route_playlist_id,
                                data.catalog_id.clone(),
                                data.artwork_url.clone(),
                                data.bg_color.clone(),
                            )
                        })
                    })
                });

            if let (Some((account, ..)), Ok(data)) = (&home_cache_key, &res) {
                let data = data.clone();
                let account = account.clone();
                let sf = sf.clone();
                let lang = lang.clone();
                drop(tokio::task::spawn_blocking(move || {
                    if let Err(err) = save_home_cache(&data, &account, &sf, &lang) {
                        log_error("page", &err);
                    }
                }));
            }

            let prepared = res.map(|mut data| {
                if is_library_playlist {
                    data.tracks = shared_library_store().without_hidden_songs(data.tracks);
                }
                let shelves = shelves_to_json(std::mem::take(&mut data.shelves), route_kind);
                let tracks = serde_json::to_string(&data.tracks).unwrap_or_else(|_| "[]".into());
                (data, shelves, tracks)
            });

            let qt_for_bg = qt_thread.clone();
            let _ = qt_thread.queue(move |mut qobj| {
                if qobj.as_ref().active_request_id != next_id {
                    return;
                }
                match prepared {
                    Ok((data, shelves, tracks)) => {
                        apply_page_data_to_qt(qobj.as_mut(), &data, &shelves, &tracks);
                        let more_available = if is_library_songs {
                            library_songs_raw_count.is_some_and(|raw| raw >= LIBRARY_SONGS_WINDOW)
                        } else {
                            false
                        };
                        qobj.as_mut().set_library_more_available(more_available);
                        qobj.as_mut().set_refresh_error(QString::default());
                    }
                    Err(err) => {
                        log_error("page", &err);
                        if cache_shown {
                            qobj.as_mut().set_refresh_error(QString::from(&err));
                        } else {
                            qobj.as_mut().set_error_message(QString::from(&err));
                        }
                        qobj.as_mut().set_library_more_available(false);
                    }
                }
                qobj.as_mut().set_loading_more(false);
                qobj.as_mut().set_loading(false);
                mirror_page(qobj.as_ref());
            });

            if let Some((
                lib_playlist_id,
                route_playlist_id,
                catalog_id,
                artwork_url,
                current_bg_color,
            )) = extract_bg_job
            {
                // Prefer AMP server bgColor over cached/recipe values before local fallback.
                let mut resolved = endpoints::fetch_playlist_bg_color(
                    &client,
                    &sf,
                    &lang,
                    &route_playlist_id,
                    &catalog_id,
                )
                .await;

                if resolved.is_none()
                    && current_bg_color.is_empty()
                    && !artwork_url.is_empty()
                    && let Some(hex) =
                        crate::artwork_color::extract_dominant_hex_from_url(&artwork_url).await
                {
                    let is_dark = amuseic_musickit::library_store::is_hex_color_dark(&hex);
                    resolved = Some((hex, is_dark));
                }

                if let Some((hex, is_dark)) = resolved
                    && !hex.eq_ignore_ascii_case(&current_bg_color)
                {
                    if let Some(pid) = lib_playlist_id {
                        shared_library_store().update_playlist_bg_color(&pid, &hex);
                    }
                    let _ = qt_for_bg.queue(move |mut qobj| {
                        if qobj.as_ref().active_request_id != next_id {
                            return;
                        }
                        qobj.as_mut().set_bg_color(QString::from(&hex));
                        qobj.as_mut().set_is_dark_ambient(is_dark);
                        mirror_page(qobj.as_ref());
                    });
                }
            }
        });
    }

    /// Moves the lists of a page that went off screen out of memory. `unpark` brings them back.
    pub fn park(mut self: Pin<&mut Self>) {
        if self.parked.is_some() || *self.loading() || *self.loading_more() {
            return;
        }
        let parked = ParkedLists {
            shelves: PagedText::new(self.shelves_json().to_string()),
            tracks: PagedText::new(self.tracks_json().to_string()),
        };
        self.as_mut().rust_mut().parked = Some(parked);
        self.as_mut().set_shelves_json(QString::from("[]"));
        self.as_mut().set_tracks_json(QString::from("[]"));
    }

    pub fn unpark(mut self: Pin<&mut Self>) {
        let Some(parked) = self.as_mut().rust_mut().parked.take() else {
            return;
        };
        self.as_mut()
            .set_shelves_json(QString::from(parked.shelves.as_str()));
        self.as_mut()
            .set_tracks_json(QString::from(parked.tracks.as_str()));
        mirror_page(self.as_ref());
    }

    pub fn clear_suggestions(mut self: Pin<&mut Self>) {
        let next_sug_id = self.active_suggestion_id.wrapping_add(1);
        self.as_mut().rust_mut().active_suggestion_id = next_sug_id;
        self.as_mut().set_suggestions_json(QString::from("[]"));
    }

    pub fn set_header_favorited(mut self: Pin<&mut Self>, favorited: bool) {
        self.as_mut().set_is_favorited(favorited);
    }

    pub fn set_header_in_library(mut self: Pin<&mut Self>, in_lib: bool) {
        self.as_mut().set_in_library(in_lib);
    }

    pub fn set_header_follow_state(mut self: Pin<&mut Self>, state: &QString) {
        let s = state.to_string();
        self.as_mut().set_is_favorited(s == "following");
        self.as_mut().set_follow_state(QString::from(&s));
    }

    pub fn apply_playlist_header_update(
        mut self: Pin<&mut Self>,
        title: &QString,
        description: &QString,
        is_public: bool,
    ) {
        let t = title.to_string();
        let d = description.to_string();
        self.as_mut().set_title(QString::from(t.trim()));
        self.as_mut().set_editorial_notes(QString::from(&d));
        self.as_mut().set_is_public(is_public);
    }

    pub fn apply_playlist_tracks_json(mut self: Pin<&mut Self>, tracks_json: &QString) {
        let raw = tracks_json.to_string();
        self.as_mut().set_tracks_json(QString::from(&raw));
    }

    pub fn find_library_songs(mut self: Pin<&mut Self>, query: &QString) {
        let query = query.to_string();
        let find_id = self.active_find_id.wrapping_add(1);
        self.as_mut().rust_mut().active_find_id = find_id;
        let qt_thread = self.qt_thread();
        shared_runtime().spawn_blocking(move || {
            let Some(songs) = shared_library_store().songs_containing(&query, FOUND_SONGS_LIMIT)
            else {
                return;
            };
            match serde_json::to_string(&songs) {
                Ok(songs) => {
                    let _ = qt_thread.queue(move |qobj| {
                        if qobj.active_find_id == find_id {
                            qobj.library_songs_found(QString::from(&query), QString::from(&songs));
                        }
                    });
                }
                Err(err) => log_error("page", &format!("finding songs failed: {err}")),
            }
        });
    }

    pub fn find_library_artists(mut self: Pin<&mut Self>, query: &QString) {
        let query = query.to_string();
        let find_id = self.active_find_id.wrapping_add(1);
        self.as_mut().rust_mut().active_find_id = find_id;
        let qt_thread = self.qt_thread();
        shared_runtime().spawn_blocking(move || {
            let Some(ids) = shared_library_store().artists_matching(&query) else {
                return;
            };
            match serde_json::to_string(&ids) {
                Ok(ids) => {
                    let _ = qt_thread.queue(move |qobj| {
                        if qobj.active_find_id == find_id {
                            qobj.library_artists_found(QString::from(&query), QString::from(&ids));
                        }
                    });
                }
                Err(err) => log_error("page", &format!("finding artists failed: {err}")),
            }
        });
    }

    pub fn sort_library_songs(mut self: Pin<&mut Self>, key: &QString, ascending: bool) {
        let key = key.to_string();
        let Some(sort) = SongSort::parse(&key, ascending) else {
            log_error("page", &format!("unknown songs sort key: {key}"));
            return;
        };
        if self.songs_sort == sort {
            return;
        }
        self.as_mut().rust_mut().songs_sort = sort;
        let path = self.requested_path.clone();
        if matches!(Route::parse(&path), Route::LibrarySongs) {
            self.load_route(&QString::from(&path));
        }
    }

    /// Appends the next Songs window; the Songs list calls this when scrolled near its end.
    pub fn load_more_library_songs(mut self: Pin<&mut Self>) {
        if *self.loading_more()
            || !*self.library_more_available()
            || self.route_kind().to_string() != "library"
        {
            return;
        }
        let loaded_len = self.tracks_json().len();
        let loaded_json = self.tracks_json().to_string();
        let request_id = self.active_request_id;
        let sort = self.songs_sort;
        self.as_mut().set_loading_more(true);
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let loaded = track_ids(&loaded_json);
            let offset = loaded.len();
            let result = if let Some(cached) =
                shared_library_store().songs_window(offset, LIBRARY_SONGS_WINDOW, sort)
            {
                Ok(cached)
            } else if shared_hls_backend().apple_store().is_signed_in() {
                Ok((Vec::new(), 0))
            } else {
                let (sf, lang) = current_locale();
                endpoints::fetch_library_songs_window_for_storefront(
                    &client,
                    &sf,
                    &lang,
                    sort.api_param(),
                    offset,
                    LIBRARY_SONGS_WINDOW,
                )
                .await
            };
            let page = result.map(|(songs, raw_count)| {
                (
                    new_songs_json(&loaded, songs),
                    raw_count >= LIBRARY_SONGS_WINDOW,
                )
            });
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut().set_loading_more(false);
                let (songs, more_available) = match page {
                    Ok(page) => page,
                    Err(e) => {
                        log_error("page", &format!("loading more songs failed: {e}"));
                        return;
                    }
                };
                // Only append to the list this load started from.
                if qobj.active_request_id != request_id || qobj.tracks_json().len() != loaded_len {
                    return;
                }
                if let Some(songs) = songs {
                    let songs = QString::from(&songs);
                    append_json_array(&mut qobj.as_mut().rust_mut().tracks_json, &songs);
                    qobj.as_mut().library_songs_appended(songs);
                }
                qobj.as_mut().set_library_more_available(more_available);
                mirror_page(qobj.as_ref());
            });
        });
    }

    pub fn refresh_playlist_suggestions(self: Pin<&mut Self>, playlist_id: &QString) {
        let pid = playlist_id.to_string().trim().to_owned();
        if pid.is_empty() {
            return;
        }
        let existing_tracks: Vec<TrackItem> =
            serde_json::from_str(&self.tracks_json().to_string()).unwrap_or_default();
        let raw_shelves = self.shelves_json().to_string();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            if let Ok(sug_shelf) = endpoints::fetch_playlist_suggested_songs_shelf(
                &client,
                &lang,
                &pid,
                &existing_tracks,
            )
            .await
            {
                let mut shelves: Vec<ShelfSection> =
                    serde_json::from_str(&raw_shelves).unwrap_or_default();
                if let Some(pos) = shelves.iter().position(|s| s.kind == "suggested_songs") {
                    if sug_shelf.tracks.is_empty() {
                        shelves.remove(pos);
                    } else {
                        shelves[pos] = sug_shelf;
                    }
                } else if !sug_shelf.tracks.is_empty() {
                    shelves.push(sug_shelf);
                }
                if let Ok(updated) = serde_json::to_string(&shelves) {
                    let _ = qt_thread.queue(move |mut qobj| {
                        if qobj.resource_id().to_string() == pid {
                            qobj.as_mut().set_shelves_json(QString::from(&updated));
                        }
                    });
                }
            }
        });
    }

    pub fn load_library_artist_detail(mut self: Pin<&mut Self>, artist_id: &QString) {
        let aid = artist_id.to_string().trim().to_owned();
        if aid.is_empty() {
            return;
        }
        let req_id = self.active_artist_detail_req_id.wrapping_add(1);
        self.as_mut().rust_mut().active_artist_detail_req_id = req_id;
        self.as_mut().set_selected_artist_loading(true);
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (_, lang) = current_locale();
            let prefer_local =
                shared_hls_backend().apple_store().is_signed_in() || aid.starts_with("daap-");
            let json = if prefer_local {
                if let Some(local) = shared_library_store().local_artist_detail(&aid) {
                    serde_json::to_string(&local).unwrap_or_else(|_| "{}".into())
                } else {
                    "{}".into()
                }
            } else {
                match endpoints::fetch_library_artist_detail(&client, &lang, &aid).await {
                    Ok(page) => serde_json::to_string(&page).unwrap_or_else(|_| "{}".into()),
                    Err(_) => "{}".into(),
                }
            };
            let _ = qt_thread.queue(move |mut qobj| {
                if qobj.as_ref().active_artist_detail_req_id != req_id {
                    return;
                }
                qobj.as_mut().set_selected_artist_json(QString::from(&json));
                qobj.as_mut().set_selected_artist_loading(false);
            });
        });
    }

    pub fn set_track_item_favorited(mut self: Pin<&mut Self>, track_id: &QString, favorited: bool) {
        let tid = track_id.to_string();
        if tid.is_empty() {
            return;
        }
        let raw_tracks = self.tracks_json().to_string();
        if let Ok(mut tracks) = serde_json::from_str::<Vec<TrackItem>>(&raw_tracks) {
            let mut changed = false;
            for tr in &mut tracks {
                if tr.id == tid || (!tr.catalog_id.is_empty() && tr.catalog_id == tid) {
                    tr.is_favorited = favorited;
                    tr.rating = if favorited { 1 } else { 0 };
                    changed = true;
                }
            }
            if changed && let Ok(updated) = serde_json::to_string(&tracks) {
                self.as_mut().set_tracks_json(QString::from(&updated));
            }
        }
        let raw_shelves = self.shelves_json().to_string();
        if let Ok(mut shelves) = serde_json::from_str::<Vec<ShelfSection>>(&raw_shelves) {
            let mut changed = false;
            for shelf in &mut shelves {
                for tr in &mut shelf.tracks {
                    if tr.id == tid || (!tr.catalog_id.is_empty() && tr.catalog_id == tid) {
                        tr.is_favorited = favorited;
                        tr.rating = if favorited { 1 } else { 0 };
                        changed = true;
                    }
                }
            }
            if changed {
                let updated = shelves_to_json(shelves, &self.route_kind().to_string());
                self.as_mut().set_shelves_json(QString::from(&updated));
            }
        }
    }

    pub fn load_suggestions(mut self: Pin<&mut Self>, term: &QString) {
        let term_str = term.to_string().trim().to_owned();
        let req_id = self.active_suggestion_id.wrapping_add(1);
        self.as_mut().rust_mut().active_suggestion_id = req_id;
        if term_str.is_empty() {
            self.as_mut().set_suggestions_json(QString::from("[]"));
            return;
        }
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());

        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            let res =
                endpoints::fetch_search_suggestion_items(&client, &sf, &lang, &term_str).await;
            if let Ok(list) = res {
                let json = serde_json::to_string(&list).unwrap_or_else(|_| "[]".into());
                let _ = qt_thread.queue(move |mut qobj| {
                    if qobj.as_ref().active_suggestion_id != req_id {
                        return;
                    }
                    qobj.as_mut().set_suggestions_json(QString::from(&json));
                });
            }
        });
    }

    pub fn resolve_track_route(
        self: Pin<&mut Self>,
        track_id: &QString,
        track_kind: &QString,
        target: &QString,
        fallback_term: &QString,
    ) {
        let tid = track_id.to_string().trim().to_owned();
        let tkind = track_kind.to_string().trim().to_owned();
        let tgt = target.to_string().trim().to_ascii_lowercase();
        let fallback = fallback_term.to_string().trim().to_owned();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            let (artist_id, album_id) =
                endpoints::fetch_track_relations(&client, &sf, &lang, &tid, &tkind).await;
            let (kind, id) = if tgt == "album" {
                (LibraryDetailKind::Album, album_id)
            } else {
                (LibraryDetailKind::Artist, artist_id)
            };
            let route = match page_route(kind, &id, "", missing_from_library) {
                Some(route) => route.canonical_path(),
                None if fallback.is_empty() => String::new(),
                None => search_path(&fallback),
            };
            if !route.is_empty() {
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().resolved_route(QString::from(&route));
                });
            }
        });
    }

    pub fn resolve_artist_route(self: Pin<&mut Self>, artist_name: &QString) {
        let name = artist_name.to_string().trim().to_owned();
        if name.is_empty() {
            return;
        }
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            let route = if let Some(aid) =
                endpoints::resolve_artist_id_by_name(&client, &sf, &lang, &name).await
            {
                format!("/artist/{aid}")
            } else {
                search_path(&name)
            };
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut().resolved_route(QString::from(&route));
            });
        });
    }

    pub fn resolve_catalog_route(
        self: Pin<&mut Self>,
        kind: &QString,
        id: &QString,
        name: &QString,
    ) {
        let kind = match kind.to_string().as_str() {
            "library-albums" => LibraryDetailKind::Album,
            "library-artists" => LibraryDetailKind::Artist,
            other => {
                log_error("page", &format!("no Apple Music page for kind {other:?}"));
                return;
            }
        };
        let id = id.to_string();
        let name = name.to_string();
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let (sf, lang) = current_locale();
            let store = shared_library_store();
            let saved = store.get_detail(kind, &id, &lang);
            let saved_id = saved.as_ref().map_or("", |page| page.catalog_id.as_str());
            let route = if !saved_id.is_empty() {
                match kind {
                    LibraryDetailKind::Album => format!("/album/{saved_id}"),
                    _ => format!("/artist/{saved_id}"),
                }
            } else {
                let local = match kind {
                    LibraryDetailKind::Album => store.local_album_detail(&id),
                    _ => store.local_artist_detail(&id),
                };
                let songs = local.or(saved).map(|page| page.tracks).unwrap_or_default();
                catalog_path(&client, &sf, &lang, kind, &songs, &name).await
            };
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut().resolved_route(QString::from(&route));
            });
        });
    }

    pub fn album_route(&self, id: &QString, catalog_id: &QString) -> QString {
        page_path(LibraryDetailKind::Album, id, catalog_id)
    }

    pub fn artist_route(&self, id: &QString, catalog_id: &QString) -> QString {
        page_path(LibraryDetailKind::Artist, id, catalog_id)
    }
}

fn page_path(kind: LibraryDetailKind, id: &QString, catalog_id: &QString) -> QString {
    page_route(
        kind,
        &id.to_string(),
        &catalog_id.to_string(),
        missing_from_library,
    )
    .map_or_else(QString::default, |route| {
        QString::from(&route.canonical_path())
    })
}

#[cfg(test)]
mod tests {
    use super::*;

    fn song(id: &str) -> TrackItem {
        TrackItem {
            id: id.to_owned(),
            title: format!("Zażółć \"{id}\" ]"),
            ..Default::default()
        }
    }

    const ALBUMS: &str = r#"[{"id":"library-albums","items":[{"title":"Zażółć 🎵"}]}]"#;
    const SONGS: &str = r#"[{"id":"i.1"}]"#;

    fn library_page() -> cxx::UniquePtr<qobject::PageModel> {
        let mut page = qobject::new_page_model();
        page.pin_mut().set_shelves_json(ALBUMS.into());
        page.pin_mut().set_tracks_json(SONGS.into());
        page
    }

    fn lists(page: &qobject::PageModel) -> (String, String) {
        (
            page.shelves_json().to_string(),
            page.tracks_json().to_string(),
        )
    }

    fn owned(shelves: &str, tracks: &str) -> (String, String) {
        (shelves.to_owned(), tracks.to_owned())
    }

    #[test]
    fn a_parked_page_gets_its_lists_back_unchanged() {
        let mut page = library_page();
        page.pin_mut().park();
        assert_eq!(lists(&page), owned("[]", "[]"));
        // A second call must not store the emptied lists over the real ones.
        page.pin_mut().park();
        page.pin_mut().unpark();
        assert_eq!(lists(&page), owned(ALBUMS, SONGS));
        page.pin_mut().unpark();
        assert_eq!(lists(&page), owned(ALBUMS, SONGS));
    }

    #[test]
    fn a_page_reloaded_while_parked_shows_the_new_lists() {
        let mut page = library_page();
        page.pin_mut().park();
        let fresh = r#"[{"id":"library-albums","items":[]}]"#;
        apply_page_data_to_qt(page.pin_mut(), &PageData::default(), fresh, "[]");
        page.pin_mut().unpark();
        assert_eq!(lists(&page), owned(fresh, "[]"));
    }

    #[test]
    fn a_page_that_is_still_loading_is_not_parked() {
        let mut page = library_page();
        page.pin_mut().set_loading(true);
        page.pin_mut().park();
        assert_eq!(lists(&page), owned(ALBUMS, SONGS));
        page.pin_mut().set_loading(false);
        page.pin_mut().set_loading_more(true);
        page.pin_mut().park();
        assert_eq!(lists(&page), owned(ALBUMS, SONGS));
    }

    #[test]
    fn library_cards_leave_out_blank_fields_and_read_back_unchanged() {
        let shelf = ShelfSection {
            id: "library-albums".into(),
            items: vec![LockupItem {
                id: "l.1".into(),
                title: "Zażółć".into(),
                is_explicit: true,
                date_added_unix: 7,
                ..Default::default()
            }],
            ..Default::default()
        };
        let json = shelves_to_json(vec![shelf.clone()], "library");
        let sent: serde_json::Value = serde_json::from_str(&json).unwrap();
        assert_eq!(
            sent[0]["items"][0],
            serde_json::json!({
                "id": "l.1", "title": "Zażółć", "is_explicit": true, "date_added_unix": 7
            })
        );
        assert_eq!(sent[0]["blank_item"]["children"], serde_json::json!([]));
        assert_eq!(sent[0]["blank_item"]["video_url"], "");
        assert_eq!(
            serde_json::from_str::<Vec<ShelfSection>>(&json).unwrap(),
            [shelf]
        );
    }

    #[test]
    fn appended_songs_extend_the_loaded_json() {
        let first = vec![song("i.1"), song("i.2")];
        let mut json = QString::from(&serde_json::to_string(&first).unwrap());
        let loaded = track_ids(&json.to_string());
        assert_eq!(loaded, ["i.1", "i.2"]);

        // The library can shift between pages, so the next one may repeat a song.
        let more = new_songs_json(&loaded, vec![song("i.2"), song("i.3")]).unwrap();
        append_json_array(&mut json, &QString::from(&more));

        let merged: Vec<TrackItem> = serde_json::from_str(&json.to_string()).unwrap();
        assert_eq!(merged, [song("i.1"), song("i.2"), song("i.3")]);
    }

    #[test]
    fn songs_append_to_an_empty_list() {
        let mut json = QString::from("[]");
        let more = new_songs_json(&[], vec![song("i.1")]).unwrap();
        append_json_array(&mut json, &QString::from(&more));
        assert_eq!(json.to_string(), more);
    }

    #[test]
    fn home_cache_round_trips_only_for_matching_account_and_locale() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("cache").join("home-page.json");
        let page = PageData {
            title: "Home".into(),
            subtitle: "For you".into(),
            ..Default::default()
        };
        save_home_cache_to(&path, &page, "acct-a", "us", "en-GB").unwrap();
        assert_eq!(
            load_home_cache_from(&path, "acct-a", "us", "en-GB").unwrap(),
            page
        );
        assert!(load_home_cache_from(&path, "acct-b", "us", "en-GB").is_none());
        assert!(load_home_cache_from(&path, "acct-a", "gb", "en-GB").is_none());
        assert!(load_home_cache_from(&path, "acct-a", "us", "en-US").is_none());
    }

    #[test]
    fn home_cache_is_not_written_after_the_account_changes() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("home-page.json");
        let page = PageData::default();
        let save = |current: &str| {
            save_home_cache_if_current(&path, &page, "acct-a", "us", "en-GB", || current.into())
        };
        save(HOME_SIGNED_OUT_KEY).unwrap();
        assert!(!path.exists());
        save("acct-a").unwrap();
        assert!(path.exists());
    }

    #[test]
    fn home_cache_ignores_an_older_cache_version() {
        let dir = tempfile::tempdir().unwrap();
        let path = dir.path().join("home-page.json");
        let cache = HomePageCache {
            version: HOME_CACHE_VERSION - 1,
            account: "acct-a".into(),
            storefront: "us".into(),
            language: "en-GB".into(),
            data: PageData::default(),
        };
        std::fs::write(&path, serde_json::to_vec(&cache).unwrap()).unwrap();
        assert!(load_home_cache_from(&path, "acct-a", "us", "en-GB").is_none());
    }

    #[test]
    fn home_cache_save_reports_write_failures() {
        let dir = tempfile::tempdir().unwrap();
        let blocker = dir.path().join("not-a-dir");
        std::fs::write(&blocker, b"x").unwrap();
        let path = blocker.join("home-page.json");
        assert!(save_home_cache_to(&path, &PageData::default(), "a", "us", "en-GB").is_err());
    }

    #[test]
    fn prefetched_home_expires_after_its_ttl() {
        let now = Instant::now();
        assert!(prefetched_home_is_fresh(now, now));
        assert!(prefetched_home_is_fresh(now, now + HOME_PREFETCH_TTL));
        assert!(!prefetched_home_is_fresh(
            now,
            now + HOME_PREFETCH_TTL + Duration::from_millis(1)
        ));
    }

    #[test]
    fn home_prefetch_skips_signed_out_and_cached_starts() {
        assert!(!home_prefetch_eligible("/home", false, false));
        assert!(!home_prefetch_eligible("/new", true, false));
        assert!(!home_prefetch_eligible("/home", true, true));
        assert!(home_prefetch_eligible("/home", true, false));
    }
}
