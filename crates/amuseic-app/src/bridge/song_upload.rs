use super::library_sync::spawn_library_sync_after_change;
use super::qobject;
use super::state::{log_error, shared_runtime};
use amuseic_engine::song_upload::{COVER_FAILED, upload_account, upload_song_file};
use amuseic_playback::find_song_files;
use cxx_qt::Threading;
use cxx_qt_lib::QString;
use serde_json::json;
use std::collections::HashSet;
use std::path::{Path, PathBuf};
use std::pin::Pin;

const EMPTY_FOLDER: &str = "Amuseic.SongUpload.EmptyFolder";
const UNREADABLE_FOLDER: &str = "Amuseic.SongUpload.UnreadableFolder";

impl qobject::AuthBridge {
    /// Uploads local songs to the cloud library, one at a time. `urls_json` is an array of
    /// file and folder addresses; a folder stands for all songs in it. `song_upload_total` is
    /// 0 again once all are finished, and `song_upload_errors` then lists the files that went
    /// wrong, as `{file, key}` with the string key of the reason.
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
        let account = upload_account();
        shared_runtime().spawn_blocking(move || {
            let (songs, mut errors) = songs_to_upload(&urls);
            let total = i32::try_from(songs.len()).unwrap_or(i32::MAX);
            if total > 0 {
                let _ = qt_thread.queue(move |qobj| qobj.set_song_upload_total(total));
            }
            let mut uploaded = false;
            for (current, path) in (1..).zip(&songs) {
                // The rest must not end up in the library of the next account.
                if upload_account() != account {
                    break;
                }
                let _ = qt_thread.queue(move |qobj| qobj.set_song_upload_current(current));
                let result = upload_song_file(path, account.as_deref());
                uploaded |= matches!(result, Ok(()) | Err(COVER_FAILED));
                if let Err(key) = result {
                    errors.push(upload_error(path, key));
                }
            }
            let same_account = upload_account() == account;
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

/// Replaces each folder with the songs in it, each song once, and lists the folders that
/// were empty or unreadable.
fn songs_to_upload(urls: &[String]) -> (Vec<PathBuf>, Vec<serde_json::Value>) {
    let mut songs = Vec::new();
    let mut errors = Vec::new();
    for url in urls {
        let path = super::auth::resolve_local_file_path(url);
        if !path.is_dir() {
            songs.push(path);
            continue;
        }
        let found = find_song_files(&path);
        if found.songs.is_empty() && found.unreadable.is_empty() {
            errors.push(upload_error(&path, EMPTY_FOLDER));
        }
        for (folder, err) in &found.unreadable {
            log_error("library", &format!("Upload of {}: {err}", folder.display()));
            errors.push(upload_error(folder, UNREADABLE_FOLDER));
        }
        songs.extend(found.songs);
    }
    let mut seen = HashSet::new();
    songs.retain(|song| seen.insert(song.canonicalize().unwrap_or_else(|_| song.clone())));
    (songs, errors)
}

fn upload_error(path: &Path, key: &str) -> serde_json::Value {
    let file = path.file_name().unwrap_or(path.as_os_str());
    json!({ "file": file.to_string_lossy(), "key": key })
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn uploads_a_song_once_when_its_folder_is_dropped_too() {
        let folder = std::env::temp_dir().join(format!("amuseic-test-{}-drop", std::process::id()));
        std::fs::create_dir_all(&folder).unwrap();
        let [first, second] = ["1.mp3", "2.mp3"].map(|name| folder.join(name));
        std::fs::write(&first, b"").unwrap();
        std::fs::write(&second, b"").unwrap();
        let urls = [&second, &folder].map(|path| url::Url::from_file_path(path).unwrap().into());

        let (songs, errors) = songs_to_upload(&urls);
        std::fs::remove_dir_all(&folder).unwrap();

        assert_eq!(songs, [second, first]);
        assert!(errors.is_empty());
    }
}
