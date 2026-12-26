use super::auth::{queue_library_toast, resolve_local_file_path};
use super::qobject;
use super::state::{log_error, log_info, shared_hls_backend};
use crate::integrations::unix_now_secs;
use cxx_qt::Threading;
use cxx_qt_lib::QString;
use std::path::Path;
use std::pin::Pin;
use std::sync::atomic::{AtomicBool, Ordering};

static EXPORTING: AtomicBool = AtomicBool::new(false);

impl qobject::AuthBridge {
    pub fn export_library(self: Pin<&mut Self>, file_url: &QString) {
        let path = resolve_local_file_path(&file_url.to_string());
        let qt_thread = self.qt_thread();
        queue_library_toast(&qt_thread, "Amuseic.Library.Exporting");
        if EXPORTING.swap(true, Ordering::AcqRel) {
            return;
        }
        super::state::shared_runtime().spawn_blocking(move || {
            let key = match write_library(&path) {
                Ok(summary) => {
                    log_info("library-export", &summary);
                    "Amuseic.Library.Exported"
                }
                Err(err) => {
                    log_error("library-export", &err);
                    "Amuseic.Library.ExportFailed"
                }
            };
            EXPORTING.store(false, Ordering::Release);
            queue_library_toast(&qt_thread, key);
        });
    }
}

fn write_library(path: &Path) -> Result<String, String> {
    let export = shared_hls_backend()
        .apple_store()
        .daap_fetch_library_export()
        .map_err(|e| e.to_string())?;
    let xml = export.to_xml(env!("CARGO_PKG_VERSION"), unix_now_secs() as i64);
    std::fs::write(path, xml).map_err(|e| format!("could not write {}: {e}", path.display()))?;
    Ok(format!(
        "exported {} tracks and {} playlists",
        export.tracks.len(),
        export.playlists.len()
    ))
}
