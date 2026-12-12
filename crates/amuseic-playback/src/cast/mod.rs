pub mod airplay;
pub mod audio_server;
pub mod chromecast;
pub mod discovery;
pub mod dlna;
pub mod mirroring;
mod tls;
pub mod tv_ffmpeg;

pub use audio_server::{
    CastAudioServer, CastAudioTap, CastDirectSource, CastHlsSource, CastVideoTap,
    ResolvedCastMedia, detect_lan_ipv4,
};
pub use tv_ffmpeg::is_ffmpeg_available;

use airplay::AirPlaySession;
use chromecast::{ChromecastSession, RemotePlaybackClock};
use dlna::DlnaSession;
use mirroring::CastMirroringSession;
use reqwest::Client;
use serde::{Deserialize, Serialize};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::time::Duration;
use tokio::sync::{Mutex, RwLock, broadcast};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum CastProtocol {
    Chromecast,
    AirPlay,
    Dlna,
}

impl CastProtocol {
    pub fn from_str_key(s: &str) -> Option<Self> {
        match s.trim().to_ascii_lowercase().as_str() {
            "chromecast" | "googlecast" | "google_cast" | "cast" => Some(Self::Chromecast),
            "airplay" | "raop" => Some(Self::AirPlay),
            "dlna" | "upnp" => Some(Self::Dlna),
            _ => None,
        }
    }

    pub fn as_str_key(self) -> &'static str {
        match self {
            Self::Chromecast => "chromecast",
            Self::AirPlay => "airplay",
            Self::Dlna => "dlna",
        }
    }

    pub fn display_label(self) -> &'static str {
        match self {
            Self::Chromecast => "Google Cast",
            Self::AirPlay => "AirPlay",
            Self::Dlna => "DLNA / UPnP",
        }
    }

    pub fn default_port(self) -> u16 {
        match self {
            Self::Chromecast => 8009,
            Self::AirPlay => 7000,
            Self::Dlna => 1400,
        }
    }

    pub(crate) fn sort_rank(self) -> u8 {
        match self {
            Self::Chromecast => 0,
            Self::AirPlay => 1,
            Self::Dlna => 2,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct CastDevice {
    pub id: String,
    pub name: String,
    pub model: String,
    pub protocol: CastProtocol,
    pub host: String,
    pub port: u16,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub control_url: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub rendering_control_url: Option<String>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct CastTrackMetadata {
    pub title: String,
    pub artist: String,
    pub album: String,
    pub artwork_url: String,
    pub duration_ms: u64,
    #[serde(default)]
    pub is_video: bool,
}

#[derive(Debug, Clone, PartialEq)]
pub enum CastRemoteEvent {
    Playing,
    Paused,
    Seeked(u64),
    VolumeChanged { level: f32, muted: bool },
    Disconnected,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
pub struct CastStatus {
    pub connected: bool,
    pub connecting: bool,
    pub scanning: bool,
    pub device_id: String,
    pub device_name: String,
    pub device_model: String,
    pub protocol: String,
    pub state: String,
    pub volume: f32,
    pub muted: bool,
    pub stream_url: String,
    pub error: String,
    pub tv_visuals_active: bool,
}

fn is_likely_audio_only(model: &str) -> bool {
    let m = model.to_ascii_lowercase();
    [
        "nest mini",
        "google home mini",
        "google home",
        "nest audio",
        "chromecast audio",
        "sonos",
        "homepod",
        "echo",
        "speaker",
        "soundbar",
    ]
    .iter()
    .any(|kw| m.contains(kw))
}

enum ActiveSession {
    Chromecast(ChromecastSession),
    ChromecastMirroring(Arc<CastMirroringSession>),
    AirPlay(AirPlaySession),
    Dlna(DlnaSession),
}

impl ActiveSession {
    async fn load_media(
        &self,
        media: &ResolvedCastMedia,
        start_pos_ms: u64,
        meta: &CastTrackMetadata,
    ) -> Result<(), String> {
        match self {
            Self::Chromecast(s) => {
                s.load_media(
                    &media.url,
                    &media.content_type,
                    media.is_live,
                    start_pos_ms,
                    meta,
                )
                .await
            }
            Self::ChromecastMirroring(_) => Ok(()),
            Self::AirPlay(s) => s.load_media(&media.url).await,
            Self::Dlna(s) => {
                s.load_media(&media.url, &media.dlna_protocol_info, meta)
                    .await
            }
        }
    }

    async fn seek(&self, position_ms: u64) -> Result<(), String> {
        match self {
            Self::Chromecast(s) => s.seek(position_ms).await,
            Self::ChromecastMirroring(_) => Ok(()),
            Self::AirPlay(s) => s.seek(position_ms).await,
            Self::Dlna(_) => Ok(()),
        }
    }

    async fn set_playing(&self, playing: bool) -> Result<(), String> {
        match self {
            Self::Chromecast(s) => s.set_playing(playing).await,
            Self::ChromecastMirroring(_) => Ok(()),
            Self::AirPlay(s) => s.set_playing(playing).await,
            Self::Dlna(s) => s.set_playing(playing).await,
        }
    }

    async fn set_volume(&self, level: f32) -> Result<(), String> {
        match self {
            Self::Chromecast(s) => s.set_volume(level).await,
            Self::ChromecastMirroring(s) => s.set_volume(level).await,
            Self::AirPlay(_) => Ok(()),
            Self::Dlna(s) => s.set_volume(level).await,
        }
    }

    async fn set_muted(&self, muted: bool) -> Result<(), String> {
        match self {
            Self::Chromecast(s) => s.set_muted(muted).await,
            Self::ChromecastMirroring(s) => s.set_muted(muted).await,
            Self::AirPlay(_) => Ok(()),
            Self::Dlna(s) => s.set_muted(muted).await,
        }
    }

    async fn disconnect(&self) {
        match self {
            Self::Chromecast(s) => s.disconnect().await,
            Self::ChromecastMirroring(s) => s.disconnect().await,
            Self::AirPlay(s) => s.disconnect().await,
            Self::Dlna(s) => s.disconnect().await,
        }
    }
}

fn direct_source_key(src: &Option<CastDirectSource>) -> String {
    match src {
        Some(CastDirectSource::DirectUrl { url, .. }) => format!("url:{url}"),
        Some(CastDirectSource::Progressive { bytes, .. }) => {
            format!("prog:{:p}:{}", Arc::as_ptr(bytes), bytes.len())
        }
        Some(CastDirectSource::Hls(hls)) => {
            format!("hls:{:p}", Arc::as_ptr(hls) as *const ())
        }
        None => String::new(),
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct CastVideoConfig {
    pub width: u32,
    pub height: u32,
    pub fps: u32,
    pub bitrate_kbps: u32,
}

impl Default for CastVideoConfig {
    fn default() -> Self {
        Self {
            width: 1920,
            height: 1080,
            fps: 60,
            bitrate_kbps: 8000,
        }
    }
}

impl CastVideoConfig {
    pub fn sanitized(width: u32, height: u32, fps: u32, bitrate_kbps: u32) -> Self {
        let (w, h) = if width >= 1600 || height >= 900 {
            (1920, 1080)
        } else {
            (1280, 720)
        };
        let f = if fps >= 45 { 60 } else { 30 };
        let br = bitrate_kbps.clamp(2500, 16000);
        Self {
            width: w,
            height: h,
            fps: f,
            bitrate_kbps: br,
        }
    }

    pub fn frame_bytes(self) -> usize {
        (self.width as usize) * (self.height as usize) * 4
    }
}

pub struct CastManager {
    http: Client,
    tap: Arc<CastAudioTap>,
    video_tap: Arc<CastVideoTap>,
    tv_pipeline: std::sync::Mutex<Option<tv_ffmpeg::TvFfmpegPipeline>>,
    active_mirroring: std::sync::Mutex<Option<Arc<CastMirroringSession>>>,
    tv_visuals_enabled: AtomicBool,
    tv_video_config: std::sync::Mutex<CastVideoConfig>,
    server: Mutex<Option<CastAudioServer>>,
    devices: RwLock<Vec<CastDevice>>,
    active: Mutex<Option<ActiveSession>>,
    status: RwLock<CastStatus>,
    last_meta: Mutex<CastTrackMetadata>,
    last_source_key: Mutex<String>,
    last_uses_live_tap: Mutex<bool>,
    live_tap_mode: AtomicBool,
    measured_live_latency_ms: AtomicU64,
    remote_clock: std::sync::Mutex<Option<Arc<std::sync::Mutex<RemotePlaybackClock>>>>,
    active_protocol: Mutex<Option<CastProtocol>>,
    active_device_model: Mutex<String>,
    active_device: Mutex<Option<CastDevice>>,
    remote_events: broadcast::Sender<CastRemoteEvent>,
    session_seq: AtomicU64,
}

impl CastManager {
    pub fn new(http: Client, tap: Arc<CastAudioTap>) -> Self {
        Self {
            http,
            tap,
            video_tap: Arc::new(CastVideoTap::new()),
            tv_pipeline: std::sync::Mutex::new(None),
            active_mirroring: std::sync::Mutex::new(None),
            tv_visuals_enabled: AtomicBool::new(false),
            tv_video_config: std::sync::Mutex::new(CastVideoConfig::default()),
            server: Mutex::new(None),
            devices: RwLock::new(Vec::new()),
            active: Mutex::new(None),
            status: RwLock::new(CastStatus {
                state: "idle".to_owned(),
                volume: 0.8,
                ..Default::default()
            }),
            last_meta: Mutex::new(CastTrackMetadata::default()),
            last_source_key: Mutex::new(String::new()),
            last_uses_live_tap: Mutex::new(false),
            live_tap_mode: AtomicBool::new(false),
            measured_live_latency_ms: AtomicU64::new(2000),
            remote_clock: std::sync::Mutex::new(None),
            active_protocol: Mutex::new(None),
            active_device_model: Mutex::new(String::new()),
            active_device: Mutex::new(None),
            remote_events: broadcast::channel(64).0,
            session_seq: AtomicU64::new(1),
        }
    }

    pub fn subscribe_remote_events(&self) -> broadcast::Receiver<CastRemoteEvent> {
        self.remote_events.subscribe()
    }

    pub async fn sync_remote_state(&self, playing: Option<bool>, volume: Option<(f32, bool)>) {
        let mut st = self.status.write().await;
        if let Some(p) = playing {
            st.state = if p { "playing" } else { "paused" }.to_owned();
        }
        if let Some((lvl, muted)) = volume {
            st.volume = lvl.clamp(0.0, 1.0);
            st.muted = muted;
        }
    }

    pub fn is_active(&self) -> bool {
        self.tap.is_active()
    }

    pub fn is_ffmpeg_available() -> bool {
        tv_ffmpeg::is_ffmpeg_available()
    }

    pub fn set_tv_visuals_enabled(&self, enabled: bool) {
        let effective = enabled && tv_ffmpeg::is_ffmpeg_available();
        self.tv_visuals_enabled.store(effective, Ordering::SeqCst);
        if !effective {
            self.stop_tv_pipeline();
        }
    }

    pub fn tv_visuals_enabled(&self) -> bool {
        self.tv_visuals_enabled.load(Ordering::Relaxed) && tv_ffmpeg::is_ffmpeg_available()
    }

    pub fn set_tv_video_config(&self, width: u32, height: u32, fps: u32, bitrate_kbps: u32) {
        let cfg = CastVideoConfig::sanitized(width, height, fps, bitrate_kbps);
        if let Ok(mut g) = self.tv_video_config.lock() {
            *g = cfg;
        }
    }

    pub fn tv_video_config(&self) -> CastVideoConfig {
        self.tv_video_config.lock().map(|g| *g).unwrap_or_default()
    }

    pub fn is_tv_visuals_active(&self) -> bool {
        self.video_tap.is_active()
    }

    pub fn push_video_frame(&self, rgba: &[u8], width: u32, height: u32) {
        if let Ok(guard) = self.active_mirroring.lock()
            && let Some(ref mir) = *guard
        {
            mir.push_rgba_frame(rgba, width, height);
            return;
        }
        if let Ok(guard) = self.tv_pipeline.lock()
            && let Some(ref pipe) = *guard
        {
            pipe.push_rgba_frame(rgba, width, height);
        }
    }

    fn start_tv_pipeline(&self) -> bool {
        self.stop_tv_pipeline();
        self.video_tap.set_active(true);
        match tv_ffmpeg::TvFfmpegPipeline::start(
            Arc::clone(&self.tap),
            Arc::clone(&self.video_tap),
            self.tv_video_config(),
        ) {
            Ok(pipe) => {
                if let Ok(mut guard) = self.tv_pipeline.lock() {
                    *guard = Some(pipe);
                }
                true
            }
            Err(err) => {
                tracing::warn!("[amuseic-cast-tv] {err}");
                self.video_tap.set_active(false);
                false
            }
        }
    }

    fn stop_tv_pipeline(&self) {
        self.video_tap.set_active(false);
        if let Ok(mut guard) = self.active_mirroring.lock() {
            *guard = None;
        }
        if let Ok(mut guard) = self.tv_pipeline.lock()
            && let Some(pipe) = guard.take()
        {
            pipe.stop();
        }
    }

    fn should_use_tv_video(&self, protocol: CastProtocol, model: &str) -> bool {
        tv_ffmpeg::is_ffmpeg_available()
            && self.tv_visuals_enabled.load(Ordering::Relaxed)
            && matches!(protocol, CastProtocol::Chromecast | CastProtocol::Dlna)
            && !is_likely_audio_only(model)
    }

    pub fn remote_duration_ms(&self) -> u64 {
        if !self.is_active() {
            return 0;
        }
        self.remote_clock
            .lock()
            .ok()
            .and_then(|g| g.as_ref().and_then(|c| Some(c.lock().ok()?.duration_ms)))
            .unwrap_or(0)
    }

    /// Returns the Cast device's estimated playback position when available.
    pub fn remote_position_ms(&self) -> Option<u64> {
        if !self.is_active() || self.live_tap_mode.load(Ordering::Relaxed) {
            return None;
        }
        self.remote_clock.lock().ok().and_then(|g| {
            g.as_ref()
                .and_then(|c| c.lock().ok()?.estimated_position_ms())
        })
    }

    /// Synchronizes the in-app playback clock (progress bar + lyrics) to the Cast device.
    pub fn sync_position_ms(&self, local_pos_ms: u64) -> u64 {
        if !self.is_active() {
            return local_pos_ms;
        }
        let remote_ms = self.remote_clock.lock().ok().and_then(|g| {
            g.as_ref()
                .and_then(|c| c.lock().ok()?.estimated_position_ms())
        });

        if self.is_tv_visuals_active() {
            return local_pos_ms;
        }
        if self.live_tap_mode.load(Ordering::Relaxed) {
            let sent_ms = self.tap.live_stream_sent_ms();
            if let Some(played_ms) = remote_ms
                && sent_ms > played_ms
            {
                let sample = (sent_ms - played_ms).clamp(300, 10_000);
                let prev = self.measured_live_latency_ms.load(Ordering::Relaxed);
                let smoothed = (prev * 3 + sample) / 4;
                self.measured_live_latency_ms
                    .store(smoothed, Ordering::Relaxed);
            }
            let latency = self.measured_live_latency_ms.load(Ordering::Relaxed);
            return local_pos_ms.saturating_sub(latency);
        }

        remote_ms.unwrap_or(local_pos_ms)
    }

    pub async fn status(&self) -> CastStatus {
        self.status.read().await.clone()
    }

    pub async fn devices(&self) -> Vec<CastDevice> {
        self.devices.read().await.clone()
    }

    async fn ensure_resolved_media(
        &self,
        protocol: CastProtocol,
        direct_source: Option<CastDirectSource>,
        force_live_tap: bool,
        use_tv_video: bool,
    ) -> Result<ResolvedCastMedia, String> {
        let mut guard = self.server.lock().await;
        if guard.is_none() {
            let srv =
                CastAudioServer::start(Arc::clone(&self.tap), Arc::clone(&self.video_tap)).await?;
            *guard = Some(srv);
        }
        let srv = guard.as_ref().unwrap();
        srv.set_proxy_source(direct_source).await;
        let seq = self.session_seq.fetch_add(1, Ordering::Relaxed);
        let token = format!("amuseic-{seq}");
        Ok(srv
            .resolve_media(protocol, &token, force_live_tap, use_tv_video)
            .await)
    }

    pub async fn discover(&self, timeout_ms: u64) -> Vec<CastDevice> {
        {
            let mut st = self.status.write().await;
            st.scanning = true;
            st.error.clear();
        }
        let found = discovery::discover_all(
            &self.http,
            Duration::from_millis(timeout_ms.clamp(800, 8000)),
        )
        .await;
        *self.devices.write().await = found.clone();
        {
            let mut st = self.status.write().await;
            st.scanning = false;
        }
        found
    }

    pub async fn connect_by_id(
        &self,
        device_id: &str,
        meta: CastTrackMetadata,
        direct_source: Option<CastDirectSource>,
        force_live_tap: bool,
        start_pos_ms: u64,
    ) -> Result<CastStatus, String> {
        let device = {
            let list = self.devices.read().await;
            list.iter().find(|d| d.id == device_id).cloned()
        }
        .ok_or_else(|| format!("Cast device not found: {device_id}"))?;
        self.connect_device(device, meta, direct_source, force_live_tap, start_pos_ms)
            .await
    }

    pub async fn connect_manual(
        &self,
        protocol: CastProtocol,
        host: String,
        port: u16,
        name: Option<String>,
        meta: CastTrackMetadata,
        direct_source: Option<CastDirectSource>,
        force_live_tap: bool,
        start_pos_ms: u64,
    ) -> Result<CastStatus, String> {
        let host = host.trim().to_owned();
        if host.is_empty() {
            return Err("Host / IP address cannot be empty".to_owned());
        }
        let effective_port = if port == 0 {
            protocol.default_port()
        } else {
            port
        };

        let device = if protocol == CastProtocol::Dlna && host.starts_with("http") {
            discovery::fetch_dlna_description(&self.http, &host)
                .await
                .ok_or_else(|| format!("Could not read DLNA device description from {host}"))?
        } else {
            let display_name = name
                .map(|s| s.trim().to_owned())
                .filter(|s| !s.is_empty())
                .unwrap_or_else(|| format!("{} ({host})", protocol.display_label()));
            let control_url = if protocol == CastProtocol::Dlna {
                Some(format!(
                    "http://{host}:{effective_port}/MediaRenderer/AVTransport/Control"
                ))
            } else {
                None
            };
            let rendering_control_url = if protocol == CastProtocol::Dlna {
                Some(format!(
                    "http://{host}:{effective_port}/MediaRenderer/RenderingControl/Control"
                ))
            } else {
                None
            };
            CastDevice {
                id: format!("{}:{host}:{effective_port}", protocol.as_str_key()),
                name: display_name,
                model: protocol.display_label().to_owned(),
                protocol,
                host,
                port: effective_port,
                control_url,
                rendering_control_url,
            }
        };

        {
            let mut list = self.devices.write().await;
            if !list.iter().any(|d| d.id == device.id) {
                list.push(device.clone());
            }
        }

        self.connect_device(device, meta, direct_source, force_live_tap, start_pos_ms)
            .await
    }

    pub async fn connect_device(
        &self,
        device: CastDevice,
        meta: CastTrackMetadata,
        direct_source: Option<CastDirectSource>,
        force_live_tap: bool,
        start_pos_ms: u64,
    ) -> Result<CastStatus, String> {
        self.disconnect().await;

        {
            let mut st = self.status.write().await;
            st.connecting = true;
            st.connected = false;
            st.device_id = device.id.clone();
            st.device_name = device.name.clone();
            st.device_model = device.model.clone();
            st.protocol = device.protocol.as_str_key().to_owned();
            st.state = "connecting".to_owned();
            st.error.clear();
        }

        if device.protocol == CastProtocol::Chromecast
            && !meta.is_video
            && self.should_use_tv_video(device.protocol, &device.model)
        {
            self.tap.set_mode(true, true);
            self.live_tap_mode.store(true, Ordering::SeqCst);
            self.video_tap.set_active(true);
            match CastMirroringSession::connect_and_start(
                &device.host,
                device.port,
                Arc::clone(&self.tap),
                self.tv_video_config(),
            )
            .await
            {
                Ok(mir) => {
                    let mir = Arc::new(mir);
                    if let Ok(mut g) = self.active_mirroring.lock() {
                        *g = Some(Arc::clone(&mir));
                    }
                    *self.active.lock().await = Some(ActiveSession::ChromecastMirroring(mir));
                    *self.active_protocol.lock().await = Some(device.protocol);
                    *self.active_device_model.lock().await = device.model.clone();
                    *self.active_device.lock().await = Some(device.clone());
                    *self.last_meta.lock().await = meta;
                    *self.last_source_key.lock().await = direct_source_key(&direct_source);
                    *self.last_uses_live_tap.lock().await = true;
                    let mut st = self.status.write().await;
                    st.connecting = false;
                    st.connected = true;
                    st.state = "playing".to_owned();
                    st.stream_url = "cast-mirroring://0F5096E8".to_owned();
                    st.tv_visuals_active = true;
                    st.error.clear();
                    return Ok(st.clone());
                }
                Err(err) => {
                    eprintln!(
                        "[amuseic-cast-mirroring] 0F5096E8 failed ({err}), falling back to standard Cast"
                    );
                    self.stop_tv_pipeline();
                }
            }
        }

        let use_tv_video = if device.protocol == CastProtocol::Dlna
            && !meta.is_video
            && self.should_use_tv_video(device.protocol, &device.model)
        {
            self.start_tv_pipeline()
        } else {
            self.stop_tv_pipeline();
            false
        };
        let src_key = direct_source_key(&direct_source);
        let media = match self
            .ensure_resolved_media(device.protocol, direct_source, force_live_tap, use_tv_video)
            .await
        {
            Ok(m) => m,
            Err(err) => {
                let mut st = self.status.write().await;
                st.connecting = false;
                st.state = "error".to_owned();
                st.error = err.clone();
                return Err(err);
            }
        };

        self.live_tap_mode
            .store(media.uses_live_tap, Ordering::SeqCst);
        self.tap.set_mode(true, media.uses_live_tap);

        let session_res = match device.protocol {
            CastProtocol::Chromecast => ChromecastSession::connect_and_load(
                &device.host,
                device.port,
                &media.url,
                &media.content_type,
                media.is_live,
                start_pos_ms,
                &meta,
                self.remote_events.clone(),
            )
            .await
            .map(ActiveSession::Chromecast),
            CastProtocol::AirPlay => AirPlaySession::connect_and_load(
                self.http.clone(),
                &device.host,
                device.port,
                &media.url,
            )
            .await
            .map(ActiveSession::AirPlay),
            CastProtocol::Dlna => {
                let ctrl_url = device
                    .control_url
                    .clone()
                    .ok_or_else(|| "DLNA device is missing AVTransport controlURL".to_owned());
                match ctrl_url {
                    Ok(url) => DlnaSession::connect_and_load(
                        self.http.clone(),
                        url,
                        device.rendering_control_url.clone(),
                        &media.url,
                        &media.dlna_protocol_info,
                        &meta,
                    )
                    .await
                    .map(ActiveSession::Dlna),
                    Err(e) => Err(e),
                }
            }
        };

        match session_res {
            Ok(sess) => {
                let clk_opt = match &sess {
                    ActiveSession::Chromecast(cc) => Some(cc.remote_clock()),
                    _ => None,
                };
                if let Ok(mut g) = self.remote_clock.lock() {
                    *g = clk_opt;
                }
                self.live_tap_mode
                    .store(media.uses_live_tap, Ordering::SeqCst);
                *self.active.lock().await = Some(sess);
                *self.active_protocol.lock().await = Some(device.protocol);
                *self.active_device_model.lock().await = device.model.clone();
                *self.active_device.lock().await = Some(device.clone());
                *self.last_meta.lock().await = meta;
                *self.last_source_key.lock().await = src_key;
                *self.last_uses_live_tap.lock().await = media.uses_live_tap;
                let mut st = self.status.write().await;
                st.connecting = false;
                st.connected = true;
                st.state = "playing".to_owned();
                st.stream_url = media.url;
                st.tv_visuals_active = use_tv_video;
                st.error.clear();
                Ok(st.clone())
            }
            Err(err) => {
                self.tap.set_mode(false, false);
                self.stop_tv_pipeline();
                self.live_tap_mode.store(false, Ordering::SeqCst);
                if let Ok(mut g) = self.remote_clock.lock() {
                    *g = None;
                }
                if let Some(srv) = self.server.lock().await.take() {
                    srv.set_proxy_source(None).await;
                }
                let friendly = if err.contains("HomeKit") || err.contains("PIN") {
                    format!(
                        "{} requires AirPlay pairing. Try selecting it in your system Sound settings.",
                        device.name
                    )
                } else {
                    format!(
                        "Couldn't connect to {}. Make sure it's turned on and on the same Wi-Fi.",
                        device.name
                    )
                };
                let mut st = self.status.write().await;
                st.connecting = false;
                st.connected = false;
                st.state = "error".to_owned();
                st.error = friendly.clone();
                Err(friendly)
            }
        }
    }

    pub async fn disconnect(&self) -> CastStatus {
        self.tap.set_mode(false, false);
        self.stop_tv_pipeline();
        self.live_tap_mode.store(false, Ordering::SeqCst);
        if let Ok(mut g) = self.remote_clock.lock() {
            *g = None;
        }
        *self.active_protocol.lock().await = None;
        *self.active_device.lock().await = None;
        let prev = self.active.lock().await.take();
        if let Some(sess) = prev {
            sess.disconnect().await;
        }
        if let Some(srv) = self.server.lock().await.take() {
            srv.set_proxy_source(None).await;
        }
        let mut st = self.status.write().await;
        st.connected = false;
        st.connecting = false;
        st.device_id.clear();
        st.device_name.clear();
        st.device_model.clear();
        st.protocol.clear();
        st.state = "idle".to_owned();
        st.stream_url.clear();
        st.error.clear();
        st.tv_visuals_active = false;
        st.clone()
    }

    pub async fn update_track(
        &self,
        meta: CastTrackMetadata,
        direct_source: Option<CastDirectSource>,
        force_live_tap: bool,
        start_pos_ms: u64,
    ) {
        if !self.is_active() {
            return;
        }
        if meta.is_video && direct_source.is_none() {
            return;
        }
        let Some(proto) = *self.active_protocol.lock().await else {
            return;
        };
        let model = self.active_device_model.lock().await.clone();
        let desired_tv_video = !meta.is_video && self.should_use_tv_video(proto, &model);
        let was_tv_video = self.video_tap.is_active();
        if desired_tv_video && was_tv_video {
            *self.last_meta.lock().await = meta;
            return;
        }
        let src_key = direct_source_key(&direct_source);
        let desired_live_tap = desired_tv_video || force_live_tap || direct_source.is_none();
        {
            let mut last = self.last_meta.lock().await;
            let mut last_key = self.last_source_key.lock().await;
            let mut last_live = self.last_uses_live_tap.lock().await;
            if desired_tv_video == was_tv_video
                && *last == meta
                && *last_key == src_key
                && *last_live == desired_live_tap
            {
                return;
            }
            *last = meta.clone();
            *last_key = src_key;
            *last_live = desired_live_tap;
        }
        if proto == CastProtocol::Chromecast
            && desired_tv_video != was_tv_video
            && let Some(dev) = self.active_device.lock().await.clone()
        {
            let _ = self
                .connect_device(dev, meta, direct_source, force_live_tap, start_pos_ms)
                .await;
            return;
        }
        let desired_tv_video = if proto == CastProtocol::Dlna && desired_tv_video {
            self.start_tv_pipeline()
        } else {
            self.stop_tv_pipeline();
            false
        };
        let Ok(media) = self
            .ensure_resolved_media(proto, direct_source, force_live_tap, desired_tv_video)
            .await
        else {
            return;
        };
        self.tap.set_mode(true, media.uses_live_tap);
        self.live_tap_mode
            .store(media.uses_live_tap, Ordering::SeqCst);
        let guard = self.active.lock().await;
        if let Some(ref sess) = *guard {
            let _ = sess.load_media(&media, start_pos_ms, &meta).await;
        }
        let mut st = self.status.write().await;
        st.stream_url = media.url;
        st.tv_visuals_active = desired_tv_video;
    }

    pub async fn seek(&self, position_ms: u64) {
        if !self.is_active() {
            return;
        }
        let guard = self.active.lock().await;
        if let Some(ref sess) = *guard {
            let _ = sess.seek(position_ms).await;
        }
    }

    pub async fn set_playing(&self, playing: bool) {
        if !self.is_active() {
            return;
        }
        let desired = if playing { "playing" } else { "paused" };
        {
            let st = self.status.read().await;
            if st.state == desired {
                return;
            }
        }
        let guard = self.active.lock().await;
        if let Some(ref sess) = *guard {
            let _ = sess.set_playing(playing).await;
        }
        let mut st = self.status.write().await;
        st.state = desired.to_owned();
    }

    pub async fn set_volume(&self, volume: f32) {
        let clamped = volume.clamp(0.0, 1.0);
        {
            let mut st = self.status.write().await;
            st.volume = clamped;
        }
        if !self.is_active() {
            return;
        }
        let guard = self.active.lock().await;
        if let Some(ref sess) = *guard {
            let _ = sess.set_volume(clamped).await;
        }
    }

    pub async fn set_muted(&self, muted: bool) {
        {
            let mut st = self.status.write().await;
            st.muted = muted;
        }
        if !self.is_active() {
            return;
        }
        let guard = self.active.lock().await;
        if let Some(ref sess) = *guard {
            let _ = sess.set_muted(muted).await;
        }
    }
}
