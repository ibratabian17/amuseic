#![cfg_attr(
    all(target_os = "windows", not(debug_assertions)),
    windows_subsystem = "windows"
)]

mod artwork_color;
#[cfg(target_os = "macos")]
mod big_blocks;
mod bridge;
mod panic_log;
mod qml_patcher;
#[cfg(all(test, target_os = "macos"))]
mod renderer_tests;
mod settings;
mod theme_manager;
mod track_notification;
mod updater;
mod youly_bkg_ffi;

#[cfg(target_os = "macos")]
#[global_allocator]
static ALLOCATOR: big_blocks::BigBlocks = big_blocks::BigBlocks;

unsafe extern "C" {
    fn youly_register_rhi_qml_types();
    fn amuseic_apply_early_application_icon();
    fn amuseic_configure_platform_fonts();
    fn amuseic_ensure_quick_controls_style();
    fn amuseic_begin_startup_qt_log_capture();
    fn amuseic_end_startup_qt_log_capture(out_buf: *mut *mut std::ffi::c_char, out_len: *mut usize);
    fn amuseic_free_buffer(buf: *mut std::ffi::c_char);
    fn amuseic_install_image_disk_cache(qml_engine: *mut std::ffi::c_void);
    fn amuseic_install_desktop_flickable_filter();
    #[cfg(target_os = "macos")]
    fn amuseic_install_delete_line_filter();
    #[cfg(target_os = "macos")]
    fn amuseic_install_text_arrow_monitor();
    fn amuseic_qml_has_root_objects() -> i32;
}

fn take_startup_qt_logs() -> String {
    let mut buf: *mut std::ffi::c_char = std::ptr::null_mut();
    let mut len: usize = 0;
    unsafe {
        amuseic_end_startup_qt_log_capture(&mut buf, &mut len);
    }
    if buf.is_null() || len == 0 {
        return String::new();
    }
    let slice = unsafe { std::slice::from_raw_parts(buf.cast::<u8>(), len) };
    let text = String::from_utf8_lossy(slice).into_owned();
    unsafe {
        amuseic_free_buffer(buf);
    }
    text
}

use cxx_qt_lib::{QGuiApplication, QQmlApplicationEngine, QString, QUrl};

fn parse_sing_model_arg() -> Option<std::path::PathBuf> {
    let mut args = std::env::args().skip(1);
    while let Some(arg) = args.next() {
        if let Some(val) = arg.strip_prefix("--sing-model=") {
            if !val.trim().is_empty() {
                return Some(std::path::PathBuf::from(val));
            }
        } else if arg == "--sing-model"
            && let Some(val) = args.next()
            && !val.trim().is_empty()
        {
            return Some(std::path::PathBuf::from(val));
        }
    }
    std::env::var("AMUSEIC_SING_MODEL")
        .ok()
        .map(|s| s.trim().to_owned())
        .filter(|s| !s.is_empty())
        .map(std::path::PathBuf::from)
}

fn main() {
    panic_log::install();

    let args: Vec<String> = std::env::args().skip(1).collect();
    if args.first().is_some_and(|arg| arg == "tags") {
        std::process::exit(bridge::tags_cli::run_client(&args[1..]));
    }
    if args.first().is_some_and(|arg| arg == "library") {
        std::process::exit(bridge::library_cli::run(&args[1..]));
    }

    let mut args = args.into_iter();
    while let Some(arg) = args.next() {
        if arg == "--compile-sing-model" {
            if let Some(p) = args.next() {
                let eng = amuseic_playback::SingModeEngine::new();
                match eng.load_model(std::path::Path::new(&p)) {
                    Ok(()) => {
                        eng.unload_model();
                        std::process::exit(0);
                    }
                    Err(err) => {
                        eprintln!("[amuseic-sing] compile-sing-model failed: {err}");
                        std::process::exit(1);
                    }
                }
            }
            std::process::exit(2);
        }
    }

    if let Some(model_path) = parse_sing_model_arg() {
        bridge::init_sing_model(&model_path);
    }

    let local_cast_flag = std::env::args()
        .skip(1)
        .any(|a| a == "--local-cast" || a == "--simulate-cast")
        || std::env::var("AMUSEIC_LOCAL_CAST")
            .map(|v| matches!(v.trim(), "1" | "true" | "TRUE" | "yes"))
            .unwrap_or(false);
    if local_cast_flag {
        bridge::set_local_cast_flag(true);
    }

    // Disable Qt 6.8+ incremental QV4 garbage collector slicing unless explicitly configured,
    // avoiding QV4::PersistentValueStorage corruption under rapid QML delegate churn on Qt 6.12.
    if std::env::var_os("QV4_GC_TIMELIMIT").is_none() {
        unsafe {
            std::env::set_var("QV4_GC_TIMELIMIT", "0");
        }
    }

    if std::env::var_os("QT_SCALE_FACTOR").is_none() {
        let cfg_base = std::env::var_os("XDG_CONFIG_HOME")
            .map(std::path::PathBuf::from)
            .or_else(|| {
                std::env::var_os("HOME").map(|h| std::path::PathBuf::from(h).join(".config"))
            });
        if let Some(base) = cfg_base {
            let settings_path = base.join("amuseic").join("settings.json");
            let loaded = settings::AppSettings::load_from_path(&settings_path);
            let raw_scale = loaded.desktop.ui_scale;
            if raw_scale.is_finite() {
                let clamped = raw_scale.clamp(0.75, 1.50);
                let snapped = (clamped * 20.0).round() / 20.0;
                if (snapped - 1.0).abs() > 0.001 {
                    unsafe {
                        std::env::set_var("QT_SCALE_FACTOR", format!("{snapped:.2}"));
                    }
                }
            }
        }
    }
    if std::env::var_os("QT_QUICK_CONTROLS_STYLE").is_none() {
        unsafe {
            std::env::set_var("QT_QUICK_CONTROLS_STYLE", "Basic");
        }
    }
    // Qt sizes the texture atlas from the window, 32 MB on a Retina display. Icons and thumbnails
    // fit in 8 MB; anything that does not gets its own texture.
    if std::env::var_os("QSG_ATLAS_WIDTH").is_none()
        && std::env::var_os("QSG_ATLAS_HEIGHT").is_none()
    {
        unsafe {
            std::env::set_var("QSG_ATLAS_WIDTH", "2048");
            std::env::set_var("QSG_ATLAS_HEIGHT", "1024");
        }
    }
    if std::env::var_os("QML_XHR_ALLOW_FILE_READ").is_none() {
        unsafe {
            std::env::set_var("QML_XHR_ALLOW_FILE_READ", "1");
        }
    }
    // Qt activates unbundled apps while launching, before any window code can stop it.
    if bridge::state::hidden_window_mode() {
        unsafe {
            std::env::set_var("QT_MAC_DISABLE_FOREGROUND_APPLICATION_TRANSFORM", "1");
        }
    }
    unsafe {
        amuseic_ensure_quick_controls_style();
        amuseic_begin_startup_qt_log_capture();
    }

    let mut app = QGuiApplication::new();
    let preferred_lang = {
        let lang = bridge::qobject::amuseic_preferred_language().to_string();
        (!lang.trim().is_empty()).then(|| lang.trim().to_owned())
    };
    let _ = amuseic_engine::init_platform(
        amuseic_engine::PlatformContext::desktop_default()
            .with_preferred_language(preferred_lang)
            .with_saved_lyrics_loader(Some(std::sync::Arc::new(bridge::saved_lyrics))),
    );
    bridge::library_sync::start_qt_event_forwarder();
    unsafe {
        amuseic_configure_platform_fonts();
        amuseic_apply_early_application_icon();
        amuseic_install_desktop_flickable_filter();
        #[cfg(target_os = "macos")]
        amuseic_install_delete_line_filter();
        #[cfg(target_os = "macos")]
        amuseic_install_text_arrow_monitor();
    }
    let prime_started = std::time::Instant::now();
    bridge::state::prime_cached_session();
    if std::env::var_os("AMUSEIC_STARTUP_TIMING").is_some() {
        eprintln!(
            "[amuseic-startup] {:6.1} ms prime_cached_session",
            prime_started.elapsed().as_secs_f64() * 1000.0
        );
    }
    let mut engine = QQmlApplicationEngine::new();

    amuseic_lyrics::init_qt_module();

    unsafe {
        youly_register_rhi_qml_types();
    }

    if let Some(mut engine) = engine.as_mut() {
        unsafe {
            let ptr = std::pin::Pin::get_unchecked_mut(engine.as_mut())
                as *mut QQmlApplicationEngine as *mut std::ffi::c_void;
            amuseic_install_image_disk_cache(ptr);
        }
        theme_manager::bootstrap_active_theme_overlay();
        let main_qml = QUrl::from(&QString::from("qrc:/qt/qml/com/amuseic/app/qml/Main.qml"));
        let load_started = std::time::Instant::now();
        engine.as_mut().load(&main_qml);
        if std::env::var_os("AMUSEIC_STARTUP_TIMING").is_some() {
            eprintln!(
                "[amuseic-startup] {:6.1} ms engine_loaded",
                load_started.elapsed().as_secs_f64() * 1000.0
            );
        }
        if unsafe { amuseic_qml_has_root_objects() } == 0 {
            eprintln!(
                "[amuseic-theme] Main.qml failed with theme overlay; falling back to default theme."
            );
            qml_patcher::clear_qml_overrides();
            theme_manager::reset_active_theme_to_default();
            engine.as_mut().load(&main_qml);
            if unsafe { amuseic_qml_has_root_objects() } == 0 {
                let qt_logs = take_startup_qt_logs();
                let base =
                    "[amuseic] Main.qml failed to create any root objects after fallback; exiting.";
                let msg = if qt_logs.trim().is_empty() {
                    base.to_string()
                } else {
                    format!("{base}\n{qt_logs}")
                };
                eprintln!("{msg}");
                panic_log::record_fatal(&msg);
                std::process::exit(1);
            }
        }
        let _ = take_startup_qt_logs();
    }

    // Opt-in loopback channel for agent-driven navigation and state reads.
    bridge::debug_server::maybe_start();
    bridge::tags_cli::start_server();

    if let Some(app) = app.as_mut() {
        app.exec();
    }
}
