use reqwest::Client;
use std::collections::HashMap;
use std::io::{Read, Seek, SeekFrom};
use std::net::TcpListener as StdTcpListener;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex as StdMutex, OnceLock};
use std::time::{Duration, SystemTime};
use tokio::io::{AsyncReadExt, AsyncWrite, AsyncWriteExt};
use tokio::net::TcpListener;
use tokio::runtime::Handle;
use tokio::sync::Notify;

const MAX_DISK_BYTES: u64 = 1024 * 1024 * 1024;
const DISK_TTL_SECS: u64 = 7 * 24 * 60 * 60;
const DISK_PRUNE_HEADROOM: u64 = 32 * 1024 * 1024;
// Temp files younger than this may still be receiving a download stream.
const STALE_TMP_SECS: u64 = 10 * 60;
const CACHE_MAGIC: &[u8; 4] = b"AMAC";

const B64_ENC: &[u8; 64] = b"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_";

struct DiskEntry {
    file: std::fs::File,
    content_type: String,
    payload_offset: u64,
    payload_len: u64,
}

struct CacheState {
    client: Client,
    cache_dir: PathBuf,
    in_flight: StdMutex<HashMap<String, Arc<Notify>>>,
    approx_disk_bytes: AtomicU64,
    prune_running: AtomicBool,
    tmp_seq: AtomicU64,
}

fn cache_dir_path() -> PathBuf {
    #[cfg(target_os = "macos")]
    let base = std::env::var_os("HOME")
        .map(PathBuf::from)
        .unwrap_or_else(std::env::temp_dir)
        .join("Library")
        .join("Caches")
        .join("amuseic");
    #[cfg(target_os = "windows")]
    let base = std::env::var_os("LOCALAPPDATA")
        .filter(|v| !v.is_empty())
        .map(|v| PathBuf::from(v).join("amuseic"))
        .unwrap_or_else(|| {
            std::env::var_os("USERPROFILE")
                .or_else(|| std::env::var_os("HOME"))
                .map(PathBuf::from)
                .unwrap_or_else(std::env::temp_dir)
                .join(".cache")
                .join("amuseic")
        });
    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
    let base = std::env::var_os("XDG_CACHE_HOME")
        .filter(|v| !v.is_empty())
        .map(|v| PathBuf::from(v).join("amuseic"))
        .unwrap_or_else(|| {
            std::env::var_os("HOME")
                .map(PathBuf::from)
                .unwrap_or_else(std::env::temp_dir)
                .join(".cache")
                .join("amuseic")
        });
    base.join("animated_artwork")
}

fn shared_state() -> &'static Arc<CacheState> {
    static STATE: OnceLock<Arc<CacheState>> = OnceLock::new();
    STATE.get_or_init(|| {
        let client = Client::builder()
            .connect_timeout(Duration::from_secs(10))
            .read_timeout(Duration::from_secs(30))
            .build()
            .unwrap_or_else(|_| Client::new());
        let cache_dir = cache_dir_path();
        let _ = std::fs::create_dir_all(&cache_dir);
        Arc::new(CacheState {
            client,
            cache_dir,
            in_flight: StdMutex::new(HashMap::new()),
            approx_disk_bytes: AtomicU64::new(0),
            prune_running: AtomicBool::new(false),
            tmp_seq: AtomicU64::new(0),
        })
    })
}

fn server_port(rt: &Handle) -> Option<u16> {
    static PORT: OnceLock<Option<u16>> = OnceLock::new();
    *PORT.get_or_init(|| {
        let std_listener = StdTcpListener::bind("127.0.0.1:0").ok()?;
        let port = std_listener.local_addr().ok()?.port();
        std_listener.set_nonblocking(true).ok()?;

        let state = Arc::clone(shared_state());
        let init_state = Arc::clone(&state);
        rt.spawn_blocking(move || {
            let total = prune_disk_cache(&init_state.cache_dir);
            init_state.approx_disk_bytes.store(total, Ordering::Relaxed);
        });

        let _guard = rt.enter();
        let listener = TcpListener::from_std(std_listener).ok()?;
        rt.spawn(async move {
            loop {
                let Ok((socket, _)) = listener.accept().await else {
                    tokio::time::sleep(Duration::from_millis(50)).await;
                    continue;
                };
                let req_state = Arc::clone(&state);
                tokio::spawn(async move {
                    handle_connection(socket, req_state).await;
                });
            }
        });
        Some(port)
    })
}

pub fn cached_url(url: &str, rt: &Handle) -> String {
    let trimmed = url.trim();
    if trimmed.is_empty()
        || (!trimmed.starts_with("http://") && !trimmed.starts_with("https://"))
        || trimmed.starts_with("http://127.0.0.1:")
        || trimmed.starts_with("http://localhost:")
    {
        return trimmed.to_owned();
    }
    let Some(port) = server_port(rt) else {
        return trimmed.to_owned();
    };
    format!(
        "http://127.0.0.1:{port}{}",
        proxy_path_for_upstream(trimmed)
    )
}

pub fn clear_cache() {
    let state = shared_state();
    state.approx_disk_bytes.store(0, Ordering::Relaxed);
    if let Ok(entries) = std::fs::read_dir(&state.cache_dir) {
        for entry in entries.flatten() {
            let path = entry.path();
            if path.is_file() {
                let _ = std::fs::remove_file(path);
            }
        }
    }
}

fn cache_key_hex(url: &str) -> String {
    let mut h1: u64 = 0xcbf29ce484222325;
    let mut h2: u64 = 0x84222325cbf29ce4;
    for &b in url.as_bytes() {
        h1 ^= b as u64;
        h1 = h1.wrapping_mul(0x100000001b3);
        h2 ^= (b as u64).wrapping_add(0x9e);
        h2 = h2.wrapping_mul(0x100000001b3);
    }
    format!("{h1:016x}{h2:016x}")
}

fn b64url_encode(input: &[u8]) -> String {
    let mut out = String::with_capacity((input.len() * 4).div_ceil(3));
    let mut i = 0;
    while i + 3 <= input.len() {
        let n = ((input[i] as u32) << 16) | ((input[i + 1] as u32) << 8) | (input[i + 2] as u32);
        out.push(B64_ENC[((n >> 18) & 0x3f) as usize] as char);
        out.push(B64_ENC[((n >> 12) & 0x3f) as usize] as char);
        out.push(B64_ENC[((n >> 6) & 0x3f) as usize] as char);
        out.push(B64_ENC[(n & 0x3f) as usize] as char);
        i += 3;
    }
    let rem = input.len() - i;
    if rem == 1 {
        let n = (input[i] as u32) << 16;
        out.push(B64_ENC[((n >> 18) & 0x3f) as usize] as char);
        out.push(B64_ENC[((n >> 12) & 0x3f) as usize] as char);
    } else if rem == 2 {
        let n = ((input[i] as u32) << 16) | ((input[i + 1] as u32) << 8);
        out.push(B64_ENC[((n >> 18) & 0x3f) as usize] as char);
        out.push(B64_ENC[((n >> 12) & 0x3f) as usize] as char);
        out.push(B64_ENC[((n >> 6) & 0x3f) as usize] as char);
    }
    out
}

fn b64url_val(b: u8) -> Option<u8> {
    match b {
        b'A'..=b'Z' => Some(b - b'A'),
        b'a'..=b'z' => Some(b - b'a' + 26),
        b'0'..=b'9' => Some(b - b'0' + 52),
        b'-' => Some(62),
        b'_' => Some(63),
        _ => None,
    }
}

fn b64url_decode(input: &str) -> Option<Vec<u8>> {
    let bytes = input.as_bytes();
    let rem = bytes.len() % 4;
    if rem == 1 {
        return None;
    }
    let mut out = Vec::with_capacity((bytes.len() * 3) / 4);
    let mut i = 0;
    while i + 4 <= bytes.len() {
        let a = b64url_val(bytes[i])? as u32;
        let b = b64url_val(bytes[i + 1])? as u32;
        let c = b64url_val(bytes[i + 2])? as u32;
        let d = b64url_val(bytes[i + 3])? as u32;
        let n = (a << 18) | (b << 12) | (c << 6) | d;
        out.push(((n >> 16) & 0xff) as u8);
        out.push(((n >> 8) & 0xff) as u8);
        out.push((n & 0xff) as u8);
        i += 4;
    }
    if rem == 2 {
        let a = b64url_val(bytes[i])? as u32;
        let b = b64url_val(bytes[i + 1])? as u32;
        let n = (a << 18) | (b << 12);
        out.push(((n >> 16) & 0xff) as u8);
    } else if rem == 3 {
        let a = b64url_val(bytes[i])? as u32;
        let b = b64url_val(bytes[i + 1])? as u32;
        let c = b64url_val(bytes[i + 2])? as u32;
        let n = (a << 18) | (b << 12) | (c << 6);
        out.push(((n >> 16) & 0xff) as u8);
        out.push(((n >> 8) & 0xff) as u8);
    }
    Some(out)
}

fn sanitized_basename(url: &str) -> String {
    let no_q = url.split(&['?', '#'][..]).next().unwrap_or(url);
    let raw = no_q.rsplit('/').next().unwrap_or("");
    let cleaned: String = raw
        .chars()
        .filter(|c| c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_'))
        .collect();
    if cleaned.is_empty() || !cleaned.contains('.') || cleaned.starts_with('.') {
        if no_q.to_ascii_lowercase().contains(".m3u8") {
            return "playlist.m3u8".to_owned();
        }
        return "media.mp4".to_owned();
    }
    if cleaned.len() <= 64 {
        return cleaned;
    }
    if let Some(dot) = cleaned.rfind('.') {
        let ext = &cleaned[dot..];
        if ext.len() <= 12 {
            let keep = 64usize.saturating_sub(ext.len());
            return format!("{}{ext}", &cleaned[..keep]);
        }
    }
    cleaned[..64].to_owned()
}

fn proxy_path_for_upstream(upstream: &str) -> String {
    format!(
        "/v/{}/{}",
        b64url_encode(upstream.as_bytes()),
        sanitized_basename(upstream)
    )
}

fn normalize_path(path: &str) -> String {
    let mut stack: Vec<&str> = Vec::new();
    for seg in path.split('/') {
        match seg {
            "" | "." => {}
            ".." => {
                stack.pop();
            }
            s => stack.push(s),
        }
    }
    let mut out = format!("/{}", stack.join("/"));
    if path.ends_with('/') && !out.ends_with('/') {
        out.push('/');
    }
    out
}

fn resolve_url(base: &str, rel: &str) -> String {
    let rel = rel.trim();
    if rel.starts_with("http://") || rel.starts_with("https://") {
        return rel.to_owned();
    }
    if rel.starts_with("//") {
        let scheme = base.split("://").next().unwrap_or("https");
        return format!("{scheme}:{rel}");
    }
    let Some(scheme_pos) = base.find("://") else {
        return rel.to_owned();
    };
    let after_scheme = &base[scheme_pos + 3..];
    let origin_end = scheme_pos + 3 + after_scheme.find('/').unwrap_or(after_scheme.len());
    let origin = &base[..origin_end];
    if rel.starts_with('/') {
        return format!("{origin}{rel}");
    }
    let base_no_q = base.split(&['?', '#'][..]).next().unwrap_or(base);
    let base_path = if base_no_q.len() > origin_end {
        &base_no_q[origin_end..]
    } else {
        "/"
    };
    let dir_path = match base_path.rfind('/') {
        Some(idx) => &base_path[..=idx],
        None => "/",
    };
    let (rel_path, rel_suffix) = match rel.find(&['?', '#'][..]) {
        Some(idx) => (&rel[..idx], &rel[idx..]),
        None => (rel, ""),
    };
    let combined = format!("{dir_path}{rel_path}");
    let normalized = normalize_path(&combined);
    format!("{origin}{normalized}{rel_suffix}")
}

fn rewrite_uri_attributes(line: &str, base_url: &str) -> String {
    let mut out = String::with_capacity(line.len() + 64);
    let mut rest = line;
    while let Some(pos) = rest.find("URI=\"") {
        let prefix_end = pos + 5;
        out.push_str(&rest[..prefix_end]);
        let after = &rest[prefix_end..];
        let Some(end_quote) = after.find('"') else {
            out.push_str(after);
            return out;
        };
        let uri_val = &after[..end_quote];
        let resolved = resolve_url(base_url, uri_val);
        out.push_str(&proxy_path_for_upstream(&resolved));
        out.push('"');
        rest = &after[end_quote + 1..];
    }
    out.push_str(rest);
    out
}

fn parse_stream_inf_max_dim(line: &str) -> Option<u32> {
    let pos = line.find("RESOLUTION=")?;
    let rest = &line[pos + 11..];
    let end = rest
        .find(|c: char| c == ',' || c.is_whitespace())
        .unwrap_or(rest.len());
    let (w_str, h_str) = rest[..end]
        .split_once('x')
        .or_else(|| rest[..end].split_once('X'))?;
    let w = w_str.parse::<u32>().ok()?;
    let h = h_str.parse::<u32>().ok()?;
    Some(w.max(h))
}

fn rewrite_m3u8(text: &str, base_url: &str) -> String {
    let clean = text.strip_prefix('\u{feff}').unwrap_or(text);
    let lines: Vec<&str> = clean.lines().collect();

    // Check if this master playlist has at least one variant <= 1440px max dimension
    const MAX_ART_VIDEO_DIM: u32 = 1440;
    let has_reasonable_variant = lines.iter().any(|l| {
        let t = l.trim();
        t.starts_with("#EXT-X-STREAM-INF:")
            && parse_stream_inf_max_dim(t).is_some_and(|d| d <= MAX_ART_VIDEO_DIM)
    });

    let mut out = String::with_capacity(clean.len() + 256);
    let mut skip_next_uri = false;
    for line in lines {
        let trimmed = line.trim();
        if trimmed.is_empty() {
            out.push('\n');
        } else if trimmed.starts_with('#') {
            if has_reasonable_variant
                && trimmed.starts_with("#EXT-X-STREAM-INF:")
                && parse_stream_inf_max_dim(trimmed).is_some_and(|d| d > MAX_ART_VIDEO_DIM)
            {
                skip_next_uri = true;
                continue;
            }
            if line.contains("URI=\"") {
                out.push_str(&rewrite_uri_attributes(line, base_url));
            } else {
                out.push_str(line);
            }
            out.push('\n');
        } else {
            if skip_next_uri {
                skip_next_uri = false;
                continue;
            }
            let resolved = resolve_url(base_url, trimmed);
            out.push_str(&proxy_path_for_upstream(&resolved));
            out.push('\n');
        }
    }
    out
}

fn is_hls_playlist(url: &str, content_type: &str, body: &[u8]) -> bool {
    let no_q = url.split(&['?', '#'][..]).next().unwrap_or(url);
    if no_q.to_ascii_lowercase().ends_with(".m3u8") {
        return true;
    }
    let ct_low = content_type.to_ascii_lowercase();
    if ct_low.contains("mpegurl") {
        return true;
    }
    let slice = body.strip_prefix(&[0xEF, 0xBB, 0xBF]).unwrap_or(body);
    let trimmed = slice
        .iter()
        .position(|b| !b.is_ascii_whitespace())
        .map(|i| &slice[i..])
        .unwrap_or(&[]);
    trimmed.starts_with(b"#EXTM3U")
}

fn infer_content_type(url: &str, header_ct: Option<&str>) -> String {
    if let Some(ct) = header_ct {
        let clean = ct.split(';').next().unwrap_or(ct).trim();
        if !clean.is_empty() && !clean.eq_ignore_ascii_case("application/octet-stream") {
            return clean.to_owned();
        }
    }
    let no_q = url
        .split(&['?', '#'][..])
        .next()
        .unwrap_or(url)
        .to_ascii_lowercase();
    if no_q.ends_with(".m3u8") {
        "application/vnd.apple.mpegurl".to_owned()
    } else if no_q.ends_with(".mp4") || no_q.ends_with(".m4s") || no_q.ends_with(".cmfv") {
        "video/mp4".to_owned()
    } else if no_q.ends_with(".ts") {
        "video/mp2t".to_owned()
    } else {
        "application/octet-stream".to_owned()
    }
}

fn open_disk_entry(cache_dir: &Path, key: &str) -> Option<DiskEntry> {
    let path = cache_dir.join(format!("{key}.bin"));
    let meta = std::fs::metadata(&path).ok()?;
    if let Ok(modified) = meta.modified()
        && let Ok(age) = SystemTime::now().duration_since(modified)
        && age.as_secs() > DISK_TTL_SECS
    {
        let _ = std::fs::remove_file(&path);
        return None;
    }
    let mut file = std::fs::File::open(&path).ok()?;
    let mut header = [0u8; 6];
    if file.read_exact(&mut header).is_err() || &header[0..4] != CACHE_MAGIC {
        let _ = std::fs::remove_file(&path);
        return None;
    }
    let ct_len = u16::from_le_bytes([header[4], header[5]]) as usize;
    let mut ct_buf = vec![0u8; ct_len];
    if file.read_exact(&mut ct_buf).is_err() {
        let _ = std::fs::remove_file(&path);
        return None;
    }
    let content_type = String::from_utf8(ct_buf).ok()?;
    let payload_offset = 6 + ct_len as u64;
    let payload_len = meta.len().saturating_sub(payload_offset);
    Some(DiskEntry {
        file,
        content_type,
        payload_offset,
        payload_len,
    })
}

fn encode_disk_header(content_type: &str) -> Option<Vec<u8>> {
    let ct_bytes = content_type.as_bytes();
    if ct_bytes.len() > u16::MAX as usize {
        return None;
    }
    let mut header = Vec::with_capacity(6 + ct_bytes.len());
    header.extend_from_slice(CACHE_MAGIC);
    header.extend_from_slice(&(ct_bytes.len() as u16).to_le_bytes());
    header.extend_from_slice(ct_bytes);
    Some(header)
}

fn write_disk_entry(
    cache_dir: &Path,
    key: &str,
    seq: u64,
    content_type: &str,
    payload: &[u8],
) -> Option<u64> {
    let header = encode_disk_header(content_type)?;
    let _ = std::fs::create_dir_all(cache_dir);
    let mut buf = Vec::with_capacity(header.len() + payload.len());
    buf.extend_from_slice(&header);
    buf.extend_from_slice(payload);

    let tmp_path = cache_dir.join(format!("{key}.tmp.{}.{seq}", std::process::id()));
    let final_path = cache_dir.join(format!("{key}.bin"));
    if std::fs::write(&tmp_path, &buf).is_err() {
        let _ = std::fs::remove_file(&tmp_path);
        return None;
    }
    if std::fs::rename(&tmp_path, &final_path).is_err() {
        let _ = std::fs::remove_file(&tmp_path);
        return None;
    }
    Some(buf.len() as u64)
}

fn account_disk_write(state: &CacheState, written: u64) {
    let approx = state
        .approx_disk_bytes
        .fetch_add(written, Ordering::Relaxed)
        .saturating_add(written);
    if approx > MAX_DISK_BYTES + DISK_PRUNE_HEADROOM
        && state
            .prune_running
            .compare_exchange(false, true, Ordering::AcqRel, Ordering::Acquire)
            .is_ok()
    {
        struct PruneGuard<'a>(&'a AtomicBool);
        impl Drop for PruneGuard<'_> {
            fn drop(&mut self) {
                self.0.store(false, Ordering::Release);
            }
        }
        let _prune_guard = PruneGuard(&state.prune_running);
        let total = prune_disk_cache(&state.cache_dir);
        state.approx_disk_bytes.store(total, Ordering::Relaxed);
    }
}

async fn copy_payload_range(
    mut entry: DiskEntry,
    start: u64,
    len: u64,
    out: &mut (impl AsyncWrite + Unpin),
) -> std::io::Result<u64> {
    entry
        .file
        .seek(SeekFrom::Start(entry.payload_offset + start))?;
    let file = tokio::fs::File::from_std(entry.file);
    tokio::io::copy(&mut file.take(len), out).await
}

fn prune_disk_cache(cache_dir: &Path) -> u64 {
    let Ok(entries) = std::fs::read_dir(cache_dir) else {
        return 0;
    };
    let now = SystemTime::now();
    let mut kept: Vec<(PathBuf, u64, SystemTime)> = Vec::new();
    let mut total: u64 = 0;

    for entry in entries.flatten() {
        let path = entry.path();
        if !path.is_file() {
            continue;
        }
        let Ok(meta) = entry.metadata() else {
            continue;
        };
        let modified = meta.modified().unwrap_or(SystemTime::UNIX_EPOCH);
        if entry.file_name().to_string_lossy().contains(".tmp.") {
            let stale = now
                .duration_since(modified)
                .is_ok_and(|age| age.as_secs() > STALE_TMP_SECS);
            if stale {
                let _ = std::fs::remove_file(&path);
            }
            continue;
        }
        if let Ok(age) = now.duration_since(modified)
            && age.as_secs() > DISK_TTL_SECS
        {
            let _ = std::fs::remove_file(&path);
            continue;
        }
        let len = meta.len();
        total = total.saturating_add(len);
        kept.push((path, len, modified));
    }

    if total > MAX_DISK_BYTES {
        kept.sort_by_key(|(_, _, mtime)| *mtime);
        for (path, len, _) in kept {
            if total <= MAX_DISK_BYTES {
                break;
            }
            if std::fs::remove_file(&path).is_ok() {
                total = total.saturating_sub(len);
            }
        }
    }
    total
}

async fn get_or_fetch(state: &Arc<CacheState>, upstream_url: &str) -> Option<DiskEntry> {
    let key = cache_key_hex(upstream_url);

    loop {
        let dir_for_read = state.cache_dir.clone();
        let key_for_read = key.clone();
        if let Ok(Some(hit)) =
            tokio::task::spawn_blocking(move || open_disk_entry(&dir_for_read, &key_for_read)).await
        {
            return Some(hit);
        }

        struct InFlightGuard<'a> {
            state: &'a CacheState,
            key: String,
        }
        impl Drop for InFlightGuard<'_> {
            fn drop(&mut self) {
                let done_notify = self
                    .state
                    .in_flight
                    .lock()
                    .ok()
                    .and_then(|mut map| map.remove(&self.key));
                if let Some(notify) = done_notify {
                    notify.notify_waiters();
                }
            }
        }

        let wait_fut = {
            let mut inflight = match state.in_flight.lock() {
                Ok(g) => g,
                Err(e) => e.into_inner(),
            };
            if let Some(existing) = inflight.get(&key).cloned() {
                Some(existing.notified_owned())
            } else {
                inflight.insert(key.clone(), Arc::new(Notify::new()));
                None
            }
        };

        if let Some(notified) = wait_fut {
            let _ = tokio::time::timeout(Duration::from_secs(60), notified).await;
            continue;
        }
        let in_flight_guard = InFlightGuard {
            state,
            key: key.clone(),
        };

        fetch_to_disk(state, upstream_url, &key).await;
        drop(in_flight_guard);

        let dir_for_read = state.cache_dir.clone();
        let key_for_read = key.clone();
        return tokio::task::spawn_blocking(move || open_disk_entry(&dir_for_read, &key_for_read))
            .await
            .unwrap_or_default();
    }
}

async fn fetch_to_disk(state: &Arc<CacheState>, upstream_url: &str, key: &str) {
    let mut resp = match state.client.get(upstream_url).send().await {
        Ok(r) => r,
        Err(e) => {
            eprintln!("[amuseic-art-cache] upstream request failed ({upstream_url}): {e}");
            return;
        }
    };
    if !resp.status().is_success() {
        eprintln!(
            "[amuseic-art-cache] upstream HTTP {} for {upstream_url}",
            resp.status()
        );
        return;
    }
    let final_url = resp.url().to_string();
    let header_ct = resp
        .headers()
        .get(reqwest::header::CONTENT_TYPE)
        .and_then(|v| v.to_str().ok())
        .map(|s| s.to_owned());
    let inferred_ct = infer_content_type(&final_url, header_ct.as_deref());

    let first_chunk = match resp.chunk().await {
        Ok(chunk) => chunk,
        Err(e) => {
            eprintln!("[amuseic-art-cache] upstream body read failed ({upstream_url}): {e}");
            return;
        }
    };
    let first_bytes: &[u8] = first_chunk.as_deref().unwrap_or(&[]);
    let is_hls = is_hls_playlist(&final_url, &inferred_ct, first_bytes);

    if is_hls {
        let mut body = Vec::new();
        if let Some(chunk) = first_chunk {
            body.extend_from_slice(&chunk);
        }
        loop {
            match resp.chunk().await {
                Ok(Some(chunk)) => body.extend_from_slice(&chunk),
                Ok(None) => break,
                Err(e) => {
                    eprintln!(
                        "[amuseic-art-cache] upstream body read failed ({upstream_url}): {e}"
                    );
                    return;
                }
            }
        }
        let text = String::from_utf8_lossy(&body);
        let rewritten = rewrite_m3u8(&text, &final_url).into_bytes();
        let seq = state.tmp_seq.fetch_add(1, Ordering::Relaxed);
        let dir = state.cache_dir.clone();
        let key_owned = key.to_owned();
        let written = tokio::task::spawn_blocking(move || {
            write_disk_entry(
                &dir,
                &key_owned,
                seq,
                "application/vnd.apple.mpegurl",
                &rewritten,
            )
        })
        .await
        .ok()
        .flatten();
        match written {
            Some(bytes) => {
                let state_bg = Arc::clone(state);
                tokio::task::spawn_blocking(move || account_disk_write(&state_bg, bytes));
            }
            None => {
                eprintln!("[amuseic-art-cache] cache write failed ({upstream_url})");
            }
        }
    } else {
        let seq = state.tmp_seq.fetch_add(1, Ordering::Relaxed);
        let _ = std::fs::create_dir_all(&state.cache_dir);
        let tmp_path = state
            .cache_dir
            .join(format!("{key}.tmp.{}.{seq}", std::process::id()));
        let final_path = state.cache_dir.join(format!("{key}.bin"));
        match stream_payload_to_file(&mut resp, &tmp_path, &inferred_ct, first_chunk).await {
            Ok(written) => {
                if let Err(e) = tokio::fs::rename(&tmp_path, &final_path).await {
                    eprintln!("[amuseic-art-cache] cache rename failed ({upstream_url}): {e}");
                    let _ = tokio::fs::remove_file(&tmp_path).await;
                    return;
                }
                let state_bg = Arc::clone(state);
                tokio::task::spawn_blocking(move || account_disk_write(&state_bg, written));
            }
            Err(e) => {
                eprintln!("[amuseic-art-cache] cache write failed ({upstream_url}): {e}");
                let _ = tokio::fs::remove_file(&tmp_path).await;
            }
        }
    }
}

async fn stream_payload_to_file(
    resp: &mut reqwest::Response,
    tmp_path: &Path,
    content_type: &str,
    first_chunk: Option<impl AsRef<[u8]>>,
) -> std::io::Result<u64> {
    let header = encode_disk_header(content_type).ok_or_else(|| {
        std::io::Error::new(std::io::ErrorKind::InvalidInput, "content type too long")
    })?;
    let mut file = tokio::fs::File::create(tmp_path).await?;
    file.write_all(&header).await?;
    let mut written = header.len() as u64;
    if let Some(chunk) = first_chunk {
        let bytes = chunk.as_ref();
        file.write_all(bytes).await?;
        written += bytes.len() as u64;
    }
    loop {
        let chunk = resp.chunk().await.map_err(std::io::Error::other)?;
        let Some(chunk) = chunk else {
            break;
        };
        file.write_all(&chunk).await?;
        written += chunk.len() as u64;
    }
    file.flush().await?;
    Ok(written)
}

fn parse_byte_range(header: &str, total: u64) -> Option<(u64, u64)> {
    let spec = header.strip_prefix("bytes=")?.split(',').next()?.trim();
    let (a, b) = spec.split_once('-')?;
    let a = a.trim();
    let b = b.trim();
    if total == 0 {
        return None;
    }
    if a.is_empty() {
        let suffix = b.parse::<u64>().ok()?;
        if suffix == 0 {
            return None;
        }
        let start = total.saturating_sub(suffix);
        return Some((start, total - 1));
    }
    let start = a.parse::<u64>().ok()?;
    if start >= total {
        return None;
    }
    let end = if b.is_empty() {
        total - 1
    } else {
        b.parse::<u64>().ok()?.min(total - 1)
    };
    if start > end {
        return None;
    }
    Some((start, end))
}

async fn handle_connection(mut sock: tokio::net::TcpStream, state: Arc<CacheState>) {
    let mut req_buf: Vec<u8> = Vec::with_capacity(2048);
    let mut chunk = [0u8; 2048];
    loop {
        let Ok(Ok(n)) = tokio::time::timeout(Duration::from_secs(10), sock.read(&mut chunk)).await
        else {
            return;
        };
        if n == 0 {
            break;
        }
        req_buf.extend_from_slice(&chunk[..n]);
        if req_buf.windows(4).any(|w| w == b"\r\n\r\n") || req_buf.len() >= 16384 {
            break;
        }
    }
    if req_buf.is_empty() {
        return;
    }

    let req = String::from_utf8_lossy(&req_buf);
    let mut lines = req.lines();
    let first = lines.next().unwrap_or("");
    let mut parts = first.split_whitespace();
    let method = parts.next().unwrap_or("GET");
    let raw_path = parts.next().unwrap_or("/");
    if method != "GET" && method != "HEAD" {
        let _ = sock
            .write_all(b"HTTP/1.1 405 Method Not Allowed\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
            .await;
        return;
    }

    let path = raw_path.split('?').next().unwrap_or(raw_path);
    let mut range_hdr: Option<&str> = None;
    for line in lines {
        if let Some((k, v)) = line.split_once(':')
            && k.trim().eq_ignore_ascii_case("range")
        {
            range_hdr = Some(v.trim());
            break;
        }
    }

    let encoded = path
        .strip_prefix("/v/")
        .and_then(|rest| rest.split('/').next())
        .unwrap_or("");
    let upstream_url = b64url_decode(encoded)
        .and_then(|b| String::from_utf8(b).ok())
        .filter(|u| u.starts_with("http://") || u.starts_with("https://"));

    let Some(upstream_url) = upstream_url else {
        let _ = sock
            .write_all(
                b"HTTP/1.1 400 Bad Request\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            )
            .await;
        return;
    };

    let Some(entry) = get_or_fetch(&state, &upstream_url).await else {
        let _ = sock
            .write_all(
                b"HTTP/1.1 502 Bad Gateway\r\nContent-Length: 0\r\nConnection: close\r\n\r\n",
            )
            .await;
        return;
    };

    let total = entry.payload_len;
    if let Some(r_hdr) = range_hdr {
        let Some((start, end)) = parse_byte_range(r_hdr, total) else {
            let hdr = format!(
                "HTTP/1.1 416 Range Not Satisfiable\r\nContent-Range: bytes */{total}\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
            );
            let _ = sock.write_all(hdr.as_bytes()).await;
            return;
        };
        let len = end - start + 1;
        let hdr = format!(
            "HTTP/1.1 206 Partial Content\r\nContent-Type: {}\r\nAccept-Ranges: bytes\r\nContent-Range: bytes {start}-{end}/{total}\r\nContent-Length: {len}\r\nCache-Control: public, max-age={DISK_TTL_SECS}\r\nConnection: close\r\n\r\n",
            entry.content_type
        );
        let _ = sock.write_all(hdr.as_bytes()).await;
        if method != "HEAD" {
            let _ = copy_payload_range(entry, start, len, &mut sock).await;
        }
    } else {
        let hdr = format!(
            "HTTP/1.1 200 OK\r\nContent-Type: {}\r\nAccept-Ranges: bytes\r\nContent-Length: {total}\r\nCache-Control: public, max-age={DISK_TTL_SECS}\r\nConnection: close\r\n\r\n",
            entry.content_type
        );
        let _ = sock.write_all(hdr.as_bytes()).await;
        if method != "HEAD" {
            let _ = copy_payload_range(entry, 0, total, &mut sock).await;
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn temp_dir(tag: &str) -> PathBuf {
        let unique = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .map(|d| d.as_nanos())
            .unwrap_or_default();
        std::env::temp_dir().join(format!(
            "amuseic-art-cache-{tag}-{}-{unique}",
            std::process::id()
        ))
    }

    #[test]
    fn disk_entry_round_trips() {
        let dir = temp_dir("round-trip");
        let payload = b"0123456789abcdef";
        let written =
            write_disk_entry(&dir, "round-trip", 0, "video/mp4", payload).expect("entry written");
        assert_eq!(written, payload.len() as u64 + 6 + "video/mp4".len() as u64);

        let entry = open_disk_entry(&dir, "round-trip").expect("entry opens");
        assert_eq!(entry.content_type, "video/mp4");
        assert_eq!(entry.payload_len, payload.len() as u64);

        let offset = entry.payload_offset;
        let mut file = entry.file;
        file.seek(SeekFrom::Start(offset)).unwrap();
        let mut buf = vec![0u8; payload.len()];
        file.read_exact(&mut buf).unwrap();
        assert_eq!(buf, payload);
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn wrong_magic_is_removed() {
        let dir = temp_dir("wrong-magic");
        std::fs::create_dir_all(&dir).unwrap();
        let path = dir.join("bad.bin");
        std::fs::write(&path, b"NOPE\x00\x00payload").unwrap();

        assert!(open_disk_entry(&dir, "bad").is_none());
        assert!(!path.exists());
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[tokio::test]
    async fn copy_payload_range_copies_requested_bytes() {
        let dir = temp_dir("copy-range");
        write_disk_entry(&dir, "range", 0, "video/mp4", b"0123456789").unwrap();
        let entry = open_disk_entry(&dir, "range").unwrap();

        let mut out = Vec::new();
        let copied = copy_payload_range(entry, 3, 4, &mut out).await.unwrap();
        assert_eq!(copied, 4);
        assert_eq!(out, b"3456");
        let _ = std::fs::remove_dir_all(&dir);
    }
}
