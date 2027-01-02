use super::qobject;
pub use amuseic_engine::state::*;
use std::sync::{Mutex, OnceLock};

/// Seeds the locale, API client token and session-boot gate from credentials StoreKit already
/// hydrated from disk. This lets QML route loading and the first page fetch start without waiting
/// on network calls made by the auth bridge.
pub fn prime_cached_session() {
    if is_mock_auth_enabled() {
        return;
    }
    let trace = std::env::var_os("AMUSEIC_STARTUP_TIMING").is_some();
    let started = std::time::Instant::now();
    let (token, status, storefront) = shared_storekit().cached_session();
    if trace {
        eprintln!(
            "[amuseic-startup] prime storekit {:.1}ms",
            started.elapsed().as_secs_f64() * 1000.0
        );
    }
    if let Some(sf) = storefront.as_deref() {
        prime_shared_storefront(sf);
    }
    if let Some(tok) = token.filter(|_| status.is_authorized()) {
        shared_runtime().block_on(shared_client().set_user_token(Some(tok)));
    }
    if trace {
        eprintln!(
            "[amuseic-startup] prime client {:.1}ms",
            started.elapsed().as_secs_f64() * 1000.0
        );
    }
    // Build playback backend and controller on the main thread before QML or async tasks can
    // race their process-wide initializers from worker threads.
    let _ = shared_hls_backend();
    if trace {
        eprintln!(
            "[amuseic-startup] prime hls_backend {:.1}ms",
            started.elapsed().as_secs_f64() * 1000.0
        );
    }
    let _ = shared_controller();
    if trace {
        eprintln!(
            "[amuseic-startup] prime controller {:.1}ms",
            started.elapsed().as_secs_f64() * 1000.0
        );
    }
    mark_session_boot_ready();
    super::page::prefetch_home_cache();
}

fn auth_bridge_thread_slot() -> &'static Mutex<Option<cxx_qt::CxxQtThread<qobject::AuthBridge>>> {
    static SLOT: OnceLock<Mutex<Option<cxx_qt::CxxQtThread<qobject::AuthBridge>>>> =
        OnceLock::new();
    SLOT.get_or_init(|| Mutex::new(None))
}

pub(super) fn register_auth_bridge_thread(qt_thread: cxx_qt::CxxQtThread<qobject::AuthBridge>) {
    if let Ok(mut slot) = auth_bridge_thread_slot().lock() {
        *slot = Some(qt_thread);
    }
}

pub(super) fn current_auth_bridge_thread() -> Option<cxx_qt::CxxQtThread<qobject::AuthBridge>> {
    auth_bridge_thread_slot()
        .lock()
        .ok()
        .and_then(|g| g.clone())
}

#[unsafe(no_mangle)]
pub extern "C" fn amuseic_cast_push_video_frame(
    rgba: *const u8,
    len: usize,
    width: u32,
    height: u32,
) {
    if rgba.is_null() || len == 0 {
        return;
    }
    let slice = unsafe { std::slice::from_raw_parts(rgba, len) };
    shared_cast_manager().push_video_frame(slice, width, height);
}
