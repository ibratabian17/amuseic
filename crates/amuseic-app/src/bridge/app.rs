use super::qobject;
use super::state::{
    current_locale, detect_system_locale, resolve_startup_locale, search_history_file_path,
    set_shared_locale, settings_file_path, shared_client, shared_controller, shared_runtime,
};
use amuseic_core::i18n::I18nCatalog;
use amuseic_core::router::Route;
use cxx_qt::CxxQtType;
use cxx_qt_lib::QString;
use std::collections::HashMap;
use std::pin::Pin;
use std::sync::Arc;

#[derive(Debug, Default, PartialEq, Eq, serde::Deserialize)]
#[serde(default)]
pub struct MacosMenuState {
    pub has_track: bool,
    pub is_playing: bool,
    pub is_shuffled: bool,
    pub repeat_mode: i32,
    pub autoplay_enabled: bool,
    pub is_muted: bool,
    pub lyrics_open: bool,
    pub queue_open: bool,
    pub miniplayer_open: bool,
    pub track_is_favorited: bool,
    pub has_album: bool,
    pub has_artist: bool,
    pub can_go_back: bool,
    pub can_go_forward: bool,
    pub is_authenticated: bool,
    pub user_display_name: String,
}

fn parse_i18n_vars(vars_json: &QString) -> HashMap<String, String> {
    let raw = vars_json.to_string();
    if raw.trim().is_empty() {
        return HashMap::new();
    }
    let Ok(serde_json::Value::Object(map)) = serde_json::from_str(&raw) else {
        return HashMap::new();
    };
    map.into_iter()
        .map(|(k, v)| {
            let s = match v {
                serde_json::Value::String(s) => s,
                serde_json::Value::Null => String::new(),
                other => other.to_string(),
            };
            (k, s)
        })
        .collect()
}

pub struct AppBridgeRust {
    pub(super) app_title: QString,
    pub(super) is_playing: bool,
    pub(super) is_shuffled: bool,
    pub(super) repeat_mode: i32,
    pub(super) volume: f64,
    pub(super) is_muted: bool,
    pub(super) lyrics_open: bool,
    pub(super) queue_open: bool,
    pub(super) i18n_revision: i32,
    pub(super) active_locale: QString,
    pub(super) themes_revision: i32,
    pub(super) theme_install_busy: bool,
    pub(super) theme_install_status: QString,
    pub(super) theme_install_error: QString,
    pub(super) last_installed_theme_id: QString,
    pub(super) theme_browser_busy: bool,
    pub(super) theme_browser_results_json: QString,
    pub(super) theme_browser_error: QString,
    pub(super) concert_location_busy: bool,
    pub(super) concert_location_results_json: QString,
    pub(super) active_concert_loc_req_id: u64,
    pub(super) update_checking: bool,
    pub(super) update_checked: bool,
    pub(super) update_available: bool,
    pub(super) update_channel: QString,
    pub(super) update_latest_version: QString,
    pub(super) update_published_at: QString,
    pub(super) update_release_notes: QString,
    pub(super) update_release_url: QString,
    pub(super) update_download_url: QString,
    pub(super) update_asset_name: QString,
    pub(super) update_error: QString,
    pub(super) current_app_version: QString,
    pub(super) current_build_channel: QString,
    pub(super) update_can_self_update: bool,
    pub(super) update_installing: bool,
    pub(super) update_install_progress: f64,
    pub(super) update_install_stage: QString,
    pub(super) active_update_req_id: u64,
    pub(super) i18n: I18nCatalog,
}

impl Default for AppBridgeRust {
    fn default() -> Self {
        let initial = resolve_startup_locale();
        let i18n = I18nCatalog::for_locale(&initial)
            .unwrap_or_else(|_| I18nCatalog::en_gb().expect("bundled en-GB.json must load"));
        let active_locale = i18n.locale().to_owned();
        Self {
            app_title: QString::from("AMuseic"),
            is_playing: false,
            is_shuffled: false,
            repeat_mode: 0,
            volume: 0.8,
            is_muted: false,
            lyrics_open: false,
            queue_open: false,
            i18n_revision: 0,
            active_locale: QString::from(&active_locale),
            themes_revision: 0,
            theme_install_busy: false,
            theme_install_status: QString::from(""),
            theme_install_error: QString::from(""),
            last_installed_theme_id: QString::from(""),
            theme_browser_busy: false,
            theme_browser_results_json: QString::from("[]"),
            theme_browser_error: QString::from(""),
            concert_location_busy: false,
            concert_location_results_json: QString::from("[]"),
            active_concert_loc_req_id: 0,
            update_checking: false,
            update_checked: false,
            update_available: false,
            update_channel: QString::from(crate::updater::current_build_channel()),
            update_latest_version: QString::from(""),
            update_published_at: QString::from(""),
            update_release_notes: QString::from(""),
            update_release_url: QString::from(&crate::updater::releases_web_url()),
            update_download_url: QString::from(""),
            update_asset_name: QString::from(""),
            update_error: QString::from(""),
            current_app_version: QString::from(&crate::updater::current_version_display()),
            current_build_channel: QString::from(crate::updater::current_build_channel()),
            update_can_self_update: crate::updater::can_self_update(),
            update_installing: false,
            update_install_progress: 0.0,
            update_install_stage: QString::from(""),
            active_update_req_id: 0,
            i18n,
        }
    }
}

impl qobject::AppBridge {
    pub fn set_app_language(mut self: Pin<&mut Self>, locale_code: &QString) {
        let raw = locale_code.to_string();
        let trimmed = raw.trim();
        let target = if trimmed.is_empty() || trimmed.eq_ignore_ascii_case("auto") {
            detect_system_locale()
        } else {
            trimmed.to_owned()
        };
        if let Ok(catalog) = I18nCatalog::for_locale(&target) {
            let resolved = catalog.locale().to_owned();
            let (sf, _) = current_locale();
            set_shared_locale(&sf, &resolved);
            let (eff_sf, eff_lang) = current_locale();
            let client = Arc::clone(shared_client());
            let ctrl = Arc::clone(shared_controller());
            shared_runtime().block_on(async {
                client.clear_cache().await;
                ctrl.set_locale(&eff_sf, &eff_lang).await;
            });
            self.as_mut().rust_mut().i18n = catalog;
            self.as_mut().set_active_locale(QString::from(&resolved));
            let next_rev = *self.i18n_revision() + 1;
            self.as_mut().set_i18n_revision(next_rev);
        }
    }

    pub fn available_languages_json(&self) -> QString {
        let items: Vec<serde_json::Value> = I18nCatalog::available_locales()
            .iter()
            .map(|(code, label)| serde_json::json!({ "value": code, "label": label }))
            .collect();
        QString::from(&serde_json::to_string(&items).unwrap_or_else(|_| "[]".to_owned()))
    }
    pub fn translate(&self, key: &QString, vars_json: &QString) -> QString {
        let key_str = key.to_string();
        let parsed = parse_i18n_vars(vars_json);
        let pairs: Vec<(&str, &str)> = parsed
            .iter()
            .map(|(k, v)| (k.as_str(), v.as_str()))
            .collect();
        QString::from(&self.i18n.t(&key_str, &pairs))
    }

    pub fn plural(&self, base_key: &QString, count: i32, vars_json: &QString) -> QString {
        let key_str = base_key.to_string();
        let n = count.max(0) as usize;
        let parsed = parse_i18n_vars(vars_json);
        let pairs: Vec<(&str, &str)> = parsed
            .iter()
            .map(|(k, v)| (k.as_str(), v.as_str()))
            .collect();
        QString::from(&self.i18n.plural(&key_str, n, &pairs))
    }

    pub fn resolve_route(&self, path: &QString) -> QString {
        let route = Route::parse(&path.to_string());
        QString::from(&route.canonical_path())
    }

    pub fn restart_app(&self) {
        if let Ok(exe) = std::env::current_exe() {
            let args: Vec<_> = std::env::args_os().skip(1).collect();
            let _ = std::process::Command::new(exe)
                .args(args)
                .env_remove("QT_SCALE_FACTOR")
                .spawn();
        }
        std::process::exit(0);
    }

    pub fn window_chrome_mode(&self) -> QString {
        if let Ok(mode) = std::env::var("AMUSEIC_WINDOW_CHROME_MODE") {
            match mode.trim().to_ascii_lowercase().as_str() {
                "macos" | "windows-expanded" | "linux-csd" | "linux-tiling" | "native" => {
                    return QString::from(mode.trim().to_ascii_lowercase().as_str());
                }
                _ => {}
            }
        }
        #[cfg(target_os = "macos")]
        {
            QString::from("macos")
        }
        #[cfg(not(target_os = "macos"))]
        {
            if std::env::var("AMUSEIC_NATIVE_WINDOW")
                .map(|v| matches!(v.trim().to_ascii_lowercase().as_str(), "1" | "true" | "yes"))
                .unwrap_or(false)
            {
                return QString::from("native");
            }
            #[cfg(target_os = "windows")]
            {
                return QString::from("windows-expanded");
            }
            #[cfg(not(target_os = "windows"))]
            {
                let has_tiling_sock = std::env::var_os("HYPRLAND_INSTANCE_SIGNATURE").is_some()
                    || std::env::var_os("SWAYSOCK").is_some()
                    || std::env::var_os("I3SOCK").is_some();
                let desktop = [
                    "XDG_CURRENT_DESKTOP",
                    "XDG_SESSION_DESKTOP",
                    "DESKTOP_SESSION",
                ]
                .iter()
                .filter_map(|k| std::env::var(k).ok())
                .collect::<Vec<_>>()
                .join(":")
                .to_ascii_lowercase();
                let is_tiling_wm = has_tiling_sock
                    || [
                        "hyprland",
                        "sway",
                        "i3",
                        "bspwm",
                        "dwm",
                        "river",
                        "niri",
                        "awesome",
                        "qtile",
                        "xmonad",
                        "herbstluftwm",
                        "leftwm",
                    ]
                    .iter()
                    .any(|wm| desktop.split(':').any(|part| part.trim() == *wm));
                if is_tiling_wm {
                    return QString::from("linux-tiling");
                }
                return QString::from("linux-csd");
            }
        }
    }

    pub fn configure_window(&self) {
        use cxx_qt::Threading;
        static MENU_THREAD: std::sync::OnceLock<cxx_qt::CxxQtThread<qobject::AppBridge>> =
            std::sync::OnceLock::new();
        static MENU_CB_REGISTERED: std::sync::Once = std::sync::Once::new();

        unsafe extern "C" {
            fn amuseic_set_menu_action_callback(cb: extern "C" fn(*const std::ffi::c_char));
        }

        extern "C" fn on_macos_menu_action(action_id: *const std::ffi::c_char) {
            if action_id.is_null() {
                return;
            }
            let Ok(action) = unsafe { std::ffi::CStr::from_ptr(action_id) }.to_str() else {
                return;
            };
            let action = action.to_owned();
            if let Some(qt_thread) = MENU_THREAD.get() {
                let _ = qt_thread.queue(move |mut qobj| {
                    qobj.as_mut().menu_action(QString::from(&action));
                });
            }
        }

        let _ = MENU_THREAD.set(self.qt_thread());
        super::debug_server::set_navigation_thread(self.qt_thread());
        MENU_CB_REGISTERED.call_once(|| unsafe {
            amuseic_set_menu_action_callback(on_macos_menu_action);
        });
        qobject::amuseic_configure_macos_windows();
    }

    pub fn configure_video_window(&self, aspect_ratio: f64, chrome_visible: bool) {
        qobject::amuseic_configure_video_window(aspect_ratio, chrome_visible);
    }

    pub fn set_keep_awake(&self, enabled: bool) {
        qobject::amuseic_set_keep_awake(enabled);
    }

    pub fn update_macos_menu_state(&self, state_json: &QString) {
        let raw = state_json.to_string();
        let state: MacosMenuState = serde_json::from_str(&raw).unwrap_or_default();
        let display_name = QString::from(&state.user_display_name);
        qobject::amuseic_update_macos_menu_state(
            state.has_track,
            state.is_playing,
            state.is_shuffled,
            state.repeat_mode,
            state.autoplay_enabled,
            state.is_muted,
            state.lyrics_open,
            state.queue_open,
            state.miniplayer_open,
            state.track_is_favorited,
            state.has_album,
            state.has_artist,
            state.can_go_back,
            state.can_go_forward,
            state.is_authenticated,
            &display_name,
        );
    }

    pub fn load_settings_json(&self) -> QString {
        let Some(path) = settings_file_path() else {
            return QString::from("");
        };
        if !path.exists() {
            return QString::from("");
        }
        let settings = crate::settings::AppSettings::load_from_path(&path);
        let json = serde_json::to_string(&settings).unwrap_or_default();
        QString::from(&json)
    }

    pub fn save_settings_json(&self, json: &QString) {
        let Some(path) = settings_file_path() else {
            return;
        };
        let settings = crate::settings::AppSettings::load_from_json_str(&json.to_string());
        let _ = settings.save_to_path(&path);
    }

    pub fn load_search_history_json(&self) -> QString {
        let Some(path) = search_history_file_path() else {
            return QString::from("[]");
        };
        match std::fs::read_to_string(&path) {
            Ok(content) => QString::from(&content),
            Err(_) => QString::from("[]"),
        }
    }

    pub fn save_search_history_json(&self, json: &QString) {
        let Some(path) = search_history_file_path() else {
            return;
        };
        let _ = crate::external_lyrics::atomic_write(&path, json.to_string().as_bytes());
    }

    pub fn clear_cache(&self) {
        unsafe extern "C" {
            fn amuseic_clear_image_cache();
        }
        unsafe {
            amuseic_clear_image_cache();
        }
        crate::animated_artwork_cache::clear_cache();
    }

    pub fn cached_video_url(&self, url: &QString) -> QString {
        let raw = url.to_string();
        QString::from(&crate::animated_artwork_cache::cached_url(
            &raw,
            shared_runtime().handle(),
        ))
    }

    pub fn library_sync_state(&self) -> QString {
        QString::from(super::library_sync::library_sync_state())
    }

    pub fn toggle_play(self: Pin<&mut Self>) {
        let next = !*self.is_playing();
        self.set_is_playing(next);
    }

    pub fn toggle_shuffle(self: Pin<&mut Self>) {
        let next = !*self.is_shuffled();
        self.set_is_shuffled(next);
    }

    pub fn cycle_repeat(self: Pin<&mut Self>) {
        let next = (*self.repeat_mode() + 1) % 3;
        self.set_repeat_mode(next);
    }

    pub fn toggle_mute(self: Pin<&mut Self>) {
        let next = !*self.is_muted();
        self.set_is_muted(next);
    }

    pub fn list_themes_json(&self) -> QString {
        QString::from(&crate::theme_manager::list_themes_json())
    }

    pub fn load_theme_json(&self, theme_id: &QString, config_overrides_json: &QString) -> QString {
        QString::from(&crate::theme_manager::load_theme_json(
            &theme_id.to_string(),
            &config_overrides_json.to_string(),
        ))
    }

    pub fn reload_themes(mut self: Pin<&mut Self>) {
        crate::theme_manager::clear_qml_cache();
        let next = *self.themes_revision() + 1;
        self.as_mut().set_themes_revision(next);
    }

    pub fn open_themes_folder(&self) {
        crate::theme_manager::open_themes_folder();
    }

    pub fn themes_dir_path(&self) -> QString {
        let p = crate::theme_manager::themes_dir_path()
            .map(|d| d.to_string_lossy().to_string())
            .unwrap_or_default();
        QString::from(&p)
    }

    pub fn install_github_theme(mut self: Pin<&mut Self>, repo_spec: &QString) {
        use cxx_qt::Threading;
        if *self.theme_install_busy() {
            return;
        }
        let spec = repo_spec.to_string();
        self.as_mut().set_theme_install_busy(true);
        self.as_mut().set_theme_install_error(QString::from(""));
        self.as_mut()
            .set_theme_install_status(QString::from("Downloading theme from GitHub..."));
        let qt_thread = self.qt_thread();
        shared_runtime().spawn(async move {
            let res = crate::theme_manager::install_github_theme(&spec).await;
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut().set_theme_install_busy(false);
                match res {
                    Ok(theme_id) => {
                        crate::theme_manager::clear_qml_cache();
                        qobj.as_mut().set_theme_install_error(QString::from(""));
                        qobj.as_mut()
                            .set_theme_install_status(QString::from(&format!(
                                "Installed {theme_id}"
                            )));
                        qobj.as_mut()
                            .set_last_installed_theme_id(QString::from(&theme_id));
                        let next = *qobj.themes_revision() + 1;
                        qobj.as_mut().set_themes_revision(next);
                    }
                    Err(err) => {
                        qobj.as_mut().set_theme_install_status(QString::from(""));
                        qobj.as_mut().set_theme_install_error(QString::from(&err));
                    }
                }
            });
        });
    }

    pub fn search_github_themes(mut self: Pin<&mut Self>, query: &QString, sort: &QString) {
        use cxx_qt::Threading;
        if *self.theme_browser_busy() {
            return;
        }
        let q = query.to_string();
        let s = sort.to_string();
        self.as_mut().set_theme_browser_busy(true);
        self.as_mut().set_theme_browser_error(QString::from(""));
        let qt_thread = self.qt_thread();
        shared_runtime().spawn(async move {
            let res = crate::theme_manager::search_github_themes(&q, &s).await;
            let _ = qt_thread.queue(move |mut qobj| {
                qobj.as_mut().set_theme_browser_busy(false);
                match res {
                    Ok(json) => {
                        qobj.as_mut().set_theme_browser_error(QString::from(""));
                        qobj.as_mut()
                            .set_theme_browser_results_json(QString::from(&json));
                    }
                    Err(err) => {
                        qobj.as_mut().set_theme_browser_error(QString::from(&err));
                    }
                }
            });
        });
    }

    pub fn delete_user_theme(mut self: Pin<&mut Self>, theme_id: &QString) -> bool {
        let ok = crate::theme_manager::delete_user_theme(&theme_id.to_string());
        if ok {
            crate::theme_manager::clear_qml_cache();
            let next = *self.themes_revision() + 1;
            self.as_mut().set_themes_revision(next);
        }
        ok
    }

    pub fn read_theme_css(&self, theme_id: &QString) -> QString {
        QString::from(&crate::theme_manager::read_theme_css(&theme_id.to_string()))
    }

    pub fn save_theme_css(mut self: Pin<&mut Self>, theme_id: &QString, css: &QString) -> bool {
        let ok = crate::theme_manager::save_theme_css(&theme_id.to_string(), &css.to_string());
        if ok {
            crate::theme_manager::clear_qml_cache();
            let next = *self.themes_revision() + 1;
            self.as_mut().set_themes_revision(next);
        }
        ok
    }

    pub fn create_theme_from_css(
        mut self: Pin<&mut Self>,
        name: &QString,
        css: &QString,
    ) -> QString {
        let slug = crate::theme_manager::create_theme_from_css(&name.to_string(), &css.to_string());
        if !slug.is_empty() {
            crate::theme_manager::clear_qml_cache();
            let next = *self.themes_revision() + 1;
            self.as_mut().set_themes_revision(next);
        }
        QString::from(&slug)
    }

    pub fn add_concert_to_calendar(
        &self,
        title: &QString,
        venue: &QString,
        address: &QString,
        start_iso: &QString,
        share_url: &QString,
    ) -> bool {
        let summary = title.to_string().trim().to_owned();
        let raw_start = start_iso.to_string().trim().to_owned();
        if summary.is_empty() || raw_start.is_empty() {
            return false;
        }
        let escape_ics = |s: &str| -> String {
            s.replace('\\', "\\\\")
                .replace('\n', "\\n")
                .replace('\r', "")
                .replace(',', "\\,")
                .replace(';', "\\;")
        };
        let digits: String = raw_start.chars().filter(|c| c.is_ascii_digit()).collect();
        let (dtstart, dtend) = if digits.len() >= 14 {
            let start_str = format!("{}T{}Z", &digits[..8], &digits[8..14]);
            let hour: u32 = digits[8..10].parse().unwrap_or(20);
            let end_hour = (hour + 2).min(23);
            let end_str = format!("{}T{:02}{}Z", &digits[..8], end_hour, &digits[10..14]);
            (start_str, end_str)
        } else if digits.len() >= 8 {
            let d = &digits[..8];
            (format!("{d}T190000Z"), format!("{d}T210000Z"))
        } else {
            return false;
        };
        let venue_s = venue.to_string().trim().to_owned();
        let addr_s = address.to_string().trim().to_owned();
        let location = match (venue_s.is_empty(), addr_s.is_empty()) {
            (false, false) => format!("{venue_s}, {addr_s}"),
            (false, true) => venue_s,
            (true, false) => addr_s,
            (true, true) => String::new(),
        };
        let url_s = share_url.to_string().trim().to_owned();
        let ts = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_secs())
            .unwrap_or(0);
        let mut ics = String::from(
            "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//AMuseic//Concert Calendar//EN\r\nBEGIN:VEVENT\r\n",
        );
        ics.push_str(&format!("UID:amuseic-concert-{ts}@amuseic.local\r\n"));
        ics.push_str(&format!("DTSTART:{dtstart}\r\n"));
        ics.push_str(&format!("DTEND:{dtend}\r\n"));
        ics.push_str(&format!("SUMMARY:{}\r\n", escape_ics(&summary)));
        if !location.is_empty() {
            ics.push_str(&format!("LOCATION:{}\r\n", escape_ics(&location)));
        }
        if !url_s.is_empty() {
            ics.push_str(&format!("URL:{url_s}\r\n"));
            ics.push_str(&format!("DESCRIPTION:{}\r\n", escape_ics(&url_s)));
        }
        ics.push_str("END:VEVENT\r\nEND:VCALENDAR\r\n");

        let path = std::env::temp_dir().join(format!("amuseic-concert-{ts}.ics"));
        if std::fs::write(&path, ics.as_bytes()).is_err() {
            return false;
        }
        #[cfg(target_os = "macos")]
        let res = std::process::Command::new("open").arg(&path).spawn();
        #[cfg(target_os = "windows")]
        let res = std::process::Command::new("cmd")
            .args(["/C", "start", ""])
            .arg(&path)
            .spawn();
        #[cfg(all(unix, not(target_os = "macos")))]
        let res = std::process::Command::new("xdg-open").arg(&path).spawn();
        res.is_ok()
    }

    pub fn load_concert_recent_locations_json(&self) -> QString {
        let Some(dir) = super::state::settings_dir_path() else {
            return QString::from("[]");
        };
        let path = dir.join("concert_locations.json");
        match std::fs::read_to_string(&path) {
            Ok(content) if !content.trim().is_empty() => QString::from(&content),
            _ => QString::from("[]"),
        }
    }

    pub fn save_concert_recent_locations_json(&self, json: &QString) {
        let Some(dir) = super::state::settings_dir_path() else {
            return;
        };
        let path = dir.join("concert_locations.json");
        let _ = crate::external_lyrics::atomic_write(&path, json.to_string().as_bytes());
    }

    pub fn search_concert_locations(mut self: Pin<&mut Self>, query: &QString) {
        use cxx_qt::Threading;
        let q = query.to_string().trim().to_owned();
        let req_id = self.active_concert_loc_req_id.wrapping_add(1);
        self.as_mut().rust_mut().active_concert_loc_req_id = req_id;
        if q.len() < 2 {
            self.as_mut().set_concert_location_busy(false);
            self.as_mut()
                .set_concert_location_results_json(QString::from("[]"));
            return;
        }
        self.as_mut().set_concert_location_busy(true);
        let qt_thread = self.qt_thread();
        let http = shared_client().http().clone();
        let (_, lang) = current_locale();
        shared_runtime().spawn(async move {
            let mut results: Vec<serde_json::Value> = Vec::new();
            let url = "https://nominatim.openstreetmap.org/search";
            let resp = http
                .get(url)
                .header("User-Agent", "AMuseic/1.0 (Apple Music Desktop Client)")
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
                let mut seen = std::collections::HashSet::new();
                for item in arr {
                    let lat = item
                        .get("lat")
                        .and_then(|v| v.as_str())
                        .and_then(|s| s.parse::<f64>().ok());
                    let lon = item
                        .get("lon")
                        .and_then(|v| v.as_str())
                        .and_then(|s| s.parse::<f64>().ok());
                    let (Some(lat), Some(lon)) = (lat, lon) else {
                        continue;
                    };
                    let geohash = encode_geohash(lat, lon, 4);
                    let addr = item.get("address");
                    let name = addr
                        .and_then(|a| {
                            a.get("city")
                                .or_else(|| a.get("town"))
                                .or_else(|| a.get("municipality"))
                                .or_else(|| a.get("county"))
                                .or_else(|| a.get("state"))
                        })
                        .and_then(|v| v.as_str())
                        .or_else(|| item.get("name").and_then(|v| v.as_str()))
                        .unwrap_or("")
                        .trim()
                        .to_owned();
                    if name.is_empty() {
                        continue;
                    }
                    let state = addr
                        .and_then(|a| a.get("state").or_else(|| a.get("region")))
                        .and_then(|v| v.as_str())
                        .unwrap_or("")
                        .trim();
                    let country = addr
                        .and_then(|a| a.get("country"))
                        .and_then(|v| v.as_str())
                        .unwrap_or("")
                        .trim();
                    let subtitle = match (
                        !state.is_empty() && state != name,
                        !country.is_empty() && country != name,
                    ) {
                        (true, true) => format!("{state}, {country}"),
                        (true, false) => state.to_owned(),
                        (false, true) => country.to_owned(),
                        (false, false) => String::new(),
                    };
                    let dedup_key = format!("{}|{}", name.to_lowercase(), geohash);
                    if seen.insert(dedup_key) {
                        results.push(serde_json::json!({
                            "name": name,
                            "subtitle": subtitle,
                            "geohash": geohash,
                        }));
                    }
                }
            }
            let json = serde_json::to_string(&results).unwrap_or_else(|_| "[]".into());
            let _ = qt_thread.queue(move |mut qobj| {
                if qobj.as_ref().active_concert_loc_req_id != req_id {
                    return;
                }
                qobj.as_mut()
                    .set_concert_location_results_json(QString::from(&json));
                qobj.as_mut().set_concert_location_busy(false);
            });
        });
    }

    pub fn hash_restrictions_pin(&self, pin: &QString) -> QString {
        let raw = pin.to_string();
        let trimmed = raw.trim();
        if trimmed.is_empty() {
            return QString::default();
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
        QString::from(&format!("v1:{h1:016x}{h2:016x}"))
    }

    pub fn verify_restrictions_pin(&self, pin: &QString, stored_hash: &QString) -> bool {
        let expected = stored_hash.to_string();
        if expected.trim().is_empty() {
            return true;
        }
        let actual = self.hash_restrictions_pin(pin).to_string();
        if actual.len() != expected.len() {
            return false;
        }
        let mut diff = 0u8;
        for (a, b) in actual.bytes().zip(expected.bytes()) {
            diff |= a ^ b;
        }
        diff == 0
    }

    pub fn open_external_url(&self, url: &QString) {
        let u = url.to_string().trim().to_owned();
        if !(u.starts_with("https://")
            || u.starts_with("http://")
            || u.starts_with("itmss://")
            || u.starts_with("music://"))
        {
            return;
        }
        #[cfg(target_os = "macos")]
        let _ = std::process::Command::new("open").arg(&u).spawn();
        #[cfg(target_os = "windows")]
        let _ = std::process::Command::new("cmd")
            .args(["/C", "start", "", &u])
            .spawn();
        #[cfg(all(unix, not(target_os = "macos")))]
        let _ = std::process::Command::new("xdg-open").arg(&u).spawn();
    }

    pub fn check_for_updates(mut self: Pin<&mut Self>, channel: &QString) {
        use cxx_qt::Threading;
        let parsed_channel = crate::updater::UpdateChannel::from_str_lossy(&channel.to_string());
        let req_id = self.active_update_req_id.wrapping_add(1);
        self.as_mut().rust_mut().active_update_req_id = req_id;
        self.as_mut().set_update_checking(true);
        self.as_mut().set_update_error(QString::from(""));
        self.as_mut()
            .set_update_channel(QString::from(parsed_channel.as_str()));
        let qt_thread = self.qt_thread();
        let http = shared_client().http().clone();
        shared_runtime().spawn(async move {
            let res = crate::updater::check_for_updates(&http, parsed_channel).await;
            let _ = qt_thread.queue(move |mut qobj| {
                if qobj.as_ref().active_update_req_id != req_id {
                    return;
                }
                qobj.as_mut().set_update_checking(false);
                qobj.as_mut().set_update_checked(true);
                match res {
                    Ok(info) => {
                        qobj.as_mut().set_update_error(QString::from(""));
                        qobj.as_mut().set_update_available(info.update_available);
                        qobj.as_mut()
                            .set_update_channel(QString::from(&info.channel));
                        qobj.as_mut()
                            .set_update_latest_version(QString::from(&info.latest_version));
                        qobj.as_mut()
                            .set_update_published_at(QString::from(&info.published_at));
                        qobj.as_mut()
                            .set_update_release_notes(QString::from(&info.release_notes));
                        qobj.as_mut()
                            .set_update_release_url(QString::from(&info.release_url));
                        qobj.as_mut()
                            .set_update_download_url(QString::from(&info.download_url));
                        qobj.as_mut()
                            .set_update_asset_name(QString::from(&info.asset_name));
                        qobj.as_mut().set_update_can_self_update(
                            crate::updater::can_self_update_for_url(&info.download_url),
                        );
                    }
                    Err(err) => {
                        qobj.as_mut().set_update_available(false);
                        qobj.as_mut().set_update_error(QString::from(&err));
                    }
                }
            });
        });
    }

    pub fn install_available_update(mut self: Pin<&mut Self>) {
        use cxx_qt::Threading;
        if *self.update_installing() || *self.update_checking() {
            return;
        }
        let dl_url = self.update_download_url().to_string();
        if dl_url.trim().is_empty() || !crate::updater::can_self_update_for_url(&dl_url) {
            return;
        }
        self.as_mut().set_update_installing(true);
        self.as_mut().set_update_error(QString::from(""));
        self.as_mut().set_update_install_progress(-1.0);
        self.as_mut()
            .set_update_install_stage(QString::from("downloading"));
        let qt_thread = self.qt_thread();
        let progress_thread = qt_thread.clone();
        let http = shared_client().http().clone();
        shared_runtime().spawn(async move {
            let res = crate::updater::install_update(&http, &dl_url, move |prog| {
                let (stage, ratio) = match prog {
                    crate::updater::InstallProgress::Downloading { downloaded, total } => {
                        let r = total
                            .filter(|t| *t > 0)
                            .map(|t| (downloaded as f64 / t as f64).clamp(0.0, 1.0))
                            .unwrap_or(-1.0);
                        ("downloading", r)
                    }
                    crate::updater::InstallProgress::Extracting => ("extracting", 1.0),
                    crate::updater::InstallProgress::Installing => ("installing", 1.0),
                };
                let _ = progress_thread.queue(move |mut qobj| {
                    qobj.as_mut().set_update_install_stage(QString::from(stage));
                    qobj.as_mut().set_update_install_progress(ratio);
                });
            })
            .await;
            let _ = qt_thread.queue(move |mut qobj| match res {
                Ok(crate::updater::InstallOutcome::ExitAndRelaunch) => {
                    std::process::exit(0);
                }
                Ok(crate::updater::InstallOutcome::HandedOffToInstaller) => {
                    qobj.as_mut().set_update_installing(false);
                    qobj.as_mut().set_update_install_stage(QString::from(""));
                    qobj.as_mut().set_update_install_progress(0.0);
                }
                Err(err) => {
                    qobj.as_mut().set_update_installing(false);
                    qobj.as_mut().set_update_install_stage(QString::from(""));
                    qobj.as_mut().set_update_install_progress(0.0);
                    qobj.as_mut().set_update_error(QString::from(&err));
                }
            });
        });
    }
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

#[cfg(test)]
mod tests {
    use super::parse_i18n_vars;
    use cxx_qt_lib::QString;

    #[test]
    fn parses_string_and_numeric_vars() {
        let vars = parse_i18n_vars(&QString::from(r#"{"discNumber":2,"name":"Sun Ra"}"#));
        assert_eq!(vars.get("discNumber").map(String::as_str), Some("2"));
        assert_eq!(vars.get("name").map(String::as_str), Some("Sun Ra"));
    }

    #[test]
    fn empty_vars_yield_empty_map() {
        assert!(parse_i18n_vars(&QString::from("")).is_empty());
        assert!(parse_i18n_vars(&QString::from("not json")).is_empty());
    }
}
