use super::tls::AcceptAnyCastCert;
use super::{CastRemoteEvent, CastTrackMetadata};
use rustls::ClientConfig;
use rustls::pki_types::ServerName;
use serde_json::{Value, json};
use std::sync::Arc;
use std::sync::atomic::{AtomicBool, AtomicI64, AtomicU64, Ordering};
use std::time::{Duration, Instant};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpStream;
use tokio::sync::{Mutex, broadcast, mpsc};
use tokio_rustls::TlsConnector;

const NS_CONNECTION: &str = "urn:x-cast:com.google.cast.tp.connection";
const NS_HEARTBEAT: &str = "urn:x-cast:com.google.cast.tp.heartbeat";
const NS_RECEIVER: &str = "urn:x-cast:com.google.cast.receiver";
const NS_MEDIA: &str = "urn:x-cast:com.google.cast.media";

const DEFAULT_MEDIA_RECEIVER_APP_ID: &str = "CC1AD845";
const SENDER_ID: &str = "sender-0";
const RECEIVER_ID: &str = "receiver-0";

#[derive(Debug, Clone)]
struct CastMessage {
    source_id: String,
    destination_id: String,
    namespace: String,
    payload_utf8: String,
}

fn push_varint(mut v: u64, out: &mut Vec<u8>) {
    loop {
        let mut b = (v & 0x7F) as u8;
        v >>= 7;
        if v != 0 {
            b |= 0x80;
        }
        out.push(b);
        if v == 0 {
            break;
        }
    }
}

fn push_string_field(field_num: u32, s: &str, out: &mut Vec<u8>) {
    push_varint(((field_num as u64) << 3) | 2, out);
    push_varint(s.len() as u64, out);
    out.extend_from_slice(s.as_bytes());
}

fn encode_cast_message(msg: &CastMessage) -> Vec<u8> {
    let mut body = Vec::with_capacity(msg.payload_utf8.len() + 96);
    push_varint(1 << 3, &mut body);
    push_varint(0, &mut body);
    push_string_field(2, &msg.source_id, &mut body);
    push_string_field(3, &msg.destination_id, &mut body);
    push_string_field(4, &msg.namespace, &mut body);
    push_varint(5 << 3, &mut body);
    push_varint(0, &mut body);
    push_string_field(6, &msg.payload_utf8, &mut body);

    let mut frame = Vec::with_capacity(4 + body.len());
    frame.extend_from_slice(&(body.len() as u32).to_be_bytes());
    frame.extend_from_slice(&body);
    frame
}

fn read_varint(buf: &[u8], pos: &mut usize) -> Option<u64> {
    let mut val = 0u64;
    let mut shift = 0u32;
    while *pos < buf.len() && shift < 64 {
        let b = buf[*pos];
        *pos += 1;
        val |= u64::from(b & 0x7F) << shift;
        if (b & 0x80) == 0 {
            return Some(val);
        }
        shift += 7;
    }
    None
}

fn decode_cast_message(buf: &[u8]) -> Option<CastMessage> {
    let mut pos = 0usize;
    let mut source_id = String::new();
    let mut destination_id = String::new();
    let mut namespace = String::new();
    let mut payload_utf8 = String::new();

    while pos < buf.len() {
        let tag = read_varint(buf, &mut pos)?;
        let field_num = tag >> 3;
        let wire_type = tag & 0x07;
        match wire_type {
            0 => {
                let _ = read_varint(buf, &mut pos)?;
            }
            2 => {
                let len = read_varint(buf, &mut pos)? as usize;
                if pos + len > buf.len() {
                    return None;
                }
                let slice = &buf[pos..pos + len];
                pos += len;
                match field_num {
                    2 => source_id = String::from_utf8_lossy(slice).into_owned(),
                    3 => destination_id = String::from_utf8_lossy(slice).into_owned(),
                    4 => namespace = String::from_utf8_lossy(slice).into_owned(),
                    6 => payload_utf8 = String::from_utf8_lossy(slice).into_owned(),
                    _ => {}
                }
            }
            5 => {
                if pos + 4 > buf.len() {
                    return None;
                }
                pos += 4;
            }
            1 => {
                if pos + 8 > buf.len() {
                    return None;
                }
                pos += 8;
            }
            _ => return None,
        }
    }

    Some(CastMessage {
        source_id,
        destination_id,
        namespace,
        payload_utf8,
    })
}

#[derive(Debug, Clone)]
pub struct RemotePlaybackClock {
    pub position_ms: u64,
    pub duration_ms: u64,
    pub updated_at: Instant,
    pub playback_rate: f64,
    pub is_playing: bool,
    pub valid: bool,
}

impl Default for RemotePlaybackClock {
    fn default() -> Self {
        Self {
            position_ms: 0,
            duration_ms: 0,
            updated_at: Instant::now(),
            playback_rate: 1.0,
            is_playing: false,
            valid: false,
        }
    }
}

impl RemotePlaybackClock {
    pub fn estimated_position_ms(&self) -> Option<u64> {
        if !self.valid {
            return None;
        }
        if self.is_playing {
            let elapsed = (self.updated_at.elapsed().as_millis() as f64) * self.playback_rate;
            Some(
                self.position_ms
                    .saturating_add(elapsed.max(0.0).round() as u64),
            )
        } else {
            Some(self.position_ms)
        }
    }
}

pub struct ChromecastSession {
    tx: mpsc::UnboundedSender<CastMessage>,
    transport_id: Arc<Mutex<Option<String>>>,
    session_id: Arc<Mutex<Option<String>>>,
    media_session_id: Arc<AtomicI64>,
    remote_clock: Arc<std::sync::Mutex<RemotePlaybackClock>>,
    req_id: Arc<AtomicU64>,
    alive: Arc<AtomicBool>,
    tasks: std::sync::Mutex<Vec<tokio::task::AbortHandle>>,
}

impl Drop for ChromecastSession {
    fn drop(&mut self) {
        self.alive.store(false, Ordering::SeqCst);
        if let Ok(mut guard) = self.tasks.lock() {
            for handle in guard.drain(..) {
                handle.abort();
            }
        }
    }
}

impl ChromecastSession {
    pub async fn connect_and_load(
        host: &str,
        port: u16,
        stream_url: &str,
        content_type: &str,
        is_live: bool,
        start_pos_ms: u64,
        meta: &CastTrackMetadata,
        events_tx: broadcast::Sender<CastRemoteEvent>,
    ) -> Result<Self, String> {
        let provider = Arc::new(rustls::crypto::ring::default_provider());
        let tls_cfg = ClientConfig::builder_with_provider(provider)
            .with_safe_default_protocol_versions()
            .map_err(|e| format!("TLS protocol config error: {e}"))?
            .dangerous()
            .with_custom_certificate_verifier(Arc::new(AcceptAnyCastCert))
            .with_no_client_auth();
        let connector = TlsConnector::from(Arc::new(tls_cfg));

        let addr = format!("{host}:{port}");
        let tcp = tokio::time::timeout(Duration::from_secs(6), TcpStream::connect(&addr))
            .await
            .map_err(|_| format!("Timed out connecting to Chromecast at {addr}"))?
            .map_err(|e| format!("Failed to connect to Chromecast at {addr}: {e}"))?;
        let _ = tcp.set_nodelay(true);

        let server_name = ServerName::try_from(host.to_owned())
            .unwrap_or_else(|_| ServerName::try_from("chromecast.local").unwrap());
        let tls = tokio::time::timeout(Duration::from_secs(6), connector.connect(server_name, tcp))
            .await
            .map_err(|_| "Timed out during Chromecast TLS handshake".to_owned())?
            .map_err(|e| format!("Chromecast TLS handshake failed: {e}"))?;

        let (mut reader, mut writer) = tokio::io::split(tls);
        let (tx, mut rx) = mpsc::unbounded_channel::<CastMessage>();
        let transport_id: Arc<Mutex<Option<String>>> = Arc::new(Mutex::new(None));
        let session_id: Arc<Mutex<Option<String>>> = Arc::new(Mutex::new(None));
        let media_session_id = Arc::new(AtomicI64::new(0));
        let remote_clock = Arc::new(std::sync::Mutex::new(RemotePlaybackClock::default()));
        let req_id = Arc::new(AtomicU64::new(1));
        let alive = Arc::new(AtomicBool::new(true));

        let writer_alive = Arc::clone(&alive);
        let writer_handle = tokio::spawn(async move {
            while let Some(msg) = rx.recv().await {
                let frame = encode_cast_message(&msg);
                if writer.write_all(&frame).await.is_err() {
                    break;
                }
            }
            writer_alive.store(false, Ordering::SeqCst);
        })
        .abort_handle();

        let hb_tx = tx.clone();
        let hb_alive = Arc::clone(&alive);
        let hb_transport = Arc::clone(&transport_id);
        let hb_req = Arc::clone(&req_id);
        let hb_handle = tokio::spawn(async move {
            let mut ticker = tokio::time::interval(Duration::from_millis(1000));
            let mut tick_count: u64 = 0;
            loop {
                ticker.tick().await;
                if !hb_alive.load(Ordering::Relaxed) {
                    break;
                }
                tick_count = tick_count.wrapping_add(1);
                if tick_count.is_multiple_of(5) {
                    let _ = hb_tx.send(CastMessage {
                        source_id: SENDER_ID.to_owned(),
                        destination_id: RECEIVER_ID.to_owned(),
                        namespace: NS_HEARTBEAT.to_owned(),
                        payload_utf8: r#"{"type":"PING"}"#.to_owned(),
                    });
                }
                if let Some(tid) = hb_transport.lock().await.clone() {
                    let rid = hb_req.fetch_add(1, Ordering::Relaxed);
                    let _ = hb_tx.send(CastMessage {
                        source_id: SENDER_ID.to_owned(),
                        destination_id: tid,
                        namespace: NS_MEDIA.to_owned(),
                        payload_utf8: json!({
                            "type": "GET_STATUS",
                            "requestId": rid,
                        })
                        .to_string(),
                    });
                }
            }
        })
        .abort_handle();

        let rd_tx = tx.clone();
        let rd_transport = Arc::clone(&transport_id);
        let rd_session = Arc::clone(&session_id);
        let rd_media_sid = Arc::clone(&media_session_id);
        let rd_clock = Arc::clone(&remote_clock);
        let rd_alive = Arc::clone(&alive);
        let rd_events = events_tx;
        let rd_handle = tokio::spawn(async move {
            let mut len_buf = [0u8; 4];
            let mut had_app = false;
            let mut last_player_state = String::new();
            let mut last_vol_level: Option<f32> = None;
            let mut last_vol_muted: Option<bool> = None;
            loop {
                if reader.read_exact(&mut len_buf).await.is_err() {
                    break;
                }
                let len = u32::from_be_bytes(len_buf) as usize;
                if len == 0 || len > 512 * 1024 {
                    break;
                }
                let mut body = vec![0u8; len];
                if reader.read_exact(&mut body).await.is_err() {
                    break;
                }
                let Some(msg) = decode_cast_message(&body) else {
                    continue;
                };
                if msg.namespace == NS_HEARTBEAT && msg.payload_utf8.contains("\"PING\"") {
                    let _ = rd_tx.send(CastMessage {
                        source_id: SENDER_ID.to_owned(),
                        destination_id: msg.source_id,
                        namespace: NS_HEARTBEAT.to_owned(),
                        payload_utf8: r#"{"type":"PONG"}"#.to_owned(),
                    });
                    continue;
                }
                if let Ok(val) = serde_json::from_str::<Value>(&msg.payload_utf8) {
                    let msg_type = val.get("type").and_then(|v| v.as_str()).unwrap_or("");
                    if msg_type == "RECEIVER_STATUS" {
                        let mut app_active = false;
                        if let Some(apps) = val
                            .pointer("/status/applications")
                            .and_then(|v| v.as_array())
                        {
                            for app in apps {
                                if app.get("appId").and_then(|v| v.as_str())
                                    == Some(DEFAULT_MEDIA_RECEIVER_APP_ID)
                                {
                                    app_active = true;
                                    had_app = true;
                                    if let Some(tid) =
                                        app.get("transportId").and_then(|v| v.as_str())
                                    {
                                        *rd_transport.lock().await = Some(tid.to_owned());
                                    }
                                    if let Some(sid) = app.get("sessionId").and_then(|v| v.as_str())
                                    {
                                        *rd_session.lock().await = Some(sid.to_owned());
                                    }
                                }
                            }
                        }
                        if had_app && !app_active {
                            let _ = rd_events.send(CastRemoteEvent::Disconnected);
                            break;
                        }
                        if let Some(vol) = val.pointer("/status/volume") {
                            let lvl = vol
                                .get("level")
                                .and_then(|v| v.as_f64())
                                .map(|v| (v as f32).clamp(0.0, 1.0));
                            let muted = vol.get("muted").and_then(|v| v.as_bool());
                            if let (Some(l), Some(m)) = (lvl, muted) {
                                let changed = last_vol_level
                                    .is_some_and(|prev| (prev - l).abs() > 0.015)
                                    || last_vol_muted.is_some_and(|prev| prev != m);
                                last_vol_level = Some(l);
                                last_vol_muted = Some(m);
                                if changed {
                                    let _ = rd_events.send(CastRemoteEvent::VolumeChanged {
                                        level: l,
                                        muted: m,
                                    });
                                }
                            }
                        }
                    } else if msg_type == "MEDIA_STATUS"
                        && let Some(st0) = val.pointer("/status/0")
                    {
                        if let Some(msid) = st0.get("mediaSessionId").and_then(|v| v.as_i64()) {
                            rd_media_sid.store(msid, Ordering::SeqCst);
                        }
                        let pstate = st0
                            .get("playerState")
                            .and_then(|v| v.as_str())
                            .unwrap_or("");
                        let rate = st0
                            .get("playbackRate")
                            .and_then(|v| v.as_f64())
                            .filter(|r| r.is_finite() && *r > 0.0)
                            .unwrap_or(1.0);
                        if pstate == "PLAYING" && last_player_state == "PAUSED" {
                            let _ = rd_events.send(CastRemoteEvent::Playing);
                        } else if pstate == "PAUSED" && last_player_state == "PLAYING" {
                            let _ = rd_events.send(CastRemoteEvent::Paused);
                        }
                        if pstate == "PLAYING" || pstate == "PAUSED" {
                            last_player_state = pstate.to_owned();
                        }

                        let remote_dur = st0
                            .pointer("/media/duration")
                            .and_then(|v| v.as_f64())
                            .filter(|d| d.is_finite() && *d > 0.0)
                            .map(|d| (d * 1000.0).round() as u64);
                        if let Some(d_ms) = remote_dur
                            && let Ok(mut clk) = rd_clock.lock()
                        {
                            clk.duration_ms = d_ms;
                        }
                        if let Some(ct) = st0.get("currentTime").and_then(|v| v.as_f64()) {
                            if ct.is_finite() && ct >= 0.0 {
                                let new_ms = (ct * 1000.0).round() as u64;
                                let jumped = if let Ok(clk) = rd_clock.lock() {
                                    clk.valid
                                        && clk
                                            .estimated_position_ms()
                                            .is_some_and(|est| est.abs_diff(new_ms) > 2800)
                                } else {
                                    false
                                };
                                if let Ok(mut clk) = rd_clock.lock() {
                                    clk.position_ms = new_ms;
                                    clk.updated_at = Instant::now();
                                    clk.playback_rate = rate;
                                    clk.is_playing = pstate == "PLAYING";
                                    clk.valid = true;
                                }
                                if jumped && (pstate == "PLAYING" || pstate == "PAUSED") {
                                    let _ = rd_events.send(CastRemoteEvent::Seeked(new_ms));
                                }
                            }
                        } else if !pstate.is_empty()
                            && let Ok(mut clk) = rd_clock.lock()
                        {
                            clk.is_playing = pstate == "PLAYING";
                        }
                    }
                }
            }
            rd_alive.store(false, Ordering::SeqCst);
        })
        .abort_handle();

        let session = Self {
            tx,
            transport_id,
            session_id,
            media_session_id,
            remote_clock,
            req_id,
            alive,
            tasks: std::sync::Mutex::new(vec![writer_handle, hb_handle, rd_handle]),
        };

        session.send_json(RECEIVER_ID, NS_CONNECTION, json!({ "type": "CONNECT" }))?;

        let rid = session.next_req_id();
        session.send_json(
            RECEIVER_ID,
            NS_RECEIVER,
            json!({
                "type": "LAUNCH",
                "appId": DEFAULT_MEDIA_RECEIVER_APP_ID,
                "requestId": rid,
            }),
        )?;

        let deadline = tokio::time::Instant::now() + Duration::from_secs(6);
        let mut tid = None;
        while tokio::time::Instant::now() < deadline {
            if let Some(found) = session.transport_id.lock().await.clone() {
                tid = Some(found);
                break;
            }
            tokio::time::sleep(Duration::from_millis(120)).await;
        }
        let tid = tid.ok_or_else(|| {
            "Chromecast did not launch the Default Media Receiver in time".to_owned()
        })?;

        session.send_json(&tid, NS_CONNECTION, json!({ "type": "CONNECT" }))?;

        session
            .load_media(stream_url, content_type, is_live, start_pos_ms, meta)
            .await?;

        Ok(session)
    }

    pub fn remote_clock(&self) -> Arc<std::sync::Mutex<RemotePlaybackClock>> {
        Arc::clone(&self.remote_clock)
    }

    fn next_req_id(&self) -> u64 {
        self.req_id.fetch_add(1, Ordering::Relaxed)
    }

    fn send_json(&self, dest: &str, namespace: &str, payload: Value) -> Result<(), String> {
        if !self.alive.load(Ordering::Relaxed) {
            return Err("Chromecast connection is closed".to_owned());
        }
        self.tx
            .send(CastMessage {
                source_id: SENDER_ID.to_owned(),
                destination_id: dest.to_owned(),
                namespace: namespace.to_owned(),
                payload_utf8: payload.to_string(),
            })
            .map_err(|_| "Chromecast channel closed".to_owned())
    }

    pub async fn load_media(
        &self,
        stream_url: &str,
        content_type: &str,
        is_live: bool,
        start_pos_ms: u64,
        meta: &CastTrackMetadata,
    ) -> Result<(), String> {
        let Some(tid) = self.transport_id.lock().await.clone() else {
            return Err("Chromecast receiver transport not ready".to_owned());
        };
        if let Ok(mut clk) = self.remote_clock.lock() {
            clk.position_ms = start_pos_ms;
            clk.updated_at = Instant::now();
            clk.is_playing = false;
            clk.valid = !is_live;
        }
        let rid = self.next_req_id();
        let mut images = Vec::new();
        if !meta.artwork_url.trim().is_empty() {
            images.push(json!({ "url": meta.artwork_url }));
        }
        let title = if meta.title.trim().is_empty() {
            "AMuseic"
        } else {
            meta.title.as_str()
        };
        let metadata = if meta.is_video {
            json!({
                "metadataType": 0,
                "title": title,
                "subtitle": meta.artist,
                "images": images,
            })
        } else {
            json!({
                "metadataType": 3,
                "title": title,
                "artist": meta.artist,
                "albumName": meta.album,
                "images": images,
            })
        };
        let mut media_obj = json!({
            "contentId": stream_url,
            "contentType": content_type,
            "streamType": if is_live { "LIVE" } else { "BUFFERED" },
            "metadata": metadata,
        });
        if content_type == "application/vnd.apple.mpegurl" {
            media_obj["hlsSegmentFormat"] = json!("fmp4");
            if meta.is_video {
                media_obj["hlsVideoSegmentFormat"] = json!("fmp4");
            }
        }
        let mut payload = json!({
            "type": "LOAD",
            "requestId": rid,
            "autoplay": true,
            "media": media_obj,
        });
        if !is_live && start_pos_ms > 0 {
            payload["currentTime"] = json!((start_pos_ms as f64) / 1000.0);
        }
        self.send_json(&tid, NS_MEDIA, payload)
    }

    pub async fn seek(&self, position_ms: u64) -> Result<(), String> {
        let Some(tid) = self.transport_id.lock().await.clone() else {
            return Ok(());
        };
        let msid = self.media_session_id.load(Ordering::Relaxed);
        if msid == 0 {
            return Ok(());
        }
        if let Ok(mut clk) = self.remote_clock.lock() {
            clk.position_ms = position_ms;
            clk.updated_at = Instant::now();
        }
        let rid = self.next_req_id();
        self.send_json(
            &tid,
            NS_MEDIA,
            json!({
                "type": "SEEK",
                "requestId": rid,
                "mediaSessionId": msid,
                "currentTime": (position_ms as f64) / 1000.0,
                "resumeState": "PLAYBACK_START",
            }),
        )
    }

    pub async fn set_playing(&self, playing: bool) -> Result<(), String> {
        let Some(tid) = self.transport_id.lock().await.clone() else {
            return Ok(());
        };
        let msid = self.media_session_id.load(Ordering::Relaxed);
        if msid == 0 {
            return Ok(());
        }
        let rid = self.next_req_id();
        self.send_json(
            &tid,
            NS_MEDIA,
            json!({
                "type": if playing { "PLAY" } else { "PAUSE" },
                "requestId": rid,
                "mediaSessionId": msid,
            }),
        )
    }

    pub async fn set_volume(&self, level: f32) -> Result<(), String> {
        let rid = self.next_req_id();
        self.send_json(
            RECEIVER_ID,
            NS_RECEIVER,
            json!({
                "type": "SET_VOLUME",
                "requestId": rid,
                "volume": { "level": level.clamp(0.0, 1.0) }
            }),
        )
    }

    pub async fn set_muted(&self, muted: bool) -> Result<(), String> {
        let rid = self.next_req_id();
        self.send_json(
            RECEIVER_ID,
            NS_RECEIVER,
            json!({
                "type": "SET_VOLUME",
                "requestId": rid,
                "volume": { "muted": muted }
            }),
        )
    }

    pub async fn disconnect(&self) {
        if let Some(sid) = self.session_id.lock().await.clone() {
            let rid = self.next_req_id();
            let _ = self.send_json(
                RECEIVER_ID,
                NS_RECEIVER,
                json!({
                    "type": "STOP",
                    "requestId": rid,
                    "sessionId": sid,
                }),
            );
        }
        if let Some(tid) = self.transport_id.lock().await.clone() {
            let _ = self.send_json(&tid, NS_CONNECTION, json!({ "type": "CLOSE" }));
        }
        let _ = self.send_json(RECEIVER_ID, NS_CONNECTION, json!({ "type": "CLOSE" }));
        self.alive.store(false, Ordering::SeqCst);
        tokio::time::sleep(Duration::from_millis(120)).await;
        if let Ok(mut guard) = self.tasks.lock() {
            for handle in guard.drain(..) {
                handle.abort();
            }
        }
    }
}
