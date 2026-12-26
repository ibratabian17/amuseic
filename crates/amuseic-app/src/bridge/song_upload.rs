use super::library_sync::spawn_library_sync_after_change;
use super::qobject;
use super::state::{log_error, log_info, shared_hls_backend, shared_runtime};
use amuseic_playback::{SongFileError, read_song_file};
use cxx_qt::Threading;
use cxx_qt_lib::QString;
use serde_json::json;
use std::path::Path;
use std::pin::Pin;

const UNSUPPORTED: &str = "Amuseic.SongUpload.Unsupported";
const TOO_LARGE: &str = "Amuseic.SongUpload.TooLarge";
const UNREADABLE: &str = "Amuseic.SongUpload.Unreadable";
const FAILED: &str = "Amuseic.SongUpload.Failed";
const COVER_FAILED: &str = "Amuseic.SongUpload.CoverFailed";

impl qobject::AuthBridge {
    /// Uploads local songs to the cloud library, one at a time. `urls_json` is an array of
    /// file addresses. `song_upload_total` is 0 again once all are finished, and
    /// `song_upload_errors` then lists the files that went wrong, as `{file, key}` with the
    /// string key of the reason.
    pub fn upload_songs(mut self: Pin<&mut Self>, urls_json: &QString) {
        if self.song_upload_total > 0 {
            return;
        }
        let urls = match serde_json::from_str::<Vec<String>>(&urls_json.to_string()) {
            Ok(urls) => urls,
            Err(err) => {
                log_error(
                    "library",
                    &format!("Invalid list of songs to upload: {err}"),
                );
                return;
            }
        };
        let Ok(total) = i32::try_from(urls.len()) else {
            return;
        };
        if total == 0 {
            return;
        }
        self.as_mut().set_song_upload_errors(QString::default());
        self.as_mut().set_song_upload_current(1);
        self.as_mut().set_song_upload_total(total);
        let qt_thread = self.qt_thread();
        let account = signed_in_account();
        shared_runtime().spawn_blocking(move || {
            let mut errors = Vec::new();
            let mut uploaded = false;
            for (current, url) in (1..).zip(&urls) {
                // The rest must not end up in the library of the next account.
                if signed_in_account() != account {
                    break;
                }
                let _ = qt_thread.queue(move |qobj| qobj.set_song_upload_current(current));
                let path = super::auth::resolve_local_file_path(url);
                let result = upload(&path, account.as_deref());
                uploaded |= matches!(result, Ok(()) | Err(COVER_FAILED));
                if let Err(key) = result {
                    let file = path.file_name().unwrap_or(path.as_os_str());
                    errors.push(json!({ "file": file.to_string_lossy(), "key": key }));
                }
            }
            let same_account = signed_in_account() == account;
            if uploaded && same_account {
                spawn_library_sync_after_change();
            }
            let _ = qt_thread.queue(move |mut qobj| {
                if !errors.is_empty() && same_account {
                    let errors = serde_json::Value::from(errors).to_string();
                    qobj.as_mut().set_song_upload_errors(QString::from(&errors));
                }
                qobj.as_mut().set_song_upload_total(0);
            });
        });
    }
}

fn signed_in_account() -> Option<String> {
    let (id, _) = shared_hls_backend().apple_store().account_summary()?;
    Some(id)
}

/// Uploads one file, or returns the string key of what to tell the user.
fn upload(path: &Path, account_id: Option<&str>) -> Result<(), &'static str> {
    let fail = |key, err: &dyn std::fmt::Display| {
        log_error("library", &format!("Upload of {}: {err}", path.display()));
        key
    };
    let song = read_song_file(path).map_err(|err| {
        let key = match err {
            SongFileError::Unsupported => UNSUPPORTED,
            SongFileError::TooLarge => TOO_LARGE,
            SongFileError::Unreadable(_) => UNREADABLE,
        };
        fail(key, &err)
    })?;
    let store = shared_hls_backend().apple_store();
    let cloud_id = store
        .upload_song(&song.upload, account_id)
        .map_err(|err| fail(FAILED, &err))?;
    log_info("library", &format!("Uploaded a song as {cloud_id}"));
    if let Some(cover) = &song.cover
        && signed_in_account().as_deref() == account_id
    {
        store
            .upload_song_artwork(&[cloud_id], cover)
            .map_err(|err| fail(COVER_FAILED, &err))?;
    }
    Ok(())
}
