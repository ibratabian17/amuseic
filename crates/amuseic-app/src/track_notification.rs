use crate::artwork_color::{fetch_artwork_bytes, resolve_artwork_url};
use crate::bridge::qobject::PlayerBridge;
use crate::bridge::state::{log_error, shared_runtime};
use amuseic_engine::auth::resolve_local_file_path;
use amuseic_engine::platform::platform as app_platform;
use amuseic_musickit::controller::PlaybackSnapshot;
use cxx_qt::CxxQtThread;
use cxx_qt_lib::QString;
use std::ffi::{CString, c_char};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Mutex, PoisonError};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

const COVER_SIZE: i32 = 512;
const COVER_TIMEOUT: Duration = Duration::from_secs(4);
const COVER_KEPT_FOR: Duration = Duration::from_secs(60);

unsafe extern "C" {
    fn amuseic_app_is_active() -> bool;
    fn amuseic_save_png_thumbnail(
        data: *const u8,
        len: usize,
        max_size: i32,
        path: *const c_char,
    ) -> bool;
}

static ENABLED: AtomicBool = AtomicBool::new(false);
static LAST_STARTED: Mutex<TrackStarts> = Mutex::new(TrackStarts { last: None });

/// Live radio keeps one id across songs, so the title is part of the identity.
struct TrackStarts {
    last: Option<(String, String)>,
}

impl TrackStarts {
    /// Returns true once per song, on the first observation where it is playing.
    fn observe(&mut self, is_playing: bool, id: &str, title: &str) -> bool {
        if !is_playing || title.is_empty() {
            return false;
        }
        let started = self
            .last
            .as_ref()
            .is_none_or(|(last_id, last_title)| last_id != id || last_title != title);
        if started {
            self.last = Some((id.to_owned(), title.to_owned()));
        }
        started
    }
}

/// Turning this on may show the system permission prompt.
pub fn set_enabled(enabled: bool) {
    ENABLED.store(enabled, Ordering::Relaxed);
    if enabled {
        report(platform::prepare());
    }
}

/// Call on the Qt thread for every player snapshot, also while notifications are off.
pub fn on_snapshot(snap: &PlaybackSnapshot, qt_thread: &CxxQtThread<PlayerBridge>) {
    let started = LAST_STARTED
        .lock()
        .unwrap_or_else(PoisonError::into_inner)
        .observe(snap.is_playing, &snap.track_id, &snap.track_title);
    if !started || !should_show() {
        return;
    }
    let id = QString::from(&snap.track_id);
    let title = snap.track_title.clone();
    let body = snap.track_subtitle.clone();
    let artwork_url = snap.track_artwork_url.clone();
    let qt_thread = qt_thread.clone();
    shared_runtime().spawn(async move {
        let cover = tokio::time::timeout(COVER_TIMEOUT, load_cover(&artwork_url))
            .await
            .unwrap_or_else(|_| Err("cover took too long to load".into()))
            .map_err(|err| log_error("notifications", &err))
            .ok()
            .flatten();
        let _ = qt_thread.queue(move |player| {
            // The song or the focus may have changed while the cover loaded.
            let still_current =
                *player.track_id() == id && *player.track_title() == QString::from(&title);
            if still_current && should_show() {
                report(platform::show(&title, &body, cover.as_deref()));
            }
        });
    });
}

fn should_show() -> bool {
    ENABLED.load(Ordering::Relaxed) && !unsafe { amuseic_app_is_active() }
}

/// Returns the path of a local PNG, or `None` when the song has no artwork.
async fn load_cover(artwork_url: &str) -> Result<Option<PathBuf>, String> {
    let url = resolve_artwork_url(artwork_url, COVER_SIZE as u32);
    if url.is_empty() {
        return Ok(None);
    }
    let bytes = if url.starts_with("file://") {
        tokio::fs::read(resolve_local_file_path(&url))
            .await
            .map_err(|err| format!("could not read cover: {err}"))?
    } else {
        fetch_artwork_bytes(&url)
            .await
            .ok_or("could not download cover")?
    };
    let dir = app_platform().cache_dir.join("notification-cover");
    tokio::task::spawn_blocking(move || save_cover(&bytes, &dir))
        .await
        .map_err(|err| err.to_string())?
        .map(Some)
}

/// Each cover gets a new name because notification centers cache images by path.
fn save_cover(bytes: &[u8], dir: &Path) -> Result<PathBuf, String> {
    let io_error = |err: std::io::Error| format!("could not store cover: {err}");
    std::fs::create_dir_all(dir).map_err(io_error)?;
    remove_old_covers(dir).map_err(io_error)?;
    let stamp = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_err(|err| err.to_string())?
        .as_nanos();
    let path = dir.join(format!("{stamp}.png"));
    let c_path = path_to_cstring(&path)?;
    let saved = unsafe {
        amuseic_save_png_thumbnail(bytes.as_ptr(), bytes.len(), COVER_SIZE, c_path.as_ptr())
    };
    saved
        .then_some(path)
        .ok_or_else(|| "could not convert cover".into())
}

/// Recent covers stay: skipping quickly can overlap with another cover still being shown.
fn remove_old_covers(dir: &Path) -> std::io::Result<()> {
    for entry in std::fs::read_dir(dir)? {
        let path = entry?.path();
        let modified = std::fs::metadata(&path)?.modified()?;
        if modified.elapsed().is_ok_and(|age| age > COVER_KEPT_FOR) {
            std::fs::remove_file(&path)?;
        }
    }
    Ok(())
}

fn path_to_cstring(path: &Path) -> Result<CString, String> {
    let utf8 = path.to_str().ok_or("cover path is not UTF-8")?;
    CString::new(utf8).map_err(|err| err.to_string())
}

fn report(result: Result<(), String>) {
    if let Err(err) = result {
        log_error("notifications", &err);
    }
}

#[cfg(not(target_os = "windows"))]
mod platform {
    use super::path_to_cstring;
    use std::ffi::{CString, c_char};
    use std::path::Path;
    use std::ptr;

    unsafe extern "C" {
        #[cfg(target_os = "macos")]
        fn amuseic_request_notification_permission();
        fn amuseic_show_track_notification(
            title: *const c_char,
            body: *const c_char,
            cover_path: *const c_char,
        );
    }

    pub fn prepare() -> Result<(), String> {
        #[cfg(target_os = "macos")]
        unsafe {
            amuseic_request_notification_permission();
        }
        Ok(())
    }

    pub fn show(title: &str, body: &str, cover: Option<&Path>) -> Result<(), String> {
        let title = CString::new(title).map_err(|err| err.to_string())?;
        let body = CString::new(body).map_err(|err| err.to_string())?;
        let cover = cover.map(path_to_cstring).transpose()?;
        let cover_ptr = cover.as_ref().map_or(ptr::null(), |path| path.as_ptr());
        unsafe { amuseic_show_track_notification(title.as_ptr(), body.as_ptr(), cover_ptr) };
        Ok(())
    }
}

#[cfg(target_os = "windows")]
mod platform {
    use std::path::Path;
    use url::Url;
    use windows::Data::Xml::Dom::XmlDocument;
    use windows::UI::Notifications::{ToastNotification, ToastNotificationManager};
    use windows::Win32::System::Registry::{HKEY_CURRENT_USER, REG_SZ, RegSetKeyValueW};
    use windows::core::{HSTRING, h, w};

    // Must match the AppUserModelID set in platform_window.cpp.
    const APP_ID: &HSTRING = h!("com.amuseic.app");
    const TOAST_XML: &HSTRING = h!(
        "<toast><visual><binding template=\"ToastGeneric\"><text/><text/></binding></visual><audio silent=\"true\"/></toast>"
    );

    /// Gives the app id a readable name; an unpackaged app has none in its toasts.
    pub fn prepare() -> Result<(), String> {
        let name: Vec<u16> = "AMuseic\0".encode_utf16().collect();
        unsafe {
            RegSetKeyValueW(
                HKEY_CURRENT_USER,
                w!("Software\\Classes\\AppUserModelId\\com.amuseic.app"),
                w!("DisplayName"),
                REG_SZ.0,
                Some(name.as_ptr().cast()),
                std::mem::size_of_val(name.as_slice()) as u32,
            )
        }
        .ok()
        .map_err(|err| format!("could not register for notifications: {err}"))
    }

    pub fn show(title: &str, body: &str, cover: Option<&Path>) -> Result<(), String> {
        let cover = cover
            .map(|path| {
                Url::from_file_path(path)
                    .map_err(|()| format!("cover path is not absolute: {}", path.display()))
            })
            .transpose()?;
        show_toast(title, body, cover.as_ref())
            .map_err(|err| format!("could not show notification: {err}"))
    }

    fn show_toast(title: &str, body: &str, cover: Option<&Url>) -> windows::core::Result<()> {
        let xml = XmlDocument::new()?;
        xml.LoadXml(TOAST_XML)?;
        let lines = xml.GetElementsByTagName(h!("text"))?;
        lines.Item(0)?.SetInnerText(&HSTRING::from(title))?;
        lines.Item(1)?.SetInnerText(&HSTRING::from(body))?;
        if let Some(cover) = cover {
            let image = xml.CreateElement(h!("image"))?;
            image.SetAttribute(h!("placement"), h!("appLogoOverride"))?;
            image.SetAttribute(h!("src"), &HSTRING::from(cover.as_str()))?;
            lines.Item(0)?.ParentNode()?.AppendChild(&image)?;
        }
        let toast = ToastNotification::CreateToastNotification(&xml)?;
        // A toast with the same tag replaces the previous one.
        toast.SetTag(h!("track"))?;
        ToastNotificationManager::CreateToastNotifierWithId(APP_ID)?.Show(&toast)
    }
}

#[cfg(test)]
mod tests {
    use super::{COVER_KEPT_FOR, TrackStarts, save_cover};
    use std::time::SystemTime;

    #[test]
    fn restored_song_counts_only_once_it_plays() {
        let mut starts = TrackStarts { last: None };
        assert!(!starts.observe(false, "1", "One"));
        assert!(starts.observe(true, "1", "One"));
    }

    #[test]
    fn resuming_the_same_song_is_not_a_new_start() {
        let mut starts = TrackStarts { last: None };
        assert!(starts.observe(true, "1", "One"));
        assert!(!starts.observe(false, "1", "One"));
        assert!(!starts.observe(true, "1", "One"));
        assert!(starts.observe(true, "2", "Two"));
    }

    #[test]
    fn live_radio_song_change_counts_under_one_station_id() {
        let mut starts = TrackStarts { last: None };
        assert!(starts.observe(true, "ra.1", "One"));
        assert!(starts.observe(true, "ra.1", "Two"));
    }

    #[test]
    fn saving_a_cover_writes_a_png_and_removes_only_old_ones() {
        let tmp = tempfile::tempdir().unwrap();
        let ppm = b"P6 2 1 255\n\xff\x00\x00\x00\xff\x00";
        let old = save_cover(ppm, tmp.path()).unwrap();
        let recent = save_cover(ppm, tmp.path()).unwrap();
        std::fs::File::options()
            .write(true)
            .open(&old)
            .unwrap()
            .set_modified(SystemTime::now() - COVER_KEPT_FOR * 2)
            .unwrap();
        let newest = save_cover(ppm, tmp.path()).unwrap();
        assert!(!old.exists());
        assert!(recent.exists());
        assert!(
            std::fs::read(newest)
                .unwrap()
                .starts_with(b"\x89PNG\r\n\x1a\n")
        );
    }

    #[test]
    fn unreadable_cover_is_an_error() {
        let tmp = tempfile::tempdir().unwrap();
        assert!(save_cover(b"not an image", &tmp.path().join("covers")).is_err());
    }

    #[test]
    fn song_waits_for_its_title() {
        let mut starts = TrackStarts { last: None };
        assert!(!starts.observe(true, "1", ""));
        assert!(starts.observe(true, "1", "One"));
    }
}
