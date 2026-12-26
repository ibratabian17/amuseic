use super::CastVideoConfig;
use super::audio_server::CastAudioTap;
use super::tls::AcceptAnyCastCert;
#[cfg(not(any(target_os = "macos", target_os = "windows")))]
use super::tv_ffmpeg::{detect_best_h264_encoder, find_ffmpeg};
use aes::Aes128;
use aes::cipher::{KeyIvInit, StreamCipher};
use rustls::ClientConfig;
use rustls::pki_types::ServerName;
use serde_json::{Value, json};
use std::collections::VecDeque;
#[cfg(not(any(target_os = "macos", target_os = "windows")))]
use std::io::{Read, Write};
use std::net::UdpSocket;
use std::process::Child;
#[cfg(not(any(target_os = "macos", target_os = "windows")))]
use std::process::{Command, Stdio};
use std::sync::atomic::{AtomicBool, AtomicU32, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpStream;
use tokio::sync::mpsc;
use tokio_rustls::TlsConnector;

#[cfg(target_os = "windows")]
use std::os::windows::process::CommandExt;

#[cfg(any(target_os = "macos", target_os = "windows"))]
unsafe extern "C" {
    fn amuseic_hw_h264_create(
        width: i32,
        height: i32,
        fps: i32,
        bitrate: i32,
        cb: extern "C" fn(*mut std::ffi::c_void, *const u8, usize, bool, i64),
        userdata: *mut std::ffi::c_void,
    ) -> *mut std::ffi::c_void;
    fn amuseic_hw_h264_encode_frame(
        handle: *mut std::ffi::c_void,
        rgba: *const u8,
        len: usize,
        pts_us: i64,
    ) -> i32;
    fn amuseic_hw_h264_destroy(handle: *mut std::ffi::c_void);

    fn amuseic_hw_aac_create(bitrate: i32) -> *mut std::ffi::c_void;
    fn amuseic_hw_aac_encode_1024(
        handle: *mut std::ffi::c_void,
        pcm_1024_stereo: *const i16,
        out_buf: *mut u8,
        out_cap: u32,
    ) -> i32;
    fn amuseic_hw_aac_destroy(handle: *mut std::ffi::c_void);
}

#[cfg(any(target_os = "macos", target_os = "windows"))]
struct MacosVideoCbCtx {
    udp: Arc<UdpSocket>,
    stats: Arc<StreamStats>,
    ring: Arc<RetransmitBuffer>,
    video_key: [u8; 16],
    video_iv_mask: [u8; 16],
    seq_num: u16,
    frame_id: u32,
}

#[cfg(any(target_os = "macos", target_os = "windows"))]
extern "C" fn macos_h264_on_frame(
    userdata: *mut std::ffi::c_void,
    data: *const u8,
    len: usize,
    is_key: bool,
    pts_us: i64,
) {
    if userdata.is_null() || data.is_null() || len == 0 {
        return;
    }
    let ctx = unsafe { &mut *(userdata as *mut MacosVideoCbCtx) };
    let mut h264 = unsafe { std::slice::from_raw_parts(data, len) }.to_vec();
    let rtp_ts = ((pts_us.max(0) as u64).saturating_mul(90_000) / 1_000_000) as u32;

    encrypt_cast_frame(&ctx.video_key, &ctx.video_iv_mask, ctx.frame_id, &mut h264);
    let fid = (ctx.frame_id & 0xFF) as u8;
    let ref_fid = if is_key || ctx.frame_id == 0 {
        fid
    } else {
        ((ctx.frame_id - 1) & 0xFF) as u8
    };

    let num_chunks = h264.len().div_ceil(MAX_VIDEO_CHUNK);
    let max_pkt_id = num_chunks.saturating_sub(1) as u16;
    let mut sent_pkts = Vec::with_capacity(num_chunks);

    for (idx, chunk) in h264.chunks(MAX_VIDEO_CHUNK).enumerate() {
        let pkt_id = idx as u16;
        let is_last = pkt_id == max_pkt_id;
        let pkt = build_cast_rtp_packet(
            VIDEO_PT,
            is_last,
            ctx.seq_num,
            rtp_ts,
            VIDEO_SSRC,
            is_key,
            fid,
            pkt_id,
            max_pkt_id,
            ref_fid,
            is_key && pkt_id == 0,
            chunk,
        );
        let _ = ctx.udp.send(&pkt);
        sent_pkts.push(pkt);
        ctx.seq_num = ctx.seq_num.wrapping_add(1);
        ctx.stats.pkt_count.fetch_add(1, Ordering::Relaxed);
        ctx.stats
            .octet_count
            .fetch_add(chunk.len() as u32, Ordering::Relaxed);
    }

    ctx.ring.record_frame(ctx.frame_id, sent_pkts);
    ctx.frame_id = ctx.frame_id.wrapping_add(1);
    ctx.stats.record_sr_point(pts_us.max(0) as u64, rtp_ts);
}

const NS_CONNECTION: &str = "urn:x-cast:com.google.cast.tp.connection";
const NS_HEARTBEAT: &str = "urn:x-cast:com.google.cast.tp.heartbeat";
const NS_RECEIVER: &str = "urn:x-cast:com.google.cast.receiver";
const NS_WEBRTC: &str = "urn:x-cast:com.google.cast.webrtc";

const MIRRORING_APP_ID: &str = "0F5096E8";
const SENDER_ID: &str = "sender-0";
const RECEIVER_ID: &str = "receiver-0";

const AUDIO_SSRC: u32 = 100_001;
const VIDEO_SSRC: u32 = 600_001;
const AUDIO_PT: u8 = 127;
const VIDEO_PT: u8 = 96;

const MAX_VIDEO_CHUNK: usize = 1200;

#[derive(Debug, Clone)]
struct CastMsg {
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

fn encode_cast_msg(msg: &CastMsg) -> Vec<u8> {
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

fn decode_cast_msg(buf: &[u8]) -> Option<CastMsg> {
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

    Some(CastMsg {
        source_id,
        destination_id,
        namespace,
        payload_utf8,
    })
}

async fn read_tls_msg<R: tokio::io::AsyncRead + Unpin>(reader: &mut R) -> Result<CastMsg, String> {
    let mut len_buf = [0u8; 4];
    reader
        .read_exact(&mut len_buf)
        .await
        .map_err(|e| format!("cast mirroring read length error: {e}"))?;
    let len = u32::from_be_bytes(len_buf) as usize;
    if len == 0 || len > 512 * 1024 {
        return Err(format!("invalid cast mirroring frame length: {len}"));
    }
    let mut body = vec![0u8; len];
    reader
        .read_exact(&mut body)
        .await
        .map_err(|e| format!("cast mirroring read body error: {e}"))?;
    decode_cast_msg(&body).ok_or_else(|| "failed to decode cast mirroring protobuf".to_owned())
}

fn generate_key_pair(salt: u64) -> ([u8; 16], [u8; 16]) {
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_nanos() as u64;
    let mut state = nanos ^ salt.wrapping_mul(0x9E37_79B9_7F4A_7C15);
    let mut next_u64 = || {
        state ^= state << 13;
        state ^= state >> 7;
        state ^= state << 17;
        state
    };
    let mut key = [0u8; 16];
    let mut mask = [0u8; 16];
    key[0..8].copy_from_slice(&next_u64().to_be_bytes());
    key[8..16].copy_from_slice(&next_u64().to_be_bytes());
    mask[0..8].copy_from_slice(&next_u64().to_be_bytes());
    mask[8..16].copy_from_slice(&next_u64().to_be_bytes());
    (key, mask)
}

fn to_hex_16(bytes: &[u8; 16]) -> String {
    let mut s = String::with_capacity(32);
    for b in bytes {
        use std::fmt::Write;
        let _ = write!(&mut s, "{b:02x}");
    }
    s
}

fn encrypt_cast_frame(key: &[u8; 16], iv_mask: &[u8; 16], frame_id: u32, payload: &mut [u8]) {
    let mut iv = *iv_mask;
    let fid = frame_id.to_be_bytes();
    iv[8] ^= fid[0];
    iv[9] ^= fid[1];
    iv[10] ^= fid[2];
    iv[11] ^= fid[3];
    let mut cipher = ctr::Ctr128BE::<Aes128>::new(key.into(), &iv.into());
    cipher.apply_keystream(payload);
}

fn build_rtcp_sr_at(
    ssrc: u32,
    start_unix: Duration,
    ref_us: u64,
    rtp_ts: u32,
    pkt_count: u32,
    octet_count: u32,
) -> [u8; 28] {
    let dur = start_unix + Duration::from_micros(ref_us);
    let ntp_sec = (dur.as_secs() + 2_208_988_800) as u32;
    let ntp_frac = (((dur.subsec_nanos() as u64) << 32) / 1_000_000_000) as u32;

    let mut pkt = [0u8; 28];
    pkt[0] = 0x80;
    pkt[1] = 200;
    pkt[2..4].copy_from_slice(&6u16.to_be_bytes());
    pkt[4..8].copy_from_slice(&ssrc.to_be_bytes());
    pkt[8..12].copy_from_slice(&ntp_sec.to_be_bytes());
    pkt[12..16].copy_from_slice(&ntp_frac.to_be_bytes());
    pkt[16..20].copy_from_slice(&rtp_ts.to_be_bytes());
    pkt[20..24].copy_from_slice(&pkt_count.to_be_bytes());
    pkt[24..28].copy_from_slice(&octet_count.to_be_bytes());
    pkt
}

fn build_cast_rtp_packet(
    pt: u8,
    marker: bool,
    seq_num: u16,
    rtp_ts: u32,
    ssrc: u32,
    is_key: bool,
    frame_id: u8,
    packet_id: u16,
    max_packet_id: u16,
    ref_frame_id: u8,
    include_latency_ext: bool,
    payload: &[u8],
) -> Vec<u8> {
    let cast_hdr_len = if include_latency_ext { 11 } else { 7 };
    let mut pkt = Vec::with_capacity(12 + cast_hdr_len + payload.len());

    pkt.push(0x80);
    pkt.push(if marker { pt | 0x80 } else { pt & 0x7F });
    pkt.extend_from_slice(&seq_num.to_be_bytes());
    pkt.extend_from_slice(&rtp_ts.to_be_bytes());
    pkt.extend_from_slice(&ssrc.to_be_bytes());

    let flags =
        (if is_key { 0x80 } else { 0x00 }) | 0x40 | (if include_latency_ext { 0x01 } else { 0x00 });
    pkt.push(flags);
    pkt.push(frame_id);
    pkt.extend_from_slice(&packet_id.to_be_bytes());
    pkt.extend_from_slice(&max_packet_id.to_be_bytes());
    pkt.push(ref_frame_id);
    if include_latency_ext {
        pkt.extend_from_slice(&[0x04, 0x02, 0x01, 0x90]);
    }
    pkt.extend_from_slice(payload);
    pkt
}

struct StreamStats {
    ref_us: AtomicU64,
    rtp_ts: AtomicU32,
    has_sr_point: AtomicBool,
    pkt_count: AtomicU32,
    octet_count: AtomicU32,
}

impl StreamStats {
    fn new() -> Self {
        Self {
            ref_us: AtomicU64::new(0),
            rtp_ts: AtomicU32::new(0),
            has_sr_point: AtomicBool::new(false),
            pkt_count: AtomicU32::new(0),
            octet_count: AtomicU32::new(0),
        }
    }

    #[cfg(any(target_os = "macos", target_os = "windows"))]
    fn record_sr_point(&self, ref_us: u64, rtp_ts: u32) {
        self.ref_us.store(ref_us, Ordering::Relaxed);
        self.rtp_ts.store(rtp_ts, Ordering::Relaxed);
        self.has_sr_point.store(true, Ordering::Release);
    }
}

#[cfg(not(any(target_os = "macos", target_os = "windows")))]
fn is_h264_idr(au: &[u8]) -> bool {
    let mut i = 0usize;
    while i + 4 < au.len() {
        if au[i] == 0 && au[i + 1] == 0 {
            if au[i + 2] == 1 {
                let nal_type = au[i + 3] & 0x1F;
                if nal_type == 5 {
                    return true;
                }
                i += 4;
                continue;
            } else if i + 5 <= au.len() && au[i + 2] == 0 && au[i + 3] == 1 {
                let nal_type = au[i + 4] & 0x1F;
                if nal_type == 5 {
                    return true;
                }
                i += 5;
                continue;
            }
        }
        i += 1;
    }
    false
}

#[cfg(not(any(target_os = "macos", target_os = "windows")))]
fn find_aud_start(buf: &[u8], from: usize) -> Option<usize> {
    if buf.len() < from + 5 {
        return None;
    }
    buf[from..]
        .windows(5)
        .position(|w| w == [0x00, 0x00, 0x00, 0x01, 0x09])
        .map(|rel| from + rel)
}

struct StereoResampler48k {
    prev_l: f32,
    prev_r: f32,
    frac: f64,
}

impl StereoResampler48k {
    fn new() -> Self {
        Self {
            prev_l: 0.0,
            prev_r: 0.0,
            frac: 0.0,
        }
    }

    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
    fn resample_to_le_bytes(&mut self, input: &[i16], src_rate: u32, out: &mut Vec<u8>) {
        let frames = input.len() / 2;
        if frames == 0 {
            return;
        }
        if src_rate == 48_000 {
            out.reserve(frames * 4);
            for &s in &input[..frames * 2] {
                out.extend_from_slice(&s.to_le_bytes());
            }
            self.prev_l = input[(frames - 1) * 2] as f32;
            self.prev_r = input[(frames - 1) * 2 + 1] as f32;
            self.frac = 0.0;
            return;
        }

        let step = (src_rate as f64) / 48_000.0;
        let est_out = ((frames as f64) / step).ceil() as usize + 4;
        out.reserve(est_out * 4);

        let mut pos = self.frac;
        let frames_f = frames as f64;
        while pos < frames_f {
            let idx = pos.floor() as isize;
            let t = (pos - idx as f64) as f32;
            let (l0, r0) = if idx < 0 {
                (self.prev_l, self.prev_r)
            } else {
                let u = (idx as usize).min(frames - 1);
                (input[u * 2] as f32, input[u * 2 + 1] as f32)
            };
            let (l1, r1) = if idx + 1 < 0 {
                (self.prev_l, self.prev_r)
            } else {
                let u = ((idx + 1) as usize).min(frames - 1);
                (input[u * 2] as f32, input[u * 2 + 1] as f32)
            };
            let l = (l0 + (l1 - l0) * t).clamp(-32768.0, 32767.0) as i16;
            let r = (r0 + (r1 - r0) * t).clamp(-32768.0, 32767.0) as i16;
            out.extend_from_slice(&l.to_le_bytes());
            out.extend_from_slice(&r.to_le_bytes());
            pos += step;
        }
        self.prev_l = input[(frames - 1) * 2] as f32;
        self.prev_r = input[(frames - 1) * 2 + 1] as f32;
        self.frac = pos - frames_f;
    }

    #[cfg(any(target_os = "macos", target_os = "windows"))]
    fn resample_to_i16(&mut self, input: &[i16], src_rate: u32, out: &mut Vec<i16>) {
        let frames = input.len() / 2;
        if frames == 0 {
            return;
        }
        if src_rate == 48_000 {
            out.extend_from_slice(&input[..frames * 2]);
            self.prev_l = input[(frames - 1) * 2] as f32;
            self.prev_r = input[(frames - 1) * 2 + 1] as f32;
            self.frac = 0.0;
            return;
        }
        let step = (src_rate as f64) / 48_000.0;
        let est_out = ((frames as f64) / step).ceil() as usize + 4;
        out.reserve(est_out * 2);
        let mut pos = self.frac;
        let frames_f = frames as f64;
        while pos < frames_f {
            let idx = pos.floor() as isize;
            let t = (pos - idx as f64) as f32;
            let (l0, r0) = if idx < 0 {
                (self.prev_l, self.prev_r)
            } else {
                let u = (idx as usize).min(frames - 1);
                (input[u * 2] as f32, input[u * 2 + 1] as f32)
            };
            let (l1, r1) = if idx + 1 < 0 {
                (self.prev_l, self.prev_r)
            } else {
                let u = ((idx + 1) as usize).min(frames - 1);
                (input[u * 2] as f32, input[u * 2 + 1] as f32)
            };
            out.push((l0 + (l1 - l0) * t).clamp(-32768.0, 32767.0) as i16);
            out.push((r0 + (r1 - r0) * t).clamp(-32768.0, 32767.0) as i16);
            pos += step;
        }
        self.prev_l = input[(frames - 1) * 2] as f32;
        self.prev_r = input[(frames - 1) * 2 + 1] as f32;
        self.frac = pos - frames_f;
    }
}

const RETRANSMIT_RING_FRAMES: usize = 160;
const ALL_PACKETS_LOST: u16 = 0xFFFF;

struct RetransmitBuffer {
    frames: Mutex<VecDeque<(u32, Vec<Vec<u8>>)>>,
}

impl RetransmitBuffer {
    fn new() -> Self {
        Self {
            frames: Mutex::new(VecDeque::with_capacity(RETRANSMIT_RING_FRAMES + 1)),
        }
    }

    fn record_frame(&self, frame_id: u32, packets: Vec<Vec<u8>>) {
        if let Ok(mut q) = self.frames.lock() {
            if q.len() >= RETRANSMIT_RING_FRAMES {
                q.pop_front();
            }
            q.push_back((frame_id, packets));
        }
    }

    fn resend(&self, udp: &UdpSocket, truncated_fid: u8, packet_id: u16, bitmask: u8) -> u32 {
        let mut sent = 0u32;
        if let Ok(q) = self.frames.lock()
            && let Some((_, pkts)) = q
                .iter()
                .rev()
                .find(|(fid, _)| (*fid & 0xFF) as u8 == truncated_fid)
        {
            if packet_id == ALL_PACKETS_LOST {
                for pkt in pkts {
                    if udp.send(pkt).is_ok() {
                        sent += 1;
                    }
                }
            } else {
                if let Some(pkt) = pkts.get(packet_id as usize)
                    && udp.send(pkt).is_ok()
                {
                    sent += 1;
                }
                let mut bits = bitmask;
                let mut pid = packet_id;
                while bits != 0 {
                    pid = pid.wrapping_add(1);
                    if (bits & 1) != 0
                        && let Some(pkt) = pkts.get(pid as usize)
                        && udp.send(pkt).is_ok()
                    {
                        sent += 1;
                    }
                    bits >>= 1;
                }
            }
        }
        sent
    }
}

fn handle_incoming_rtcp(
    buf: &[u8],
    udp: &UdpSocket,
    audio_ring: &RetransmitBuffer,
    video_ring: &RetransmitBuffer,
) -> (u32, u32) {
    let mut pos = 0usize;
    let mut resent = 0u32;
    let mut acks = 0u32;

    while pos + 4 <= buf.len() {
        let b0 = buf[pos];
        if (b0 >> 5) != 0b100 {
            break;
        }
        let subtype = b0 & 0x1F;
        let pt = buf[pos + 1];
        let words = u16::from_be_bytes([buf[pos + 2], buf[pos + 3]]) as usize;
        let payload_len = words * 4;
        pos += 4;
        if pos + payload_len > buf.len() {
            break;
        }
        let chunk = &buf[pos..pos + payload_len];
        pos += payload_len;

        if pt == 206 && subtype == 15 && chunk.len() >= 16 && &chunk[8..12] == b"CAST" {
            let sender_ssrc = u32::from_be_bytes([chunk[4], chunk[5], chunk[6], chunk[7]]);
            let loss_count = chunk[13] as usize;
            acks += 1;

            let ring = if sender_ssrc == VIDEO_SSRC {
                Some(video_ring)
            } else if sender_ssrc == AUDIO_SSRC {
                Some(audio_ring)
            } else {
                None
            };

            if let Some(ring) = ring {
                let mut lp = 16usize;
                for _ in 0..loss_count {
                    if lp + 4 > chunk.len() {
                        break;
                    }
                    let tfid = chunk[lp];
                    let pid = u16::from_be_bytes([chunk[lp + 1], chunk[lp + 2]]);
                    let mask = chunk[lp + 3];
                    lp += 4;
                    resent += ring.resend(udp, tfid, pid, mask);
                }
            }
        }
    }
    (resent, acks)
}

pub struct CastMirroringSession {
    tx: mpsc::UnboundedSender<CastMsg>,
    session_id: String,
    transport_id: String,
    stop: Arc<AtomicBool>,
    latest_frame: Arc<Mutex<(Vec<u8>, Instant)>>,
    qml_frames: Arc<AtomicU32>,
    children: Arc<Mutex<Vec<Child>>>,
    width: u32,
    height: u32,
    frame_bytes: usize,
}

impl CastMirroringSession {
    pub async fn connect_and_start(
        host: &str,
        port: u16,
        tap: Arc<CastAudioTap>,
        cfg: CastVideoConfig,
    ) -> Result<Self, String> {
        let tv_width = cfg.width;
        let tv_height = cfg.height;
        let tv_fps = cfg.fps;
        let bitrate_kbps = cfg.bitrate_kbps;
        #[cfg(any(target_os = "macos", target_os = "windows"))]
        let bitrate_bps = (bitrate_kbps as i32).saturating_mul(1000);
        let frame_bytes = cfg.frame_bytes();
        #[cfg(not(any(target_os = "macos", target_os = "windows")))]
        let ffmpeg = find_ffmpeg().ok_or_else(|| {
            "FFmpeg is required on this system for Chromecast Mirroring mode.".to_owned()
        })?;

        let tcp = tokio::time::timeout(Duration::from_secs(6), TcpStream::connect((host, port)))
            .await
            .map_err(|_| format!("Timed out connecting to Chromecast {host}:{port}"))?
            .map_err(|e| format!("Chromecast TCP error: {e}"))?;
        let _ = tcp.set_nodelay(true);

        let tls_cfg = ClientConfig::builder()
            .dangerous()
            .with_custom_certificate_verifier(Arc::new(AcceptAnyCastCert))
            .with_no_client_auth();
        let connector = TlsConnector::from(Arc::new(tls_cfg));
        let server_name = ServerName::try_from("chromecast.local")
            .map_err(|e| format!("invalid TLS SNI: {e}"))?;
        let tls = tokio::time::timeout(Duration::from_secs(6), connector.connect(server_name, tcp))
            .await
            .map_err(|_| "Chromecast TLS handshake timed out".to_owned())?
            .map_err(|e| format!("Chromecast TLS error: {e}"))?;

        let (mut reader, mut writer) = tokio::io::split(tls);
        let (tx, mut rx) = mpsc::unbounded_channel::<CastMsg>();

        tokio::spawn(async move {
            while let Some(msg) = rx.recv().await {
                let bytes = encode_cast_msg(&msg);
                if writer.write_all(&bytes).await.is_err() {
                    break;
                }
                let _ = writer.flush().await;
            }
        });

        let send = |dest: &str, ns: &str, payload: Value| {
            let _ = tx.send(CastMsg {
                source_id: SENDER_ID.to_owned(),
                destination_id: dest.to_owned(),
                namespace: ns.to_owned(),
                payload_utf8: payload.to_string(),
            });
        };

        send(RECEIVER_ID, NS_CONNECTION, json!({ "type": "CONNECT" }));
        send(
            RECEIVER_ID,
            NS_RECEIVER,
            json!({
                "type": "LAUNCH",
                "requestId": 1,
                "appId": MIRRORING_APP_ID
            }),
        );

        let mut session_id = String::new();
        let mut transport_id = String::new();
        let deadline = Instant::now() + Duration::from_secs(10);
        while Instant::now() < deadline {
            let remaining = deadline.saturating_duration_since(Instant::now());
            let msg = tokio::time::timeout(remaining, read_tls_msg(&mut reader))
                .await
                .map_err(|_| "Timed out launching Chromecast Mirroring app".to_owned())??;

            if msg.namespace == NS_HEARTBEAT && msg.payload_utf8.contains("PING") {
                send(RECEIVER_ID, NS_HEARTBEAT, json!({ "type": "PONG" }));
                continue;
            }
            if msg.namespace == NS_RECEIVER {
                if let Ok(v) = serde_json::from_str::<Value>(&msg.payload_utf8) {
                    if v.get("type").and_then(|t| t.as_str()) == Some("LAUNCH_ERROR") {
                        return Err(format!(
                            "Chromecast rejected Mirroring launch: {}",
                            v.get("reason")
                                .and_then(|r| r.as_str())
                                .unwrap_or("unknown")
                        ));
                    }
                    if let Some(apps) = v.pointer("/status/applications").and_then(|a| a.as_array())
                    {
                        for app in apps {
                            if app.get("appId").and_then(|a| a.as_str()) == Some(MIRRORING_APP_ID)
                                && let (Some(sid), Some(tid)) = (
                                    app.get("sessionId").and_then(|s| s.as_str()),
                                    app.get("transportId").and_then(|s| s.as_str()),
                                )
                            {
                                session_id = sid.to_owned();
                                transport_id = tid.to_owned();
                                break;
                            }
                        }
                    }
                }
                if !transport_id.is_empty() {
                    break;
                }
            }
        }
        if transport_id.is_empty() {
            return Err("Chromecast Mirroring app did not report a transportId".to_owned());
        }

        let (audio_key, audio_iv_mask) = generate_key_pair(0xA11D_1001);
        let (video_key, video_iv_mask) = generate_key_pair(0x71DE_0002);
        eprintln!(
            "[amuseic-cast-mirroring] launched 0F5096E8 (session={session_id}, transport={transport_id}), sending OFFER..."
        );
        send(&transport_id, NS_CONNECTION, json!({ "type": "CONNECT" }));
        send(
            &transport_id,
            NS_WEBRTC,
            json!({
                "type": "OFFER",
                "seqNum": 2,
                "offer": {
                    "castMode": "mirroring",
                    "receiverGetStatus": true,
                    "supportedStreams": [
                        {
                            "index": 0,
                            "type": "audio_source",
                            "codecName": if cfg!(any(target_os = "macos", target_os = "windows")) { "aac" } else { "opus" },
                            "rtpProfile": "cast",
                            "rtpPayloadType": AUDIO_PT,
                            "ssrc": AUDIO_SSRC,
                            "storeTime": 400,
                            "targetDelay": 400,
                            "bitRate": 128000,
                            "sampleRate": 48000,
                            "timeBase": "1/48000",
                            "channels": 2,
                            "aesKey": to_hex_16(&audio_key),
                            "aesIvMask": to_hex_16(&audio_iv_mask),
                            "receiverRtcpEventLog": false
                        },
                        {
                            "index": 1,
                            "type": "video_source",
                            "codecName": "h264",
                            "profile": "high",
                            "level": if tv_width >= 1920 && tv_fps >= 50 { "4.2" } else { "4" },
                            "rtpProfile": "cast",
                            "rtpPayloadType": VIDEO_PT,
                            "ssrc": VIDEO_SSRC,
                            "maxBitRate": (u64::from(bitrate_kbps) * 1200).max(8_000_000),
                            "maxFrameRate": format!("{}/1000", tv_fps * 1000),
                            "renderMode": "video",
                            "resolutions": [{ "width": tv_width, "height": tv_height }],
                            "targetDelay": 400,
                            "timeBase": "1/90000",
                            "aesKey": to_hex_16(&video_key),
                            "aesIvMask": to_hex_16(&video_iv_mask),
                            "receiverRtcpEventLog": false
                        }
                    ]
                }
            }),
        );

        let mut udp_port: u16 = 0;
        let offer_deadline = Instant::now() + Duration::from_secs(8);
        while Instant::now() < offer_deadline {
            let remaining = offer_deadline.saturating_duration_since(Instant::now());
            let msg = tokio::time::timeout(remaining, read_tls_msg(&mut reader))
                .await
                .map_err(|_| "Timed out waiting for Chromecast Mirroring ANSWER".to_owned())??;

            if msg.namespace == NS_HEARTBEAT && msg.payload_utf8.contains("PING") {
                send(RECEIVER_ID, NS_HEARTBEAT, json!({ "type": "PONG" }));
                continue;
            }
            if msg.namespace == NS_WEBRTC
                && let Ok(v) = serde_json::from_str::<Value>(&msg.payload_utf8)
                && v.get("type").and_then(|t| t.as_str()) == Some("ANSWER")
            {
                if let Some(p) = v.pointer("/answer/udpPort").and_then(|u| u.as_u64()) {
                    udp_port = p as u16;
                    eprintln!(
                        "[amuseic-cast-mirroring] ANSWER accepted, udpPort={udp_port}, raw={v}"
                    );
                    break;
                }
                if v.get("result").and_then(|r| r.as_str()) == Some("error") {
                    return Err(format!("Chromecast Mirroring ANSWER error: {v}"));
                }
            }
        }
        if udp_port == 0 {
            return Err("Chromecast Mirroring ANSWER did not return a UDP port".to_owned());
        }

        let stop = Arc::new(AtomicBool::new(false));
        let hb_tx = tx.clone();
        let hb_stop = Arc::clone(&stop);
        tokio::spawn(async move {
            let mut ping_interval = tokio::time::interval(Duration::from_secs(5));
            loop {
                if hb_stop.load(Ordering::Relaxed) {
                    break;
                }
                tokio::select! {
                    _ = ping_interval.tick() => {
                        let _ = hb_tx.send(CastMsg {
                            source_id: SENDER_ID.to_owned(),
                            destination_id: RECEIVER_ID.to_owned(),
                            namespace: NS_HEARTBEAT.to_owned(),
                            payload_utf8: json!({ "type": "PING" }).to_string(),
                        });
                    }
                    res = read_tls_msg(&mut reader) => {
                        match res {
                            Ok(msg) => {
                                if msg.namespace == NS_HEARTBEAT && msg.payload_utf8.contains("PING") {
                                    let _ = hb_tx.send(CastMsg {
                                        source_id: SENDER_ID.to_owned(),
                                        destination_id: RECEIVER_ID.to_owned(),
                                        namespace: NS_HEARTBEAT.to_owned(),
                                        payload_utf8: json!({ "type": "PONG" }).to_string(),
                                    });
                                }
                            }
                            Err(_) => break,
                        }
                    }
                }
            }
        });

        let udp = UdpSocket::bind("0.0.0.0:0")
            .map_err(|e| format!("failed to bind mirroring UDP socket: {e}"))?;
        udp.connect((host, udp_port))
            .map_err(|e| format!("failed to connect mirroring UDP socket: {e}"))?;
        let udp = Arc::new(udp);

        let mut initial_frame = vec![0u8; frame_bytes];
        for px in initial_frame.as_chunks_mut::<4>().0 {
            px[0] = 14;
            px[1] = 14;
            px[2] = 20;
            px[3] = 255;
        }
        let latest_frame = Arc::new(Mutex::new((initial_frame, Instant::now())));
        let qml_frames = Arc::new(AtomicU32::new(0));
        let children: Arc<Mutex<Vec<Child>>> = Arc::new(Mutex::new(Vec::new()));
        let audio_stats = Arc::new(StreamStats::new());
        let video_stats = Arc::new(StreamStats::new());
        let audio_ring = Arc::new(RetransmitBuffer::new());
        let video_ring = Arc::new(RetransmitBuffer::new());

        tap.clear();
        let session_start = Instant::now();
        let start_unix = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default();
        let _ = udp.send(&build_rtcp_sr_at(AUDIO_SSRC, start_unix, 0, 0, 0, 0));
        let _ = udp.send(&build_rtcp_sr_at(VIDEO_SSRC, start_unix, 0, 0, 0, 0));

        #[cfg(any(target_os = "macos", target_os = "windows"))]
        {
            eprintln!(
                "[amuseic-cast-mirroring] using native OS hardware H.264 + AAC encoder (zero ffmpeg)"
            );

            let a_stop = Arc::clone(&stop);
            let a_tap = Arc::clone(&tap);
            let a_udp = Arc::clone(&udp);
            let a_stats = Arc::clone(&audio_stats);
            let a_ring = Arc::clone(&audio_ring);
            let a_start = session_start;
            std::thread::Builder::new()
                .name("amuseic-mirror-aac".to_owned())
                .spawn(move || {
                    let enc = unsafe { amuseic_hw_aac_create(160_000) };
                    if enc.is_null() {
                        eprintln!(
                            "[amuseic-cast-mirroring] failed to create native OS AAC encoder"
                        );
                        return;
                    }
                    let mut raw_i16 = Vec::with_capacity(8192);
                    let mut fifo48: Vec<i16> = Vec::with_capacity(16_384);
                    let mut resampler = StereoResampler48k::new();
                    let mut out_buf = [0u8; 4096];
                    let silence_1024 = [0i16; 2048];
                    let mut seq_num: u16 = 0;
                    let mut frame_id: u32 = 0;
                    let mut rtp_ts: u32 = 0;
                    const AAC_PRIMING_FRAMES: i32 = 2112;
                    let extra_offset_ms: i32 = std::env::var("AMUSEIC_CAST_AV_OFFSET_MS")
                        .ok()
                        .and_then(|v| v.trim().parse::<i32>().ok())
                        .unwrap_or(0);
                    let extra_offset_frames: i32 = extra_offset_ms.saturating_mul(48);

                    let mut initialized_ts = false;
                    let mut empty_ticks: u32 = 0;
                    a_tap.clear();

                    while !a_stop.load(Ordering::Relaxed) {
                        raw_i16.clear();
                        let sr = a_tap.sample_rate().max(8_000);
                        let n = a_tap.drain_i16(&mut raw_i16, 16_384);
                        if n > 0 {
                            empty_ticks = 0;
                            resampler.resample_to_i16(&raw_i16, sr, &mut fifo48);
                            a_tap.add_live_bytes_sent((n * 2) as u64);
                            const MAX_FIFO_SAMPLES: usize = 3 * 2048;
                            const KEEP_FIFO_SAMPLES: usize = 2048;
                            if fifo48.len() > MAX_FIFO_SAMPLES {
                                let drop_n = (fifo48.len() - KEEP_FIFO_SAMPLES) & !1;
                                fifo48.drain(..drop_n);
                            }
                        } else {
                            empty_ticks = empty_ticks.saturating_add(1);
                            if empty_ticks >= 20 && fifo48.len() < 2048 {
                                fifo48.extend_from_slice(&silence_1024);
                                empty_ticks = 15;
                            }
                        }

                        while fifo48.len() >= 2048 {
                            let chunk_i16: Vec<i16> = fifo48.drain(..2048).collect();
                            let remaining_frames = (fifo48.len() / 2) as i32;
                            let encoded_len = unsafe {
                                amuseic_hw_aac_encode_1024(
                                    enc,
                                    chunk_i16.as_ptr(),
                                    out_buf.as_mut_ptr(),
                                    out_buf.len() as u32,
                                )
                            };
                            if encoded_len > 0 {
                                let now_ts =
                                    ((a_start.elapsed().as_micros() as u64).saturating_mul(48_000)
                                        / 1_000_000) as u32;
                                let lead = (AAC_PRIMING_FRAMES + remaining_frames
                                    - extra_offset_frames)
                                    .max(0) as u32;
                                let target_ts = now_ts.wrapping_sub(lead);
                                if !initialized_ts {
                                    initialized_ts = true;
                                    rtp_ts = target_ts;
                                } else {
                                    let behind = target_ts.wrapping_sub(rtp_ts) as i32;
                                    if behind > 2880 {
                                        rtp_ts = target_ts;
                                    } else if behind < -2880 {
                                        continue;
                                    }
                                }
                                let mut payload = out_buf[..encoded_len as usize].to_vec();
                                encrypt_cast_frame(
                                    &audio_key,
                                    &audio_iv_mask,
                                    frame_id,
                                    &mut payload,
                                );
                                let fid = (frame_id & 0xFF) as u8;
                                let pkt = build_cast_rtp_packet(
                                    AUDIO_PT, true, seq_num, rtp_ts, AUDIO_SSRC, true, fid, 0, 0,
                                    fid, true, &payload,
                                );
                                let sent_rtp_ts = rtp_ts;
                                let audio_cap_us = (u64::from(target_ts) * 1_000_000) / 48_000;
                                let _ = a_udp.send(&pkt);
                                a_ring.record_frame(frame_id, vec![pkt]);
                                seq_num = seq_num.wrapping_add(1);
                                frame_id = frame_id.wrapping_add(1);
                                rtp_ts = rtp_ts.wrapping_add(1024);
                                a_stats.record_sr_point(audio_cap_us, sent_rtp_ts);
                                a_stats.pkt_count.fetch_add(1, Ordering::Relaxed);
                                a_stats
                                    .octet_count
                                    .fetch_add(encoded_len as u32, Ordering::Relaxed);
                            }
                        }
                        std::thread::sleep(Duration::from_millis(4));
                    }
                    unsafe { amuseic_hw_aac_destroy(enc) };
                })
                .ok();

            let v_stop = Arc::clone(&stop);
            let v_latest = Arc::clone(&latest_frame);
            let v_udp = Arc::clone(&udp);
            let v_stats = Arc::clone(&video_stats);
            let v_ring = Arc::clone(&video_ring);
            let v_start = session_start;
            std::thread::Builder::new()
                .name("amuseic-mirror-vt-h264".to_owned())
                .spawn(move || {
                    let mut cb_ctx = Box::new(MacosVideoCbCtx {
                        udp: v_udp,
                        stats: v_stats,
                        ring: v_ring,
                        video_key,
                        video_iv_mask,
                        seq_num: 0,
                        frame_id: 0,
                    });
                    let enc = unsafe {
                        amuseic_hw_h264_create(
                            tv_width as i32,
                            tv_height as i32,
                            tv_fps as i32,
                            bitrate_bps,
                            macos_h264_on_frame,
                            (&mut *cb_ctx as *mut MacosVideoCbCtx).cast(),
                        )
                    };
                    if enc.is_null() {
                        eprintln!(
                            "[amuseic-cast-mirroring] failed to create native OS H.264 encoder"
                        );
                        return;
                    }

                    let frame_period = Duration::from_micros(1_000_000 / u64::from(tv_fps));
                    let mut next_tick = Instant::now();
                    let video_delay_us: i64 = std::env::var("AMUSEIC_CAST_VIDEO_DELAY_MS")
                        .ok()
                        .and_then(|v| v.trim().parse::<i64>().ok())
                        .unwrap_or(0)
                        .clamp(-200, 800)
                        * 1_000;
                    let mut scratch = vec![0u8; frame_bytes];
                    let mut last_pts_us: i64 = -1;

                    while !v_stop.load(Ordering::Relaxed) {
                        let mut cap_time = Instant::now();
                        if let Ok(guard) = v_latest.lock()
                            && guard.0.len() == frame_bytes
                        {
                            scratch.copy_from_slice(&guard.0);
                            cap_time = guard.1;
                        }
                        let now_us = v_start.elapsed().as_micros() as i64;
                        let cap_us = cap_time
                            .checked_duration_since(v_start)
                            .map(|d| d.as_micros() as i64)
                            .unwrap_or(now_us)
                            .saturating_sub(16_000)
                            .max(0);
                        let base_us = if (now_us - cap_us) <= 80_000 {
                            cap_us
                        } else {
                            now_us
                        };
                        let mut pts_us = (base_us + video_delay_us).max(0);
                        if pts_us <= last_pts_us {
                            pts_us = last_pts_us + (1_000_000 / i64::from(tv_fps));
                        }
                        last_pts_us = pts_us;
                        let _ = unsafe {
                            amuseic_hw_h264_encode_frame(
                                enc,
                                scratch.as_ptr(),
                                scratch.len(),
                                pts_us,
                            )
                        };
                        next_tick += frame_period;
                        let now = Instant::now();
                        if next_tick > now {
                            std::thread::sleep(next_tick - now);
                        } else {
                            next_tick = now;
                        }
                    }

                    unsafe { amuseic_hw_h264_destroy(enc) };
                    drop(cb_ctx);
                })
                .ok();
        }

        #[cfg(not(any(target_os = "macos", target_os = "windows")))]
        {
            {
                let mut cmd = Command::new(ffmpeg);
                cmd.args([
                    "-hide_banner",
                    "-loglevel",
                    "error",
                    "-fflags",
                    "nobuffer",
                    "-f",
                    "s16le",
                    "-ar",
                    "48000",
                    "-ac",
                    "2",
                    "-i",
                    "pipe:0",
                    "-ar",
                    "48000",
                    "-ac",
                    "2",
                    "-c:a",
                    "libopus",
                    "-frame_duration",
                    "20",
                    "-application",
                    "audio",
                    "-b:a",
                    "160k",
                    "-f",
                    "ogg",
                    "-page_duration",
                    "20000",
                    "-flush_packets",
                    "1",
                    "pipe:1",
                ])
                .stdin(Stdio::piped())
                .stdout(Stdio::piped())
                .stderr(Stdio::inherit());
                #[cfg(target_os = "windows")]
                cmd.creation_flags(0x08000000);

                let mut child = cmd
                    .spawn()
                    .map_err(|e| format!("failed to spawn opus ffmpeg for mirroring: {e}"))?;
                let mut a_in = child.stdin.take().unwrap();
                let mut a_out = child.stdout.take().unwrap();
                if let Ok(mut g) = children.lock() {
                    g.push(child);
                }

                let a_stop = Arc::clone(&stop);
                let a_tap = Arc::clone(&tap);
                std::thread::Builder::new()
                    .name("amuseic-mirror-audio-in".to_owned())
                    .spawn(move || {
                        let mut raw_i16 = Vec::with_capacity(8192);
                        let mut pcm48 = Vec::with_capacity(16_384);
                        let mut resampler = StereoResampler48k::new();
                        let tick = Duration::from_millis(15);
                        let silence = vec![0u8; 960 * 4];
                        let mut empty_ticks: u32 = 0;
                        while !a_stop.load(Ordering::Relaxed) {
                            raw_i16.clear();
                            let sr = a_tap.sample_rate().max(8_000);
                            let n = a_tap.drain_i16(&mut raw_i16, 8192);
                            if n > 0 {
                                empty_ticks = 0;
                                pcm48.clear();
                                resampler.resample_to_le_bytes(&raw_i16, sr, &mut pcm48);
                                if a_in.write_all(&pcm48).is_err() {
                                    break;
                                }
                                a_tap.add_live_bytes_sent((n * 2) as u64);
                            } else {
                                empty_ticks = empty_ticks.saturating_add(1);
                                if empty_ticks >= 8
                                    && (empty_ticks % 2 == 0)
                                    && a_in.write_all(&silence).is_err()
                                {
                                    break;
                                }
                            }
                            std::thread::sleep(tick);
                        }
                    })
                    .ok();

                let r_stop = Arc::clone(&stop);
                let r_udp = Arc::clone(&udp);
                let r_stats = Arc::clone(&audio_stats);
                let r_ring = Arc::clone(&audio_ring);
                let r_start = session_start;
                std::thread::Builder::new()
                    .name("amuseic-mirror-audio-rtp".to_owned())
                    .spawn(move || {
                        let mut seq_num: u16 = 0;
                        let mut frame_id: u32 = 0;
                        let mut rtp_ts: u32 = 0;
                        let mut initialized_ts = false;
                        let mut opus_packets_seen: u64 = 0;
                        let mut cur_pkt = Vec::with_capacity(512);
                        let mut hdr = [0u8; 27];

                        while !r_stop.load(Ordering::Relaxed) {
                            if a_out.read_exact(&mut hdr).is_err() {
                                break;
                            }
                            if &hdr[0..4] != b"OggS" {
                                break;
                            }
                            let num_segs = hdr[26] as usize;
                            let mut seg_table = vec![0u8; num_segs];
                            if a_out.read_exact(&mut seg_table).is_err() {
                                break;
                            }
                            let page_body_len: usize = seg_table.iter().map(|&b| b as usize).sum();
                            let mut body = vec![0u8; page_body_len];
                            if a_out.read_exact(&mut body).is_err() {
                                break;
                            }
                            let mut off = 0usize;
                            for &seg_len in &seg_table {
                                let sl = seg_len as usize;
                                cur_pkt.extend_from_slice(&body[off..off + sl]);
                                off += sl;
                                if seg_len < 255 {
                                    opus_packets_seen += 1;
                                    if opus_packets_seen > 2 && !cur_pkt.is_empty() {
                                        if !initialized_ts {
                                            initialized_ts = true;
                                            let us = r_start.elapsed().as_micros() as u64;
                                            rtp_ts =
                                                ((us.saturating_mul(48_000)) / 1_000_000) as u32;
                                        }
                                        encrypt_cast_frame(
                                            &audio_key,
                                            &audio_iv_mask,
                                            frame_id,
                                            &mut cur_pkt,
                                        );
                                        let fid = (frame_id & 0xFF) as u8;
                                        let pkt = build_cast_rtp_packet(
                                            AUDIO_PT, true, seq_num, rtp_ts, AUDIO_SSRC, true, fid,
                                            0, 0, fid, true, &cur_pkt,
                                        );
                                        let _ = r_udp.send(&pkt);
                                        r_ring.record_frame(frame_id, vec![pkt]);
                                        seq_num = seq_num.wrapping_add(1);
                                        frame_id = frame_id.wrapping_add(1);
                                        rtp_ts = rtp_ts.wrapping_add(960);
                                        r_stats.rtp_ts.store(rtp_ts, Ordering::Relaxed);
                                        r_stats.pkt_count.fetch_add(1, Ordering::Relaxed);
                                        r_stats
                                            .octet_count
                                            .fetch_add(cur_pkt.len() as u32, Ordering::Relaxed);
                                    }
                                    cur_pkt.clear();
                                }
                            }
                        }
                    })
                    .ok();
            }

            {
                let encoder = detect_best_h264_encoder(ffmpeg);
                eprintln!("[amuseic-cast-mirroring] using H.264 video encoder: {encoder}");
                let mut cmd = Command::new(ffmpeg);
                cmd.args([
                    "-hide_banner",
                    "-loglevel",
                    "error",
                    "-fflags",
                    "nobuffer",
                    "-flags",
                    "low_delay",
                    "-f",
                    "rawvideo",
                    "-pix_fmt",
                    "rgba",
                    "-video_size",
                    &format!("{tv_width}x{tv_height}"),
                    "-framerate",
                    &tv_fps.to_string(),
                    "-i",
                    "pipe:0",
                    "-c:v",
                    encoder,
                ]);
                let bitrate_arg = format!("{bitrate_kbps}k");
                let maxrate_arg = format!("{}k", (bitrate_kbps * 12) / 10);
                let bufsize_arg = format!("{}k", (bitrate_kbps / 4).max(800));
                match encoder {
                    "h264_videotoolbox" => {
                        cmd.args([
                            "-realtime",
                            "true",
                            "-profile:v",
                            "high",
                            "-bf",
                            "0",
                            "-b:v",
                            &bitrate_arg,
                            "-maxrate",
                            &maxrate_arg,
                        ]);
                    }
                    "h264_nvenc" => {
                        cmd.args([
                            "-preset",
                            "p4",
                            "-tune",
                            "ll",
                            "-profile:v",
                            "high",
                            "-bf",
                            "0",
                            "-b:v",
                            &bitrate_arg,
                            "-maxrate",
                            &maxrate_arg,
                            "-bufsize",
                            &bufsize_arg,
                        ]);
                    }
                    "libx264" => {
                        let preset = if tv_width >= 1920 && tv_fps >= 60 {
                            "ultrafast"
                        } else {
                            "veryfast"
                        };
                        cmd.args([
                            "-preset",
                            preset,
                            "-tune",
                            "zerolatency",
                            "-profile:v",
                            "high",
                            "-bf",
                            "0",
                            "-b:v",
                            &bitrate_arg,
                            "-maxrate",
                            &maxrate_arg,
                            "-bufsize",
                            &bufsize_arg,
                        ]);
                    }
                    _ => {
                        cmd.args(["-bf", "0", "-b:v", &bitrate_arg, "-maxrate", &maxrate_arg]);
                    }
                }
                cmd.args([
                    "-pix_fmt",
                    "yuv420p",
                    "-g",
                    &tv_fps.to_string(),
                    "-bsf:v",
                    "h264_metadata=aud=insert",
                    "-f",
                    "h264",
                    "-flush_packets",
                    "1",
                    "pipe:1",
                ])
                .stdin(Stdio::piped())
                .stdout(Stdio::piped())
                .stderr(Stdio::inherit());
                #[cfg(target_os = "windows")]
                cmd.creation_flags(0x08000000);

                let mut child = cmd
                    .spawn()
                    .map_err(|e| format!("failed to spawn h264 ffmpeg for mirroring: {e}"))?;
                let mut v_in = child.stdin.take().unwrap();
                let mut v_out = child.stdout.take().unwrap();
                if let Ok(mut g) = children.lock() {
                    g.push(child);
                }

                let v_stop = Arc::clone(&stop);
                let v_latest = Arc::clone(&latest_frame);
                std::thread::Builder::new()
                    .name("amuseic-mirror-video-in".to_owned())
                    .spawn(move || {
                        let frame_period = Duration::from_micros(1_000_000 / u64::from(tv_fps));
                        let mut next_tick = Instant::now();
                        let mut scratch = vec![0u8; frame_bytes];
                        while !v_stop.load(Ordering::Relaxed) {
                            if let Ok(guard) = v_latest.lock()
                                && guard.0.len() == frame_bytes
                            {
                                scratch.copy_from_slice(&guard.0);
                            }
                            if v_in.write_all(&scratch).is_err() {
                                break;
                            }
                            next_tick += frame_period;
                            let now = Instant::now();
                            if next_tick > now {
                                std::thread::sleep(next_tick - now);
                            } else {
                                next_tick = now;
                            }
                        }
                    })
                    .ok();

                let r_stop = Arc::clone(&stop);
                let r_udp = Arc::clone(&udp);
                let r_stats = Arc::clone(&video_stats);
                let r_ring = Arc::clone(&video_ring);
                let r_start = session_start;
                std::thread::Builder::new()
                    .name("amuseic-mirror-video-rtp".to_owned())
                    .spawn(move || {
                        let mut seq_num: u16 = 0;
                        let mut frame_id: u32 = 0;
                        let mut au_buf: Vec<u8> = Vec::with_capacity(256 * 1024);
                        let mut read_tmp = [0u8; 32_768];

                        while !r_stop.load(Ordering::Relaxed) {
                            let n = match v_out.read(&mut read_tmp) {
                                Ok(0) => break,
                                Ok(n) => n,
                                Err(e) if e.kind() == std::io::ErrorKind::Interrupted => continue,
                                Err(_) => break,
                            };
                            au_buf.extend_from_slice(&read_tmp[..n]);

                            let Some(first_aud) = find_aud_start(&au_buf, 0) else {
                                if au_buf.len() > 2 * 1024 * 1024 {
                                    au_buf.clear();
                                }
                                continue;
                            };
                            if first_aud > 0 {
                                au_buf.drain(..first_aud);
                            }

                            while let Some(next_aud) = find_aud_start(&au_buf, 5) {
                                let mut h264: Vec<u8> = au_buf.drain(..next_aud).collect();
                                if h264.is_empty() {
                                    continue;
                                }
                                let is_key = is_h264_idr(&h264);
                                let us = r_start.elapsed().as_micros() as u64;
                                let rtp_ts = ((us.saturating_mul(90_000)) / 1_000_000) as u32;

                                encrypt_cast_frame(&video_key, &video_iv_mask, frame_id, &mut h264);
                                let fid = (frame_id & 0xFF) as u8;
                                let ref_fid = if is_key || frame_id == 0 {
                                    fid
                                } else {
                                    ((frame_id - 1) & 0xFF) as u8
                                };

                                let num_chunks = h264.len().div_ceil(MAX_VIDEO_CHUNK);
                                let max_pkt_id = num_chunks.saturating_sub(1) as u16;

                                let mut sent_pkts = Vec::with_capacity(num_chunks);
                                for (idx, chunk) in h264.chunks(MAX_VIDEO_CHUNK).enumerate() {
                                    let pkt_id = idx as u16;
                                    let is_last = pkt_id == max_pkt_id;
                                    let pkt = build_cast_rtp_packet(
                                        VIDEO_PT,
                                        is_last,
                                        seq_num,
                                        rtp_ts,
                                        VIDEO_SSRC,
                                        is_key,
                                        fid,
                                        pkt_id,
                                        max_pkt_id,
                                        ref_fid,
                                        is_key && pkt_id == 0,
                                        chunk,
                                    );
                                    let _ = r_udp.send(&pkt);
                                    sent_pkts.push(pkt);
                                    seq_num = seq_num.wrapping_add(1);
                                    r_stats.pkt_count.fetch_add(1, Ordering::Relaxed);
                                    r_stats
                                        .octet_count
                                        .fetch_add(chunk.len() as u32, Ordering::Relaxed);
                                }
                                r_ring.record_frame(frame_id, sent_pkts);
                                frame_id = frame_id.wrapping_add(1);
                                r_stats.rtp_ts.store(rtp_ts, Ordering::Relaxed);
                            }
                        }
                    })
                    .ok();
            }
        }

        {
            let s_stop = Arc::clone(&stop);
            let s_udp = Arc::clone(&udp);
            let _ = s_udp.set_nonblocking(true);
            let s_audio = Arc::clone(&audio_stats);
            let s_video = Arc::clone(&video_stats);
            let s_a_ring = Arc::clone(&audio_ring);
            let s_v_ring = Arc::clone(&video_ring);
            let s_qml = Arc::clone(&qml_frames);
            std::thread::Builder::new()
                .name("amuseic-mirror-rtcp".to_owned())
                .spawn(move || {
                    let mut rx_buf = [0u8; 2048];
                    let mut last_sr = Instant::now() - Duration::from_secs(1);
                    let mut last_log = Instant::now();
                    let mut total_resent = 0u32;
                    let mut total_acks = 0u32;

                    while !s_stop.load(Ordering::Relaxed) {
                        while let Ok(n) = s_udp.recv(&mut rx_buf) {
                            let (r, a) = handle_incoming_rtcp(
                                &rx_buf[..n],
                                &s_udp,
                                &s_a_ring,
                                &s_v_ring,
                            );
                            total_resent = total_resent.wrapping_add(r);
                            total_acks = total_acks.wrapping_add(a);
                        }

                        let now = Instant::now();
                        if now.duration_since(last_sr) >= Duration::from_millis(250) {
                            last_sr = now;
                            let elapsed_us = now.duration_since(session_start).as_micros() as u64;
                            let (a_ref_us, sr_audio_ts) = if s_audio.has_sr_point.load(Ordering::Acquire) {
                                (
                                    s_audio.ref_us.load(Ordering::Relaxed),
                                    s_audio.rtp_ts.load(Ordering::Relaxed),
                                )
                            } else {
                                (elapsed_us, ((elapsed_us.saturating_mul(48_000)) / 1_000_000) as u32)
                            };
                            let (v_ref_us, sr_video_ts) = if s_video.has_sr_point.load(Ordering::Acquire) {
                                (
                                    s_video.ref_us.load(Ordering::Relaxed),
                                    s_video.rtp_ts.load(Ordering::Relaxed),
                                )
                            } else {
                                (elapsed_us, ((elapsed_us.saturating_mul(90_000)) / 1_000_000) as u32)
                            };
                            let a_pkts = s_audio.pkt_count.load(Ordering::Relaxed);
                            let v_pkts = s_video.pkt_count.load(Ordering::Relaxed);
                            let sr_a = build_rtcp_sr_at(
                                AUDIO_SSRC,
                                start_unix,
                                a_ref_us,
                                sr_audio_ts,
                                a_pkts,
                                s_audio.octet_count.load(Ordering::Relaxed),
                            );
                            let sr_v = build_rtcp_sr_at(
                                VIDEO_SSRC,
                                start_unix,
                                v_ref_us,
                                sr_video_ts,
                                v_pkts,
                                s_video.octet_count.load(Ordering::Relaxed),
                            );
                            let _ = s_udp.send(&sr_a);
                            let _ = s_udp.send(&sr_v);

                            if now.duration_since(last_log) >= Duration::from_secs(5) {
                                last_log = now;
                                let a_ms = u64::from(s_audio.rtp_ts.load(Ordering::Relaxed)) * 1000 / 48_000;
                                let v_ms = u64::from(s_video.rtp_ts.load(Ordering::Relaxed)) * 1000 / 90_000;
                                let sr_ms = elapsed_us / 1000;
                                eprintln!(
                                    "[amuseic-cast-mirroring] stats: qml_frames={} video_pkts={} audio_pkts={} a_ms={} v_ms={} sr_ms={} acks={} nacks_resent={}",
                                    s_qml.load(Ordering::Relaxed),
                                    v_pkts,
                                    a_pkts,
                                    a_ms,
                                    v_ms,
                                    sr_ms,
                                    total_acks,
                                    total_resent
                                );
                            }
                        }

                        std::thread::sleep(Duration::from_millis(5));
                    }
                })
                .ok();
        }

        Ok(Self {
            tx,
            session_id,
            transport_id,
            stop,
            latest_frame,
            qml_frames,
            children,
            width: tv_width,
            height: tv_height,
            frame_bytes,
        })
    }

    pub fn push_rgba_frame(&self, rgba: &[u8], width: u32, height: u32) {
        if self.stop.load(Ordering::Relaxed) {
            return;
        }
        if width != self.width || height != self.height || rgba.len() != self.frame_bytes {
            return;
        }
        if let Ok(mut guard) = self.latest_frame.lock() {
            guard.0.copy_from_slice(rgba);
            guard.1 = Instant::now();
            self.qml_frames.fetch_add(1, Ordering::Relaxed);
        }
    }

    pub async fn set_volume(&self, level: f32) -> Result<(), String> {
        let _ = self.tx.send(CastMsg {
            source_id: SENDER_ID.to_owned(),
            destination_id: RECEIVER_ID.to_owned(),
            namespace: NS_RECEIVER.to_owned(),
            payload_utf8: json!({
                "type": "SET_VOLUME",
                "requestId": 100,
                "volume": { "level": level.clamp(0.0, 1.0) }
            })
            .to_string(),
        });
        Ok(())
    }

    pub async fn set_muted(&self, muted: bool) -> Result<(), String> {
        let _ = self.tx.send(CastMsg {
            source_id: SENDER_ID.to_owned(),
            destination_id: RECEIVER_ID.to_owned(),
            namespace: NS_RECEIVER.to_owned(),
            payload_utf8: json!({
                "type": "SET_VOLUME",
                "requestId": 101,
                "volume": { "muted": muted }
            })
            .to_string(),
        });
        Ok(())
    }

    pub async fn disconnect(&self) {
        self.stop.store(true, Ordering::SeqCst);
        let _ = self.tx.send(CastMsg {
            source_id: SENDER_ID.to_owned(),
            destination_id: RECEIVER_ID.to_owned(),
            namespace: NS_RECEIVER.to_owned(),
            payload_utf8: json!({
                "type": "STOP",
                "sessionId": self.session_id,
                "requestId": 102
            })
            .to_string(),
        });
        if !self.transport_id.is_empty() {
            let _ = self.tx.send(CastMsg {
                source_id: SENDER_ID.to_owned(),
                destination_id: self.transport_id.clone(),
                namespace: NS_CONNECTION.to_owned(),
                payload_utf8: json!({ "type": "CLOSE" }).to_string(),
            });
        }
        let _ = self.tx.send(CastMsg {
            source_id: SENDER_ID.to_owned(),
            destination_id: RECEIVER_ID.to_owned(),
            namespace: NS_CONNECTION.to_owned(),
            payload_utf8: json!({ "type": "CLOSE" }).to_string(),
        });
        tokio::time::sleep(Duration::from_millis(150)).await;
        if let Ok(mut guard) = self.children.lock() {
            for mut c in guard.drain(..) {
                let _ = c.kill();
                let _ = c.wait();
            }
        }
    }
}

impl Drop for CastMirroringSession {
    fn drop(&mut self) {
        self.stop.store(true, Ordering::SeqCst);
        if let Ok(mut guard) = self.children.lock() {
            for mut c in guard.drain(..) {
                let _ = c.kill();
                let _ = c.wait();
            }
        }
    }
}
