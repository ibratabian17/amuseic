use super::qobject;
use super::state::{
    current_locale, log_error, log_info, mock_auth_state, shared_client, shared_controller,
    shared_hls_backend, shared_library_store, shared_runtime, wait_for_session_boot,
};
use amuseic_api::endpoints;
use amuseic_core::artwork::is_custom_artwork;
use amuseic_core::i18n::I18nCatalog;
use amuseic_core::models::{LockupItem, PageData, ShelfSection, TrackItem};
use amuseic_core::router::Route;
use amuseic_musickit::library_store::LibraryDetailKind;
use cxx_qt::{CxxQtType, Threading};
use cxx_qt_lib::QString;
use std::pin::Pin;
use std::sync::Arc;

const LIBRARY_SONGS_WINDOW: usize = 100;
/// Songs shown for one search of the Songs page.
const FOUND_SONGS_LIMIT: usize = 1000;

pub struct PageModelRust {
    pub(super) loading: bool,
    pub(super) error_message: QString,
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
    /// Path of the last `load_route`.
    pub(super) requested_path: String,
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
            requested_path: String::new(),
            active_request_id: 0,
            active_suggestion_id: 0,
            active_artist_detail_req_id: 0,
            active_find_id: 0,
        }
    }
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
    qobj.as_mut().set_shelves_json(QString::from(shelves));
    qobj.as_mut().set_tracks_json(QString::from(tracks));
    mirror_page(qobj.as_ref());
}

#[derive(serde::Deserialize)]
struct TrackId {
    id: String,
}

fn track_ids(tracks_json: &str) -> Vec<String> {
    serde_json::from_str::<Vec<TrackId>>(tracks_json)
        .unwrap_or_default()
        .into_iter()
        .map(|track| track.id)
        .collect()
}

/// The songs not already in `loaded` as a JSON array, or `None` when there are none.
fn new_songs_json(loaded: &[String], mut songs: Vec<TrackItem>) -> Option<String> {
    let seen: std::collections::HashSet<&str> = loaded.iter().map(String::as_str).collect();
    songs.retain(|song| !seen.contains(song.id.as_str()));
    if songs.is_empty() {
        return None;
    }
    serde_json::to_string(&songs)
        .inspect_err(|e| log_error("page", &format!("encoding songs failed: {e}")))
        .ok()
}

/// Appends a non-empty compact JSON array to another without re-encoding either.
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

#[derive(serde::Serialize, serde::Deserialize)]
struct SavedConcertLocation {
    geohash: String,
    name: String,
}

fn concert_active_location_path() -> Option<std::path::PathBuf> {
    super::state::settings_dir_path().map(|dir| dir.join("concert_active_location.json"))
}

fn load_saved_concert_location() -> Option<(String, String)> {
    let path = concert_active_location_path()?;
    let raw = std::fs::read_to_string(path).ok()?;
    let saved: SavedConcertLocation = serde_json::from_str(&raw).ok()?;
    let gh = saved.geohash.trim();
    if gh.is_empty() {
        return None;
    }
    Some((gh.to_owned(), saved.name.trim().to_owned()))
}

fn save_concert_location(geohash: &str, name: &str) {
    let gh = geohash.trim();
    if gh.is_empty() {
        return;
    }
    let payload = SavedConcertLocation {
        geohash: gh.to_owned(),
        name: name.trim().to_owned(),
    };
    if let Some(path) = concert_active_location_path()
        && let Ok(json) = serde_json::to_string(&payload)
    {
        let _ = crate::external_lyrics::atomic_write(&path, json.as_bytes());
    }
}

fn clear_saved_concert_location() {
    if let Some(path) = concert_active_location_path() {
        let _ = std::fs::remove_file(path);
    }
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
        self.as_mut().set_suggestions_json(QString::from("[]"));
        self.as_mut()
            .set_route_kind(QString::from(route_kind_name(&route)));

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
                let (_, lang) = current_locale();
                if let Some(cached) =
                    shared_library_store().get_detail(LibraryDetailKind::Playlist, id, &lang)
                    && !cached.tracks.iter().any(|t| t.title.trim().is_empty())
                    && !(cached.has_collaboration && cached.collaborators.is_empty())
                    && (!cached.bg_color.is_empty() || cached.artwork_url.is_empty())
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

        if !reloads_shown_page {
            self.as_mut().set_loading(true);
        }
        super::debug_server::update_page(|page| page.path = path_str);
        mirror_page(self.as_ref());
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());

        shared_runtime().spawn(async move {
            wait_for_session_boot().await;
            let (sf, lang) = current_locale();
            let i18n = I18nCatalog::for_locale(&lang)
                .unwrap_or_else(|_| I18nCatalog::en_gb().expect("bundled en-GB.json must load"));
            let is_mock = *mock_auth_state().read().unwrap_or_else(|e| e.into_inner());
            let has_user = client.has_user_token().await;
            let is_daap_session = shared_hls_backend().apple_store().is_signed_in();

            let is_library_songs = matches!(route, Route::LibrarySongs);
            let playlist_bg_target: Option<(Option<String>, String)> = match &route {
                Route::LibraryPlaylist { id } => Some((Some(id.clone()), id.clone())),
                Route::Playlist { id } => Some((None, id.clone())),
                _ => None,
            };
            let mut library_songs_raw_count: Option<usize> = None;
            let res: Result<PageData, String> = match route {
                Route::Home => {
                    if is_mock {
                        Ok(mock_home_page())
                    } else if has_user {
                        endpoints::fetch_home_recommendations(&client, &lang)
                            .await
                            .map_err(|e| e.to_string())
                    } else {
                        endpoints::fetch_home_upsell(&client, &sf, &lang)
                            .await
                            .map_err(|e| e.to_string())
                    }
                }
                Route::New => endpoints::fetch_new_page(&client, &sf, &lang)
                    .await
                    .map_err(|e| e.to_string()),
                Route::Grouping { id } => endpoints::fetch_grouping_by_id(&client, &sf, &lang, &id)
                    .await
                    .map_err(|e| e.to_string()),
                Route::Curator { id } => endpoints::fetch_curator(&client, &sf, &lang, &id)
                    .await
                    .map_err(|e| e.to_string()),
                Route::Room { id } => endpoints::fetch_room_page(&client, &sf, &lang, &id)
                    .await
                    .map_err(|e| e.to_string()),
                Route::MultiRoom { id } => {
                    endpoints::fetch_multiroom_page(&client, &sf, &lang, &id)
                        .await
                        .map_err(|e| e.to_string())
                }
                Route::RecommendationSeeAll { id } => {
                    endpoints::fetch_recommendations_see_all_page(&client, &lang, &id)
                        .await
                        .map_err(|e| e.to_string())
                }
                Route::ArtistSeeAll { id, section } => {
                    endpoints::fetch_artist_see_all_page(&client, &sf, &lang, &id, &section)
                        .await
                        .map_err(|e| e.to_string())
                }
                Route::Concerts {
                    geo_hash,
                    loc_name,
                    date_preset,
                    genre_id,
                    container,
                } => {
                    let (eff_geo, eff_loc) = match geo_hash.as_deref().map(str::trim) {
                        Some("global") => {
                            clear_saved_concert_location();
                            (None, None)
                        }
                        Some(gh) if !gh.is_empty() => {
                            let name = loc_name.as_deref().unwrap_or("").trim().to_owned();
                            save_concert_location(gh, &name);
                            (
                                Some(gh.to_owned()),
                                (!name.is_empty()).then_some(name),
                            )
                        }
                        _ => match load_saved_concert_location() {
                            Some((gh, name)) => (Some(gh), (!name.is_empty()).then_some(name)),
                            None => (None, None),
                        },
                    };
                    endpoints::fetch_concerts_page(
                        &client,
                        &sf,
                        &lang,
                        eff_geo.as_deref(),
                        eff_loc.as_deref(),
                        date_preset.as_deref(),
                        genre_id.as_deref(),
                        container.as_deref(),
                    )
                    .await
                    .map_err(|e| e.to_string())
                }
                Route::ConcertDetail { id } => {
                    endpoints::fetch_concert_detail_page(&client, &sf, &lang, &id)
                        .await
                        .map_err(|e| e.to_string())
                }
                Route::ArtistConcerts { id } => {
                    endpoints::fetch_artist_concerts_page(&client, &sf, &lang, &id, None)
                        .await
                        .map_err(|e| e.to_string())
                }
                Route::Charts { kind, genre_id } => endpoints::fetch_charts_page(
                    &client,
                    &sf,
                    &lang,
                    kind.as_deref(),
                    genre_id.as_deref(),
                )
                .await
                .map_err(|e| e.to_string()),
                Route::Replay => endpoints::fetch_replay_page(&client, &sf, &lang)
                    .await
                    .map_err(|e| e.to_string()),
                Route::Song { id } => endpoints::fetch_song_to_album_page(&client, &sf, &lang, &id)
                    .await
                    .map_err(|e| e.to_string()),
                Route::Profile { handle } => {
                    endpoints::fetch_social_profile_page(&client, &sf, &lang, &handle)
                        .await
                        .map_err(|e| e.to_string())
                }
                Route::Credits { id } => endpoints::fetch_song_credits(&client, &sf, &lang, &id)
                    .await
                    .map_err(|e| e.to_string()),
                Route::LyricsSnippet {
                    id,
                    ts,
                    te,
                    tk,
                    lang: l_override,
                } => {
                    let eff_lang = l_override.as_deref().unwrap_or(&lang);
                    match endpoints::fetch_lyrics_snippet(&client, &sf, eff_lang, &id, ts, te, &tk)
                        .await
                    {
                        Ok(snip) => Ok(PageData {
                            title: if snip.song_name.is_empty() {
                                i18n.t("ASE.Web.Music.MediaComponents.Lyrics.Header", &[])
                            } else {
                                snip.song_name
                            },
                            subtitle: snip.artist_name,
                            artwork_url: snip.artwork_url,
                            editorial_notes: snip.snippet_lines.join("\n"),
                            share_url: snip.share_url,
                            ..Default::default()
                        }),
                        Err(e) => Err(e.to_string()),
                    }
                }
                Route::Radio => endpoints::fetch_radio_page(&client, &sf, &lang)
                    .await
                    .map_err(|e| e.to_string()),
                Route::LiveRadioSchedule { id } => {
                    endpoints::fetch_station_detail(&client, &sf, &lang, &id)
                        .await
                        .map_err(|e| e.to_string())
                }
                Route::SearchLanding => endpoints::fetch_search_landing(&client, &sf, &lang)
                    .await
                    .map_err(|e| e.to_string()),
                Route::SearchResults { term, scope } => {
                    if scope.as_deref() == Some("library") {
                        if is_mock {
                            Ok(mock_library_search_page(&term))
                        } else if has_user {
                            if let Some(local) = shared_library_store().search_local(&term) {
                                Ok(local)
                            } else if is_daap_session {
                                super::library_sync::spawn_library_sync(false);
                                Ok(PageData {
                                    title: format!("Results for “{term}”"),
                                    subtitle: "Syncing your library…".into(),
                                    ..Default::default()
                                })
                            } else {
                                endpoints::fetch_library_search(&client, &lang, &term)
                                    .await
                                    .map_err(|e| e.to_string())
                            }
                        } else {
                            Ok(PageData {
                                title: format!("Results for “{term}”"),
                                subtitle: "Sign in to search Your Library".into(),
                                ..Default::default()
                            })
                        }
                    } else {
                        endpoints::fetch_search_results(&client, &sf, &lang, &term)
                            .await
                            .map_err(|e| e.to_string())
                    }
                }
                Route::Album { id } => endpoints::fetch_album(&client, &sf, &lang, &id)
                    .await
                    .map_err(|e| e.to_string()),
                Route::Playlist { id } => {
                    let mut res = endpoints::fetch_playlist(&client, &sf, &lang, &id)
                        .await
                        .map_err(|e| e.to_string());
                    if let Ok(ref mut page) = res
                        && page.has_collaboration
                    {
                        let lib = super::state::shared_library_store();
                        if let Some(items) = lib.playlists_items() {
                            fn find_matching_lib_item<'a>(
                                items: &'a [amuseic_core::models::LockupItem],
                                cat_id: &str,
                            ) -> Option<&'a amuseic_core::models::LockupItem> {
                                for it in items {
                                    if it.catalog_id == cat_id || it.id == cat_id {
                                        return Some(it);
                                    }
                                    if !it.children.is_empty()
                                        && let Some(found) =
                                            find_matching_lib_item(&it.children, cat_id)
                                    {
                                        return Some(found);
                                    }
                                }
                                None
                            }
                            if let Some(lib_item) = find_matching_lib_item(&items, &id) {
                                if page.collaboration_invite_url.is_empty()
                                    && !lib_item.collaboration_invite_url.is_empty()
                                {
                                    page.collaboration_invite_url =
                                        lib_item.collaboration_invite_url.clone();
                                }
                                if page.collaboration_invite_type == 0
                                    && lib_item.collaboration_invite_type > 0
                                {
                                    page.collaboration_invite_type =
                                        lib_item.collaboration_invite_type;
                                }
                                if page.collaboration_invite_expiration == 0
                                    && lib_item.collaboration_invite_expiration > 0
                                {
                                    page.collaboration_invite_expiration =
                                        lib_item.collaboration_invite_expiration;
                                }
                                if !page.is_collaborative_host && lib_item.is_collaborative_host {
                                    page.is_collaborative_host = true;
                                }
                                if let Some(lib_detail) = lib.get_detail(
                                    amuseic_musickit::library_store::LibraryDetailKind::Playlist,
                                    &lib_item.id,
                                    &lang,
                                ) {
                                    if lib_detail.is_collaborative_host {
                                        page.is_collaborative_host = true;
                                    }
                                    if lib_detail.can_edit
                                        && (!page.has_collaboration || page.is_collaborative_host)
                                    {
                                        page.can_edit = true;
                                    }
                                    if page.collaboration_invite_url.is_empty()
                                        && !lib_detail.collaboration_invite_url.is_empty()
                                    {
                                        page.collaboration_invite_url =
                                            lib_detail.collaboration_invite_url;
                                    }
                                    if page.collaboration_invite_type == 0
                                        && lib_detail.collaboration_invite_type > 0
                                    {
                                        page.collaboration_invite_type =
                                            lib_detail.collaboration_invite_type;
                                    }
                                }
                                if page.is_collaborative_host
                                    && !page.collaborators.iter().any(|c| c.is_host)
                                    && page.collaborators.len() == 1
                                {
                                    page.collaborators[0].is_host = true;
                                }
                            }
                        }
                    }
                    res
                }
                Route::Artist { id } => endpoints::fetch_artist(&client, &sf, &lang, &id)
                    .await
                    .map_err(|e| e.to_string()),
                Route::MusicVideo { id } => endpoints::fetch_music_video(&client, &sf, &lang, &id)
                    .await
                    .map_err(|e| e.to_string()),
                Route::Library => {
                    let title = i18n.t("ASE.Web.Music.SideBar.Library", &[]);
                    if is_mock {
                        Ok(mock_library_page(&title))
                    } else if has_user {
                        if let Some(mut cached) = shared_library_store().recently_added_page() {
                            cached.title = title;
                            Ok(cached)
                        } else if is_daap_session {
                            super::library_sync::spawn_library_sync(false);
                            Ok(PageData {
                                title,
                                ..Default::default()
                            })
                        } else {
                            match endpoints::fetch_library_recently_added(&client, &lang).await {
                                Ok(mut page) => {
                                    let items: Vec<LockupItem> = page
                                        .shelves
                                        .iter()
                                        .flat_map(|s| s.items.clone())
                                        .collect();
                                    shared_library_store().save_recently_added(items);
                                    page.title = title;
                                    Ok(page)
                                }
                                Err(e) => Err(e.to_string()),
                            }
                        }
                    } else {
                        Ok(unauthenticated_library_page(&title))
                    }
                }
                Route::LibraryRecentlyAdded => {
                    let title = i18n.t("ASE.Web.Music.SideBar.RecentlyAdded", &[]);
                    if is_mock {
                        Ok(mock_library_page(&title))
                    } else if has_user {
                        if let Some(cached) = shared_library_store().recently_added_page() {
                            Ok(cached)
                        } else if is_daap_session {
                            super::library_sync::spawn_library_sync(false);
                            Ok(PageData {
                                title,
                                ..Default::default()
                            })
                        } else {
                            match endpoints::fetch_library_recently_added(&client, &lang).await {
                                Ok(page) => {
                                    let items: Vec<LockupItem> = page
                                        .shelves
                                        .iter()
                                        .flat_map(|s| s.items.clone())
                                        .collect();
                                    shared_library_store().save_recently_added(items);
                                    Ok(page)
                                }
                                Err(e) => Err(e.to_string()),
                            }
                        }
                    } else {
                        Ok(unauthenticated_library_page(&title))
                    }
                }
                Route::LibraryArtist { id } if id == "all" => {
                    let title = i18n.t("ASE.Web.Music.SideBar.Artists", &[]);
                    if is_mock {
                        Ok(mock_library_page(&title))
                    } else if has_user {
                        if let Some(cached) = shared_library_store().artists_page() {
                            Ok(cached)
                        } else if is_daap_session {
                            super::library_sync::spawn_library_sync(false);
                            Ok(PageData {
                                title,
                                ..Default::default()
                            })
                        } else {
                            match endpoints::fetch_library_artists(&client, &lang, None).await {
                                Ok(page) => {
                                    let items: Vec<LockupItem> = page
                                        .shelves
                                        .iter()
                                        .flat_map(|s| s.items.clone())
                                        .collect();
                                    shared_library_store().save_artists(items);
                                    Ok(page)
                                }
                                Err(e) => Err(e.to_string()),
                            }
                        }
                    } else {
                        Ok(unauthenticated_library_page(&title))
                    }
                }
                Route::LibraryArtist { id } => {
                    let title = i18n.t("ASE.Web.Music.SongsListHeaders.artist", &[]);
                    if has_user {
                        let prefer_local = is_daap_session || id.starts_with("daap-");
                        if prefer_local {
                            if let Some(local) = shared_library_store().local_artist_detail(&id) {
                                Ok(local)
                            } else if let Some(cached) = shared_library_store().get_detail(
                                LibraryDetailKind::Artist,
                                &id,
                                &lang,
                            ) {
                                Ok(cached)
                            } else {
                                super::library_sync::spawn_library_sync(false);
                                Ok(PageData {
                                    title,
                                    resource_id: id,
                                    resource_kind: "library-artists".into(),
                                    in_library: true,
                                    ..Default::default()
                                })
                            }
                        } else if let Some(cached) = shared_library_store().get_detail(
                            LibraryDetailKind::Artist,
                            &id,
                            &lang,
                        ) {
                            Ok(cached)
                        } else {
                            match endpoints::fetch_library_artist_detail(&client, &lang, &id).await
                            {
                                Ok(page) => {
                                    shared_library_store().save_detail(
                                        LibraryDetailKind::Artist,
                                        &id,
                                        &lang,
                                        page.clone(),
                                    );
                                    Ok(page)
                                }
                                Err(e) => Err(e.to_string()),
                            }
                        }
                    } else {
                        Ok(unauthenticated_library_page(&title))
                    }
                }
                Route::LibraryAlbums => {
                    let title = i18n.t("ASE.Web.Music.SideBar.Album", &[]);
                    if is_mock {
                        Ok(mock_library_page(&title))
                    } else if has_user {
                        if let Some(cached) = shared_library_store().albums_page() {
                            Ok(cached)
                        } else if is_daap_session {
                            super::library_sync::spawn_library_sync(false);
                            Ok(PageData {
                                title,
                                ..Default::default()
                            })
                        } else {
                            match endpoints::fetch_library_albums(&client, &lang, None).await {
                                Ok(page) => {
                                    let items: Vec<LockupItem> = page
                                        .shelves
                                        .iter()
                                        .flat_map(|s| s.items.clone())
                                        .collect();
                                    shared_library_store().save_albums(items);
                                    Ok(page)
                                }
                                Err(e) => Err(e.to_string()),
                            }
                        }
                    } else {
                        Ok(unauthenticated_library_page(&title))
                    }
                }
                Route::LibraryAlbum { id } => {
                    let title = i18n.t("ASE.Web.Music.SongsListHeaders.album", &[]);
                    if is_mock {
                        Ok(mock_library_album_detail(&id))
                    } else if has_user {
                        let prefer_local = is_daap_session || id.starts_with("daap-");
                        if prefer_local {
                            if let Some(local) = shared_library_store().local_album_detail(&id) {
                                let enriched = enrich_library_album_with_catalog(
                                    &client, &sf, &lang, &id, local,
                                )
                                .await;
                                Ok(enriched)
                            } else if let Some(cached) = shared_library_store().get_detail(
                                LibraryDetailKind::Album,
                                &id,
                                &lang,
                            ) {
                                Ok(cached)
                            } else {
                                super::library_sync::spawn_library_sync(false);
                                Ok(PageData {
                                    title,
                                    resource_id: id,
                                    resource_kind: "library-albums".into(),
                                    in_library: true,
                                    ..Default::default()
                                })
                            }
                        } else if let Some(cached) = shared_library_store().get_detail(
                            LibraryDetailKind::Album,
                            &id,
                            &lang,
                        ) {
                            Ok(cached)
                        } else {
                            match endpoints::fetch_library_album_detail_for_storefront(
                                &client, &sf, &lang, &id,
                            )
                            .await
                            {
                                Ok(page) => {
                                    shared_library_store().save_detail(
                                        LibraryDetailKind::Album,
                                        &id,
                                        &lang,
                                        page.clone(),
                                    );
                                    Ok(page)
                                }
                                Err(e) => Err(e.to_string()),
                            }
                        }
                    } else {
                        Ok(unauthenticated_library_page(&title))
                    }
                }
                Route::LibrarySongs => {
                    let title = i18n.t("ASE.Web.Music.SideBar.Songs", &[]);
                    if is_mock {
                        Ok(mock_library_songs_page())
                    } else if has_user {
                        if let Some((tracks, raw_count)) =
                            shared_library_store().songs_window(0, LIBRARY_SONGS_WINDOW)
                        {
                            library_songs_raw_count = Some(raw_count);
                            Ok(PageData {
                                title,
                                tracks,
                                ..Default::default()
                            })
                        } else if is_daap_session {
                            super::library_sync::spawn_library_sync(false);
                            library_songs_raw_count = Some(0);
                            Ok(PageData {
                                title,
                                ..Default::default()
                            })
                        } else {
                            endpoints::fetch_library_songs_window_for_storefront(
                                &client,
                                &sf,
                                &lang,
                                None,
                                0,
                                LIBRARY_SONGS_WINDOW,
                            )
                            .await
                            .map(|(tracks, raw_count)| {
                                library_songs_raw_count = Some(raw_count);
                                PageData {
                                    title,
                                    tracks,
                                    ..Default::default()
                                }
                            })
                            .map_err(|e| e.to_string())
                        }
                    } else {
                        Ok(unauthenticated_library_page(&title))
                    }
                }
                Route::LibraryDownloaded => {
                    let title = i18n.t("Amuseic.Offline.Downloaded", &[]);
                    let ctrl = shared_controller();
                    let tracks = ctrl.list_downloaded_tracks();
                    let stats = ctrl.offline_storage_stats();
                    let albums = group_downloaded_tracks_into_albums(&tracks);
                    let subtitle = if albums.is_empty() {
                        if stats.last_purged_count > 0 {
                            format!(
                                "{} downloaded track(s) expired after {} days offline. Reconnect to download again.",
                                stats.last_purged_count, stats.lease_days
                            )
                        } else {
                            "Encrypted offline songs stored locally. Connect to the internet at least once every 30 days to keep downloads active.".into()
                        }
                    } else {
                        format!(
                            "{} albums · {} songs · Encrypted · {}d / {}d",
                            albums.len(),
                            tracks.len(),
                            stats.days_remaining,
                            stats.lease_days
                        )
                    };
                    let shelves = if albums.is_empty() {
                        Vec::new()
                    } else {
                        vec![ShelfSection {
                            id: "downloaded-albums".into(),
                            title: title.clone(),
                            kind: "albums".into(),
                            items: albums,
                            ..Default::default()
                        }]
                    };
                    Ok(PageData {
                        title,
                        subtitle,
                        shelves,
                        ..Default::default()
                    })
                }
                Route::LibraryDownloadedAlbum { id } => {
                    let ctrl = shared_controller();
                    let tracks = ctrl.list_downloaded_tracks();
                    let mut album_tracks: Vec<TrackItem> = tracks
                        .into_iter()
                        .filter(|t| offline_album_key(t) == id)
                        .collect();
                    album_tracks.sort_by(|a, b| {
                        a.disc_number
                            .cmp(&b.disc_number)
                            .then_with(|| a.track_number.cmp(&b.track_number))
                            .then_with(|| a.title.cmp(&b.title))
                    });
                    let first = album_tracks.first();
                    let title = first
                        .map(|t| {
                            if !t.album_name.is_empty() {
                                t.album_name.clone()
                            } else {
                                t.title.clone()
                            }
                        })
                        .unwrap_or_else(|| i18n.t("Amuseic.Offline.Downloaded", &[]));
                    let subtitle = first
                        .map(|t| t.artist_name.clone())
                        .unwrap_or_default();
                    let artwork_url = first
                        .map(|t| t.artwork_url.clone())
                        .unwrap_or_default();
                    let artist_id = first
                        .map(|t| t.artist_id.clone())
                        .unwrap_or_default();
                    let artists = first
                        .map(|t| t.artists.clone())
                        .unwrap_or_default();
                    Ok(PageData {
                        title,
                        subtitle,
                        artist_id,
                        artists,
                        artwork_url,
                        resource_id: id,
                        resource_kind: "downloaded-albums".into(),
                        in_library: true,
                        tracks: album_tracks,
                        ..Default::default()
                    })
                }
                Route::LibraryMadeForYou { sort } => {
                    let title = i18n.t("ASE.Web.Music.MadeForYou", &[]);
                    if is_mock {
                        Ok(mock_library_page(&title))
                    } else if has_user {
                        if sort.is_none() {
                            if let Some(cached) = shared_library_store().made_for_you_page() {
                                Ok(cached)
                            } else {
                                match endpoints::fetch_library_made_for_you(&client, &lang, None)
                                    .await
                                {
                                    Ok(page) => {
                                        let items: Vec<LockupItem> = page
                                            .shelves
                                            .iter()
                                            .flat_map(|s| s.items.clone())
                                            .collect();
                                        shared_library_store().save_made_for_you(items);
                                        Ok(page)
                                    }
                                    Err(e) => Err(e.to_string()),
                                }
                            }
                        } else {
                            endpoints::fetch_library_made_for_you(&client, &lang, sort.as_deref())
                                .await
                                .map_err(|e| e.to_string())
                        }
                    } else {
                        Ok(unauthenticated_library_page(&title))
                    }
                }
                Route::LibraryAllPlaylists => {
                    let title = i18n.t("ASE.Web.Music.AllPlaylists.Pageheader", &[]);
                    if is_mock {
                        Ok(mock_library_page(&title))
                    } else if has_user {
                        if let Some(cached) = shared_library_store().playlists_page() {
                            Ok(cached)
                        } else if is_daap_session {
                            super::library_sync::spawn_library_sync(false);
                            Ok(PageData {
                                title,
                                ..Default::default()
                            })
                        } else {
                            match endpoints::fetch_library_all_playlists(&client, &lang).await {
                                Ok(page) => {
                                    let items: Vec<LockupItem> = page
                                        .shelves
                                        .iter()
                                        .flat_map(|s| s.items.clone())
                                        .collect();
                                    shared_library_store().save_playlists(items);
                                    Ok(page)
                                }
                                Err(e) => Err(e.to_string()),
                            }
                        }
                    } else {
                        Ok(unauthenticated_library_page(&title))
                    }
                }
                Route::LibraryPlaylistFolder { id } => {
                    if has_user {
                        if is_daap_session {
                            if let Some(local) = shared_library_store().local_playlist_folder(&id) {
                                Ok(local)
                            } else if let Some(cached) = shared_library_store().get_detail(
                                LibraryDetailKind::PlaylistFolder,
                                &id,
                                &lang,
                            ) {
                                Ok(cached)
                            } else {
                                super::library_sync::spawn_library_sync(false);
                                Ok(PageData {
                                    title: "Playlist Folder".into(),
                                    resource_id: id,
                                    resource_kind: "library-playlist-folders".into(),
                                    in_library: true,
                                    ..Default::default()
                                })
                            }
                        } else if let Some(cached) = shared_library_store().get_detail(
                            LibraryDetailKind::PlaylistFolder,
                            &id,
                            &lang,
                        ) {
                            Ok(cached)
                        } else {
                            match endpoints::fetch_library_playlist_folder(&client, &lang, &id)
                                .await
                            {
                                Ok(page) => {
                                    shared_library_store().save_detail(
                                        LibraryDetailKind::PlaylistFolder,
                                        &id,
                                        &lang,
                                        page.clone(),
                                    );
                                    Ok(page)
                                }
                                Err(e) => Err(e.to_string()),
                            }
                        }
                    } else {
                        Ok(unauthenticated_library_page("Playlist Folder"))
                    }
                }
                Route::LibraryPlaylist { id } => {
                    if is_mock {
                        Ok(mock_library_playlist_detail(&id))
                    } else if has_user {
                        if is_daap_session {
                            super::library_sync::load_daap_playlist_detail(&client, &sf, &lang, &id)
                                .await
                        } else if let Some(cached) = shared_library_store().get_detail(
                            LibraryDetailKind::Playlist,
                            &id,
                            &lang,
                        ) {
                            Ok(cached)
                        } else {
                            match endpoints::fetch_library_playlist_detail_for_storefront(
                                &client, &sf, &lang, &id,
                            )
                            .await
                            {
                                Ok(page) => {
                                    shared_library_store().save_detail(
                                        LibraryDetailKind::Playlist,
                                        &id,
                                        &lang,
                                        page.clone(),
                                    );
                                    Ok(page)
                                }
                                Err(e) => Err(e.to_string()),
                            }
                        }
                    } else {
                        Ok(unauthenticated_library_page(
                            &i18n.t("ASE.Web.Music.IXDisplayableKind.playlist.one", &[]),
                        ))
                    }
                }
                Route::LibraryMusicVideos => {
                    let title = i18n.t("ASE.Web.Music.SideBar.MusicVideos", &[]);
                    if is_mock {
                        Ok(unauthenticated_library_page(&title))
                    } else if has_user {
                        if let Some(cached) = shared_library_store().music_videos_page() {
                            Ok(cached)
                        } else if is_daap_session {
                            super::library_sync::spawn_library_sync(false);
                            Ok(PageData {
                                title,
                                ..Default::default()
                            })
                        } else {
                            match endpoints::fetch_library_music_videos(&client, &lang).await {
                                Ok(page) => {
                                    let items: Vec<LockupItem> = page
                                        .shelves
                                        .iter()
                                        .flat_map(|s| s.items.clone())
                                        .collect();
                                    shared_library_store()
                                        .save_music_videos(items, page.tracks.clone());
                                    Ok(page)
                                }
                                Err(e) => Err(e.to_string()),
                            }
                        }
                    } else {
                        Ok(unauthenticated_library_page(&title))
                    }
                }
                Route::LibraryComposers => {
                    let title = i18n.t("Amuseic.Library.Composers", &[]);
                    if is_mock || !has_user {
                        Ok(unauthenticated_library_page(&title))
                    } else {
                        Ok(shared_library_store().composers_page().unwrap_or_else(|| {
                            PageData {
                                title,
                                ..Default::default()
                            }
                        }))
                    }
                }
                Route::LibraryGenres => {
                    let title = i18n.t("Amuseic.Library.Genres", &[]);
                    if is_mock || !has_user {
                        Ok(unauthenticated_library_page(&title))
                    } else {
                        Ok(shared_library_store().genres_page().unwrap_or_else(|| {
                            PageData {
                                title,
                                ..Default::default()
                            }
                        }))
                    }
                }
                Route::LibraryCompilations => {
                    let title = i18n.t("Amuseic.Library.Compilations", &[]);
                    if is_mock || !has_user {
                        Ok(unauthenticated_library_page(&title))
                    } else {
                        Ok(shared_library_store().compilations_page().unwrap_or_else(|| {
                            PageData {
                                title,
                                ..Default::default()
                            }
                        }))
                    }
                }
                Route::LibraryTvAndMovies => {
                    let title = i18n.t("Amuseic.Library.TvAndMovies", &[]);
                    if is_mock || !has_user {
                        Ok(unauthenticated_library_page(&title))
                    } else {
                        Ok(shared_library_store().tv_and_movies_page().unwrap_or_else(|| {
                            PageData {
                                title,
                                ..Default::default()
                            }
                        }))
                    }
                }
                Route::JoinSharePlay { p, .. } => {
                    let page = PageData {
                        title: "SharePlay".into(),
                        subtitle: if p.is_empty() {
                            "Group Session".into()
                        } else {
                            format!("Session {p}")
                        },
                        resource_id: p.clone(),
                        resource_kind: "shareplay".into(),
                        editorial_notes: "SharePlay group listening sessions require Apple Music on iOS, iPadOS, macOS, or Android. Open this session link on a supported device to join.".into(),
                        ..Default::default()
                    };
                    Ok(page)
                }
                other => {
                    log_info(
                        "router",
                        &format!(
                            "Unhandled route {}, loading browse fallback",
                            other.canonical_path()
                        ),
                    );
                    endpoints::fetch_new_page(&client, &sf, &lang)
                        .await
                        .map_err(|e| e.to_string())
                }
            };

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

            let prepared = res.map(|data| {
                let shelves = serde_json::to_string(&data.shelves).unwrap_or_else(|_| "[]".into());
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
                            library_songs_raw_count
                                .is_some_and(|raw| raw >= LIBRARY_SONGS_WINDOW)
                        } else {
                            false
                        };
                        qobj.as_mut().set_library_more_available(more_available);
                    }
                    Err(err) => {
                        log_error("page", &err);
                        qobj.as_mut().set_error_message(QString::from(&err));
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
                // Utamakan bgColor dari server AMP (menimpa cache/recipe lama) sebelum fallback lokal.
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
        self.as_mut().set_loading_more(true);
        let qt_thread = self.qt_thread();
        let client = Arc::clone(shared_client());
        shared_runtime().spawn(async move {
            let loaded = track_ids(&loaded_json);
            let offset = loaded.len();
            let result = if let Some(cached) =
                shared_library_store().songs_window(offset, LIBRARY_SONGS_WINDOW)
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
                    None,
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
            if changed && let Ok(updated) = serde_json::to_string(&shelves) {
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
            let route = if tgt == "album" {
                if !album_id.is_empty() {
                    if album_id.starts_with("l.") {
                        format!("/library/albums/{album_id}")
                    } else {
                        format!("/album/{album_id}")
                    }
                } else if !fallback.is_empty() {
                    format!("/search?term={fallback}")
                } else {
                    String::new()
                }
            } else if !artist_id.is_empty() {
                if artist_id.starts_with("r.") {
                    format!("/library/artist/{artist_id}")
                } else {
                    format!("/artist/{artist_id}")
                }
            } else if !fallback.is_empty() {
                format!("/search?term={fallback}")
            } else {
                String::new()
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
                format!("/search?term={name}")
            };
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut().resolved_route(QString::from(&route));
            });
        });
    }
}

fn route_kind_name(r: &Route) -> &'static str {
    match r {
        Route::Home => "home",
        Route::New
        | Route::Grouping { .. }
        | Route::Room { .. }
        | Route::MultiRoom { .. }
        | Route::RecommendationSeeAll { .. }
        | Route::ArtistSeeAll { .. } => "new",
        Route::Charts { .. } => "charts",
        Route::Replay => "replay",
        Route::Concerts { .. } => "concerts",
        Route::ConcertDetail { .. } => "concert",
        Route::ArtistConcerts { .. } => "artist-concerts",
        Route::Curator { .. } => "curator",
        Route::Profile { .. } => "profile",
        Route::LyricsSnippet { .. } => "lyrics-snippet",
        Route::Credits { .. } => "credits",
        Route::Radio => "radio",
        Route::SearchLanding | Route::SearchResults { .. } => "search",
        Route::Album { .. }
        | Route::LibraryAlbum { .. }
        | Route::LibraryDownloadedAlbum { .. }
        | Route::Song { .. } => "album",
        Route::Playlist { .. } | Route::LibraryPlaylist { .. } => "playlist",
        Route::LiveRadioSchedule { .. } => "station",
        Route::MusicVideo { .. } => "music-video",
        Route::JoinSharePlay { .. } => "shareplay",
        Route::Artist { id } if id != "all" => "artist",
        Route::LibraryArtist { id } if id != "all" => "artist",
        _ => "library",
    }
}

pub(super) fn offline_album_key(t: &TrackItem) -> String {
    let raw_aid = t.album_id.trim();
    if !raw_aid.is_empty()
        && raw_aid
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'.' || b == b'-' || b == b'_')
    {
        return raw_aid.to_owned();
    }
    let basis = if !t.album_name.trim().is_empty() {
        format!(
            "{}::{}",
            t.album_name.trim().to_ascii_lowercase(),
            t.artist_name.trim().to_ascii_lowercase()
        )
    } else {
        format!("single::{}", t.id)
    };
    let mut h: u64 = 0xcbf29ce484222325;
    for b in basis.as_bytes() {
        h ^= u64::from(*b);
        h = h.wrapping_mul(0x100000001b3);
    }
    format!("alb-{h:016x}")
}

fn group_downloaded_tracks_into_albums(tracks: &[TrackItem]) -> Vec<LockupItem> {
    let mut order: Vec<String> = Vec::new();
    let mut map: std::collections::HashMap<String, Vec<&TrackItem>> =
        std::collections::HashMap::new();
    for t in tracks {
        let key = offline_album_key(t);
        if !map.contains_key(&key) {
            order.push(key.clone());
        }
        map.entry(key).or_default().push(t);
    }
    let mut albums = Vec::with_capacity(order.len());
    for key in order {
        if let Some(group) = map.get(&key)
            && let Some(first) = group.first()
        {
            let title = if !first.album_name.trim().is_empty() {
                first.album_name.clone()
            } else {
                first.title.clone()
            };
            let subtitle = first.artist_name.clone();
            let artwork_url = group
                .iter()
                .find(|t| !t.artwork_url.is_empty())
                .map(|t| t.artwork_url.clone())
                .unwrap_or_default();
            let is_explicit = group.iter().any(|t| t.is_explicit);
            albums.push(LockupItem {
                id: key.clone(),
                kind: "downloaded-albums".into(),
                title,
                subtitle,
                artwork_url,
                route_path: format!("/library/downloaded/album/{key}"),
                is_explicit,
                aspect_ratio: "1:1".into(),
                in_library: true,
                ..Default::default()
            });
        }
    }
    albums
}

fn unauthenticated_library_page(title: &str) -> PageData {
    PageData {
        title: title.to_owned(),
        subtitle: "Sign in to view your personalized library".into(),
        ..Default::default()
    }
}

pub(super) fn mock_playlists_list() -> Vec<LockupItem> {
    vec![
        LockupItem {
            id: "p.pin2".into(),
            kind: "library-playlists".into(),
            title: "Late Night Focus".into(),
            subtitle: "Playlist".into(),
            route_path: "/library/playlist/p.pin2".into(),
            aspect_ratio: "square".into(),
            in_library: true,
            ..Default::default()
        },
        LockupItem {
            id: "p.pl2".into(),
            kind: "library-playlists".into(),
            title: "Electronic Essentials".into(),
            subtitle: "Playlist".into(),
            route_path: "/library/playlist/p.pl2".into(),
            aspect_ratio: "square".into(),
            in_library: true,
            ..Default::default()
        },
    ]
}

fn mock_home_page() -> PageData {
    PageData {
        title: "Home".into(),
        shelves: vec![
            ShelfSection {
                id: "home-top-picks".into(),
                title: "Top Picks for You".into(),
                kind: "powerswoosh".into(),
                hide_chevron: true,
                items: vec![
                    LockupItem {
                        id: "1506824657".into(),
                        kind: "albums".into(),
                        title: "Por Primera Vez".into(),
                        subtitle: "Camilo".into(),
                        eyebrow: "Listen Again".into(),
                        hero_artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music125/v4/a5/62/6a/a5626ad3-8eca-1db3-fdac-2922982d1a9e/886448400929.jpg/450x600SHT.AMTPPS01.webp?l=en-GB".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music125/v4/a5/62/6a/a5626ad3-8eca-1db3-fdac-2922982d1a9e/886448400929.jpg/300x300bb.webp".into(),
                        bg_color: "#19130f".into(),
                        aspect_ratio: "tall".into(),
                        route_path: "/album/1506824657".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "pl.pm-01ed408c735a7f33da0f84983e4001bc".into(),
                        kind: "playlists".into(),
                        title: "Heavy Rotation".into(),
                        subtitle: "Bridgit Mendler, Prominent Band, J-Rocks, Nasyid Gontor and more".into(),
                        eyebrow: "Made for You".into(),
                        hide_title: true,
                        hero_artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Features/v4/ef/70/65/ef7065d4-3fe0-267a-120f-307d6075176d/11950a8d-60ab-4baf-8941-d7af0b1bd8b4.png/450x600sr.webp".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Features/v4/34/00/93/3400936b-a57c-b446-5f61-3ad62516c170/24791cf4-c09d-4f62-a548-08839d984fbb.png/300x300cc.webp".into(),
                        bg_color: "#cb6900".into(),
                        route_path: "/playlist/pl.pm-01ed408c735a7f33da0f84983e4001bc".into(),
                        aspect_ratio: "tall".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "ra.358614488".into(),
                        kind: "stations".into(),
                        title: "Bridgit Mendler & Similar Artists".into(),
                        subtitle: "".into(),
                        eyebrow: "Featuring Bridgit Mendler".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Features124/v4/b6/43/e5/b643e551-c0af-95a1-9b5a-0c76d3489e35/mzl.qlttpcid.jpg/296x296AM.RSMA04.webp?imgLeft=AMCArtistImages211%2Fv4%2F97%2F29%2Ff6%2F9729f658-0695-bcbf-b999-109132dd7aef%2Ffile_cropped.png&imgRight=AMCArtistImages221%2Fv4%2Fb8%2F94%2F67%2Fb8946780-17ee-7897-960b-4365afa4aeae%2Fami-identity-cc64ebed2010125d7f6cfc205f49983d-2025-06-11T16-08-39.460Z_cropped.png".into(),
                        bg_color: "#1a1916".into(),
                        route_path: "/station/ra.358614488".into(),
                        aspect_ratio: "chin".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "1833799253".into(),
                        kind: "albums".into(),
                        title: "Santri Indonesia - Single".into(),
                        subtitle: "Prominent Band".into(),
                        eyebrow: "More from Prominent Band".into(),
                        hero_artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music221/v4/08/a2/93/08a29363-0b92-f9e6-13d4-4de798183ea5/artwork.jpg/450x600SHT.AMTPPS01.webp?l=en-GB".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music221/v4/08/a2/93/08a29363-0b92-f9e6-13d4-4de798183ea5/artwork.jpg/300x300bb.webp".into(),
                        bg_color: "#883114".into(),
                        route_path: "/album/1833799253".into(),
                        aspect_ratio: "tall".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "6835545591".into(),
                        kind: "albums".into(),
                        title: "Sebeeny - Single".into(),
                        subtitle: "TUL8TE".into(),
                        eyebrow: "New Release".into(),
                        hero_artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music211/v4/27/8e/25/278e255b-a3a7-9a10-8a1f-ae8f5acfa8ef/cover.jpg/450x600SHT.AMTPPS01.webp?l=en-GB".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music211/v4/27/8e/25/278e255b-a3a7-9a10-8a1f-ae8f5acfa8ef/cover.jpg/300x300bb.webp".into(),
                        bg_color: "#255494".into(),
                        route_path: "/album/6835545591".into(),
                        aspect_ratio: "tall".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "ra.q-GAI6IGMxODAzZWRhYmVlMjJlZWMxYWJiNzBmZjc1N2FhOTVm".into(),
                        kind: "stations".into(),
                        title: "Discovery Station".into(),
                        subtitle: "".into(),
                        eyebrow: "Made for You".into(),
                        hero_artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Features/v4/c4/b7/c6/c4b7c6fe-d415-d431-205d-e0faf3c5ed18/0e9a45f5-5ceb-4319-be31-d873202aae52.png/450x600sr.webp".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Features/v4/21/37/6d/21376d86-9cd3-8a84-59ae-7bd4714d70ca/9e12fd03-9adc-444e-b787-b0208f0148bf.png/300x300sr.webp".into(),
                        bg_color: "#451793".into(),
                        route_path: "/station/ra.q-GAI6IGMxODAzZWRhYmVlMjJlZWMxYWJiNzBmZjc1N2FhOTVm".into(),
                        aspect_ratio: "tall".into(),
                        ..Default::default()
                    },
                ],
                tracks: Vec::new(),
                ..Default::default()
            },
            ShelfSection {
                id: "home-recently-played".into(),
                title: "Recently Played".into(),
                kind: "lockup".into(),
                items: vec![
                    LockupItem {
                        id: "1823621944".into(),
                        kind: "albums".into(),
                        title: "All or Nothing".into(),
                        subtitle: "Prominent Band".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music211/v4/76/02/2f/76022f4f-a856-6605-1f08-cbfdf9287160/artwork.jpg/296x296bf.webp".into(),
                        route_path: "/album/1823621944".into(),
                        aspect_ratio: "square".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "1454404942".into(),
                        kind: "albums".into(),
                        title: "Qesset Hob".into(),
                        subtitle: "Ramy Ayach".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music114/v4/f8/bc/fe/f8bcfeb2-0c56-06f3-d2d8-b59aaf43ca8a/Qesset_Hob.jpg/296x296bf.webp".into(),
                        route_path: "/album/1454404942".into(),
                        aspect_ratio: "square".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "l.35fkGk".into(),
                        kind: "library-albums".into(),
                        title: "Por Primera Vez".into(),
                        subtitle: "Camilo".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music125/v4/a5/62/6a/a5626ad3-8eca-1db3-fdac-2922982d1a9e/886448400929.jpg/296x296bf.webp".into(),
                        route_path: "/library/albums/l.35fkGk".into(),
                        aspect_ratio: "square".into(),
                        in_library: true,
                        ..Default::default()
                    },
                    LockupItem {
                        id: "1440623290".into(),
                        kind: "albums".into(),
                        title: "Hello My Name Is... (Deluxe Version)".into(),
                        subtitle: "Bridgit Mendler".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music124/v4/9a/ae/0d/9aae0d53-58d9-5082-bc07-db4223758b6d/00050087287467.rgb.jpg/296x296bf.webp".into(),
                        route_path: "/album/1440623290".into(),
                        aspect_ratio: "square".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "p.KoKOWr2u3mRzJ1K".into(),
                        kind: "library-playlists".into(),
                        title: "Indonesian Music Today".into(),
                        subtitle: "Apple Music Indonesian Music".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Features115/v4/bf/dd/8d/bfdd8d51-8402-9aa1-4633-ee85d182adff/U0MtTVMtV1ctSW5kb25lc2lhbl9NdXNpY19Ub2RheS1BREFNX0lEPTEwNDg0Nzg2MTYucG5n.png/296x296SC.DN02.webp".into(),
                        route_path: "/library/playlist/p.KoKOWr2u3mRzJ1K".into(),
                        aspect_ratio: "square".into(),
                        in_library: true,
                        ..Default::default()
                    },
                ],
                tracks: Vec::new(),
                ..Default::default()
            },
            ShelfSection {
                id: "home-more-from".into(),
                title: "Prominent Band".into(),
                header_eyebrow: "More From".into(),
                header_artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music116/v4/e6/86/3c/e6863ce8-51dd-642b-36a8-b5f74a85218b/artwork.jpg/120x120ac.webp".into(),
                header_artwork_kind: "artists".into(),
                kind: "lockup".into(),
                items: vec![
                    LockupItem {
                        id: "1645760556".into(),
                        kind: "albums".into(),
                        title: "Tuk Jadi Pemenang (Ost. Super Camp) - Single".into(),
                        subtitle: "Prominent Band".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music122/v4/e2/34/8e/e2348e2a-b914-9486-3d0d-7c1e3e4e9bfe/artwork.jpg/296x296bf.webp".into(),
                        route_path: "/album/1645760556".into(),
                        aspect_ratio: "square".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "1833799253".into(),
                        kind: "albums".into(),
                        title: "Santri Indonesia - Single".into(),
                        subtitle: "Prominent Band".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music221/v4/08/a2/93/08a29363-0b92-f9e6-13d4-4de798183ea5/artwork.jpg/296x296bf.webp".into(),
                        route_path: "/album/1833799253".into(),
                        aspect_ratio: "square".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "6795882301".into(),
                        kind: "albums".into(),
                        title: "Instrumental Album (Acoustic Version)".into(),
                        subtitle: "Prominent Band".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music211/v4/b3/1c/2b/b31c2b61-419d-083c-a84f-690750c0f4fb/artwork.jpg/296x296bf.webp".into(),
                        route_path: "/album/6795882301".into(),
                        aspect_ratio: "square".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "1606548514".into(),
                        kind: "albums".into(),
                        title: "Tetap Bersamamu (Ost. Yudisium 593) - Single".into(),
                        subtitle: "Prominent Band".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/85/9d/1a/859d1a44-5e63-1c63-9927-80c39f160644/artwork.jpg/296x296bf.webp".into(),
                        route_path: "/album/1606548514".into(),
                        aspect_ratio: "square".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "1885973347".into(),
                        kind: "albums".into(),
                        title: "Sang Terdepan (feat. Immortal FC) - Single".into(),
                        subtitle: "Prominent Band".into(),
                        artwork_url: "https://is1-ssl.mzstatic.com/image/thumb/Music221/v4/73/bd/99/73bd9993-d3f4-f11e-08bc-9789667f1c67/artwork.jpg/296x296bf.webp".into(),
                        route_path: "/album/1885973347".into(),
                        aspect_ratio: "square".into(),
                        ..Default::default()
                    },
                ],
                tracks: Vec::new(),
                ..Default::default()
            },
            ShelfSection {
                id: "home-circle-artists".into(),
                title: "More Like Daft Punk".into(),
                kind: "circle_lockup".into(),
                items: vec![
                    LockupItem {
                        id: "5468295".into(),
                        kind: "artists".into(),
                        title: "Daft Punk".into(),
                        subtitle: "Artist".into(),
                        route_path: "/artist/5468295".into(),
                        aspect_ratio: "circle".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "29457249".into(),
                        kind: "artists".into(),
                        title: "Justice".into(),
                        subtitle: "Artist".into(),
                        route_path: "/artist/29457249".into(),
                        aspect_ratio: "circle".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "412778295".into(),
                        kind: "artists".into(),
                        title: "Disclosure".into(),
                        subtitle: "Artist".into(),
                        route_path: "/artist/412778295".into(),
                        aspect_ratio: "circle".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "312095".into(),
                        kind: "artists".into(),
                        title: "Kavinsky".into(),
                        subtitle: "Artist".into(),
                        route_path: "/artist/312095".into(),
                        aspect_ratio: "circle".into(),
                        ..Default::default()
                    },
                    LockupItem {
                        id: "651789".into(),
                        kind: "artists".into(),
                        title: "M83".into(),
                        subtitle: "Artist".into(),
                        route_path: "/artist/651789".into(),
                        aspect_ratio: "circle".into(),
                        ..Default::default()
                    },
                ],
                tracks: Vec::new(),
                ..Default::default()
            },
        ],
        ..Default::default()
    }
}

fn mock_library_page(title: &str) -> PageData {
    PageData {
        title: title.to_owned(),
        shelves: vec![ShelfSection {
            id: format!("mock-{}", title.to_ascii_lowercase().replace(' ', "-")),
            title: title.to_owned(),
            kind: "lockup".into(),
            items: vec![
                LockupItem {
                    id: "l.pin1".into(),
                    kind: "library-albums".into(),
                    title: "Random Access Memories".into(),
                    subtitle: "Daft Punk".into(),
                    route_path: "/library/albums/l.pin1".into(),
                    aspect_ratio: "square".into(),
                    in_library: true,
                    ..Default::default()
                },
                LockupItem {
                    id: "p.pin2".into(),
                    kind: "library-playlists".into(),
                    title: "Late Night Focus".into(),
                    subtitle: "Playlist".into(),
                    route_path: "/library/playlist/p.pin2".into(),
                    aspect_ratio: "square".into(),
                    in_library: true,
                    ..Default::default()
                },
            ],
            tracks: Vec::new(),
            ..Default::default()
        }],
        ..Default::default()
    }
}

fn mock_library_songs_page() -> PageData {
    PageData {
        title: "Songs".into(),
        tracks: vec![
            TrackItem {
                id: "s.1".into(),
                track_number: 1,
                disc_number: 1,
                title: "Get Lucky".into(),
                artist_name: "Daft Punk".into(),
                album_name: "Random Access Memories".into(),
                duration_ms: 248000,
                kind: "library-songs".into(),
                in_library: true,
                ..Default::default()
            },
            TrackItem {
                id: "s.2".into(),
                track_number: 2,
                disc_number: 1,
                title: "Instant Crush".into(),
                artist_name: "Daft Punk".into(),
                album_name: "Random Access Memories".into(),
                duration_ms: 337000,
                kind: "library-songs".into(),
                in_library: true,
                ..Default::default()
            },
        ],
        ..Default::default()
    }
}

fn mock_library_album_detail(id: &str) -> PageData {
    let mut p = mock_library_songs_page();
    p.title = "Random Access Memories".into();
    p.subtitle = "Daft Punk".into();
    p.genre = "Electronic".into();
    p.release_date = "2013-05-17".into();
    p.resource_id = id.to_owned();
    p.resource_kind = "library-albums".into();
    p.in_library = true;
    p
}

fn mock_library_playlist_detail(id: &str) -> PageData {
    let mut p = mock_library_songs_page();
    p.title = "Late Night Focus".into();
    p.subtitle = "Your Library".into();
    p.resource_id = id.to_owned();
    p.resource_kind = "library-playlists".into();
    p.in_library = true;
    p
}

fn mock_library_search_page(term: &str) -> PageData {
    let mut p = mock_library_page(&format!("Results for “{term}”"));
    p.subtitle = "Your Library".into();
    p
}

fn merge_catalog_album_metadata(local: &mut PageData, cat: &PageData) {
    // The catalog page may be a cached copy that holds a since replaced cover.
    if !is_custom_artwork(&local.artwork_url) && !is_custom_artwork(&cat.artwork_url) {
        if !cat.bg_color.is_empty() {
            local.bg_color = cat.bg_color.clone();
            local.is_dark_ambient = cat.is_dark_ambient;
        }
        if !cat.artwork_url.is_empty() {
            local.artwork_url = cat.artwork_url.clone();
        }
        if !cat.hero_artwork_url.is_empty() {
            local.hero_artwork_url = cat.hero_artwork_url.clone();
        }
        if !cat.video_url.is_empty() {
            local.video_url = cat.video_url.clone();
        }
        if !cat.video_url_mobile.is_empty() {
            local.video_url_mobile = cat.video_url_mobile.clone();
        }
    }
    if !cat.release_date.is_empty() {
        local.release_date = cat.release_date.clone();
    }
    if !cat.copyright.is_empty() {
        local.copyright = cat.copyright.clone();
    }
    if !cat.audio_traits.is_empty() {
        local.audio_traits = cat.audio_traits.clone();
    }
    if local.genre.is_empty() && !cat.genre.is_empty() {
        local.genre = cat.genre.clone();
    }
    if !cat.editorial_notes.is_empty() {
        local.editorial_notes = cat.editorial_notes.clone();
    }
    if !cat.share_url.is_empty() {
        local.share_url = cat.share_url.clone();
    }
    if cat.resource_kind == "albums" && !cat.resource_id.is_empty() {
        local.catalog_id = cat.resource_id.clone();
    } else if !cat.catalog_id.is_empty() {
        local.catalog_id = cat.catalog_id.clone();
    }
    if !cat.artists.is_empty() {
        local.artists = cat.artists.clone();
    }
    if !cat.artist_id.is_empty() {
        local.artist_id = cat.artist_id.clone();
    }
    if !cat.shelves.is_empty() {
        local.shelves = cat.shelves.clone();
    }
    if !cat.tracks.is_empty() {
        let mut by_cat_id: std::collections::HashMap<&str, &amuseic_core::models::TrackItem> =
            std::collections::HashMap::with_capacity(cat.tracks.len());
        for ct in &cat.tracks {
            if !ct.catalog_id.is_empty() {
                by_cat_id.insert(ct.catalog_id.as_str(), ct);
            }
            if !ct.id.is_empty() {
                by_cat_id.entry(ct.id.as_str()).or_insert(ct);
            }
        }
        for t in &mut local.tracks {
            let matched = (!t.catalog_id.is_empty())
                .then(|| by_cat_id.get(t.catalog_id.as_str()).copied())
                .flatten()
                .or_else(|| by_cat_id.get(t.id.as_str()).copied());
            if let Some(ct) = matched {
                if !ct.artists.is_empty() {
                    t.artists = ct.artists.clone();
                }
                if !ct.artist_id.is_empty() {
                    t.artist_id = ct.artist_id.clone();
                }
                if !ct.album_id.is_empty() && t.album_id.is_empty() {
                    t.album_id = ct.album_id.clone();
                }
                if !ct.artwork_url.is_empty() && t.artwork_url.is_empty() {
                    t.artwork_url = ct.artwork_url.clone();
                }
                if ct.is_explicit {
                    t.is_explicit = true;
                }
                if ct.is_popular {
                    t.is_popular = true;
                }
            } else if t.artists.is_empty() && !local.artists.is_empty() {
                t.artists = local.artists.clone();
            }
        }
    }
}

/// Compares album titles, ignoring case and the catalog's " - Single" / " - EP" suffix.
fn is_same_album_title(a: &str, b: &str) -> bool {
    let key = |title: &str| {
        let title = title.trim().to_lowercase();
        [" - single", " - ep"]
            .iter()
            .find_map(|suffix| title.strip_suffix(suffix))
            .unwrap_or(&title)
            .to_owned()
    };
    key(a) == key(b)
}

async fn enrich_library_album_with_catalog(
    client: &amuseic_api::client::AmpClient,
    sf: &str,
    lang: &str,
    id: &str,
    mut local: PageData,
) -> PageData {
    if let Some(cached) = shared_library_store().get_detail(LibraryDetailKind::Album, id, lang)
        && !cached.catalog_id.is_empty()
        && (!cached.bg_color.is_empty()
            || !cached.shelves.is_empty()
            || !cached.release_date.is_empty())
    {
        merge_catalog_album_metadata(&mut local, &cached);
        return local;
    }

    let is_numeric = |s: &str| !s.is_empty() && s.chars().all(|c| c.is_ascii_digit());
    let fetched = if is_numeric(&local.catalog_id) {
        endpoints::fetch_album(client, sf, lang, &local.catalog_id)
            .await
            .ok()
    } else if let Some(song_cat_id) = local
        .tracks
        .iter()
        .find_map(|t| is_numeric(&t.catalog_id).then(|| t.catalog_id.clone()))
    {
        endpoints::fetch_song_to_album_page(client, sf, lang, &song_cat_id)
            .await
            .ok()
            .filter(|p| p.resource_kind == "albums" && is_same_album_title(&p.title, &local.title))
    } else {
        None
    };

    if let Some(cat) = fetched {
        merge_catalog_album_metadata(&mut local, &cat);
        if !local.bg_color.is_empty() {
            shared_library_store().update_album_bg_color(id, &local.bg_color);
        }
        shared_library_store().save_detail(LibraryDetailKind::Album, id, lang, local.clone());
    }
    local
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
    fn catalog_album_metadata_keeps_a_changed_cover() {
        let page = |artwork: &str| PageData {
            artwork_url: artwork.into(),
            video_url: format!("{artwork}/video"),
            copyright: artwork.into(),
            ..Default::default()
        };
        let catalog = page("https://is1-ssl.mzstatic.com/image/thumb/catalog.jpg");
        for custom in [
            "file:///tmp/cover.png",
            "https://store-033.blobstore.apple.com/eusa/image?X-Amz-Signature=x",
        ] {
            let mut local = PageData {
                artwork_url: custom.into(),
                ..Default::default()
            };
            merge_catalog_album_metadata(&mut local, &catalog);
            assert_eq!(local.artwork_url, custom);
            assert_eq!(local.video_url, "");
            assert_eq!(local.copyright, catalog.copyright);
        }

        let mut local = page("https://is1-ssl.mzstatic.com/image/thumb/library.jpg");
        merge_catalog_album_metadata(&mut local, &catalog);
        assert_eq!(local.artwork_url, catalog.artwork_url);
        assert_eq!(local.video_url, catalog.video_url);
    }

    #[test]
    fn songs_append_to_an_empty_list() {
        let mut json = QString::from("[]");
        let more = new_songs_json(&[], vec![song("i.1")]).unwrap();
        append_json_array(&mut json, &QString::from(&more));
        assert_eq!(json.to_string(), more);
    }

    #[test]
    fn a_page_of_known_songs_appends_nothing() {
        assert_eq!(new_songs_json(&["i.1".to_owned()], vec![song("i.1")]), None);
    }

    fn album_page(title: &str, artwork_url: &str) -> PageData {
        PageData {
            title: title.into(),
            artwork_url: artwork_url.into(),
            ..Default::default()
        }
    }

    #[test]
    fn uploaded_cover_survives_catalog_metadata() {
        let upload = "https://store-033.blobstore.apple.com/a?X-Amz-Date=20261223T100000Z&X-Amz-Expires=86400";
        let mut catalog = album_page("Eraserhead", "catalog.webp");
        catalog.video_url = "motion.m3u8".into();
        catalog.hero_artwork_url = "hero.webp".into();
        catalog.release_date = "2026-01-01".into();

        let mut local = album_page("Eraserhead", upload);
        merge_catalog_album_metadata(&mut local, &catalog);
        assert_eq!(local.artwork_url, upload);
        assert_eq!(local.video_url, "");
        assert_eq!(local.hero_artwork_url, "");
        assert_eq!(local.release_date, "2026-01-01");

        let mut local = album_page("Eraserhead", "old.webp");
        merge_catalog_album_metadata(&mut local, &catalog);
        assert_eq!(local.artwork_url, "catalog.webp");
        assert_eq!(local.video_url, "motion.m3u8");
    }

    #[test]
    fn catalog_album_matches_only_under_the_same_title() {
        assert!(is_same_album_title("Break! - EP", "break!"));
        assert!(is_same_album_title("Motorway", "Motorway - Single"));
        assert!(!is_same_album_title("Other", "Window Eyes - Single"));
    }
}
