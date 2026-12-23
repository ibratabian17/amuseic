use crate::cenc::{self, TrackEncryptionDefaults};
use crate::hls::should_send_apple_auth;
use reqwest::Client;
use serde::Serialize;
use std::collections::{HashMap, VecDeque};

const MAX_VIDEO_CACHE_BYTES: usize = 48 * 1024 * 1024;
use std::sync::Arc;
use std::sync::Mutex as StdMutex;
use std::sync::atomic::{AtomicBool, AtomicUsize, Ordering};
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::TcpListener;
use tokio::sync::{Notify, RwLock, Semaphore};

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct SubtitleCue {
    pub start_ms: u64,
    pub end_ms: u64,
    pub text: String,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct SubtitleTrack {
    pub language: String,
    pub name: String,
    pub cues: Vec<SubtitleCue>,
}

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
pub struct VideoAudioTrack {
    pub index: usize,
    pub name: String,
    pub language: String,
    pub channels: String,
    pub is_default: bool,
}

pub struct LazyTrackCrypto {
    pub defaults: TrackEncryptionDefaults,
    pub keys: HashMap<[u8; 16], [u8; 16]>,
}

#[derive(Clone)]
pub struct LazyHlsSegment {
    pub url: String,
    pub byterange: Option<(usize, usize)>,
    pub content_type: &'static str,
    pub crypto: Option<Arc<LazyTrackCrypto>>,
    pub next_paths: Vec<String>,
}

pub struct LazyHlsFetcher {
    pub client: Client,
    pub bearer_token: Option<String>,
    pub user_token: Option<String>,
    pub segments: HashMap<String, LazyHlsSegment>,
}

pub struct HlsServeMedia {
    pub master_m3u8: String,
    pub video_m3u8: String,
    pub audio_playlists: Vec<(String, String)>,
    pub default_audio_prefix: Option<String>,
    pub files: HashMap<String, (&'static str, Vec<u8>)>,
    pub lazy: Option<LazyHlsFetcher>,
}

struct ServerStopGuard {
    stop: Arc<AtomicBool>,
    notify: Arc<Notify>,
}

impl Drop for ServerStopGuard {
    fn drop(&mut self) {
        self.stop.store(true, Ordering::SeqCst);
        self.notify.notify_waiters();
    }
}

#[derive(Clone)]
pub struct LocalHlsServerHandle {
    pub master_url: String,
    _guard: Arc<ServerStopGuard>,
}

impl std::fmt::Debug for LocalHlsServerHandle {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("LocalHlsServerHandle")
            .field("master_url", &self.master_url)
            .finish()
    }
}

struct SegmentCache {
    map: HashMap<String, Arc<Vec<u8>>>,
    order: VecDeque<(String, usize)>,
    total_bytes: usize,
}

impl SegmentCache {
    fn new() -> Self {
        Self {
            map: HashMap::new(),
            order: VecDeque::new(),
            total_bytes: 0,
        }
    }

    fn get(&self, key: &str) -> Option<&Arc<Vec<u8>>> {
        self.map.get(key)
    }

    fn contains_key(&self, key: &str) -> bool {
        self.map.contains_key(key)
    }

    fn insert(&mut self, key: String, data: Arc<Vec<u8>>) {
        let len = data.len();
        if let Some(prev) = self.map.insert(key.clone(), data) {
            self.total_bytes = self.total_bytes.saturating_sub(prev.len());
        }
        self.total_bytes = self.total_bytes.saturating_add(len);
        self.order.push_back((key, len));
        while self.total_bytes > MAX_VIDEO_CACHE_BYTES && self.map.len() > 2 {
            let Some((old_key, _)) = self.order.pop_front() else {
                break;
            };
            if let Some(removed) = self.map.remove(&old_key) {
                self.total_bytes = self.total_bytes.saturating_sub(removed.len());
            }
        }
    }
}

struct LazyState {
    fetcher: LazyHlsFetcher,
    cache: RwLock<SegmentCache>,
    in_flight: StdMutex<HashMap<String, Arc<Notify>>>,
}

async fn fetch_and_cache_segment(
    state: &Arc<LazyState>,
    path: &str,
) -> Option<(&'static str, Arc<Vec<u8>>)> {
    let seg = state.fetcher.segments.get(path)?.clone();

    loop {
        if let Some(hit) = state.cache.read().await.get(path).cloned() {
            return Some((seg.content_type, hit));
        }

        struct VideoInFlightGuard<'a> {
            state: &'a LazyState,
            path: String,
        }
        impl Drop for VideoInFlightGuard<'_> {
            fn drop(&mut self) {
                let done = self
                    .state
                    .in_flight
                    .lock()
                    .ok()
                    .and_then(|mut map| map.remove(&self.path));
                if let Some(notify) = done {
                    notify.notify_waiters();
                }
            }
        }

        let wait_fut = {
            let mut inflight = match state.in_flight.lock() {
                Ok(g) => g,
                Err(e) => e.into_inner(),
            };
            if let Some(existing) = inflight.get(path).cloned() {
                Some(existing.notified_owned())
            } else {
                inflight.insert(path.to_owned(), Arc::new(Notify::new()));
                None
            }
        };

        if let Some(notified) = wait_fut {
            let _ = tokio::time::timeout(std::time::Duration::from_secs(20), notified).await;
            continue;
        }
        let _in_flight_guard = VideoInFlightGuard {
            state,
            path: path.to_owned(),
        };

        let mut req = state.fetcher.client.get(&seg.url);
        if should_send_apple_auth(&seg.url) {
            if let Some(dev) = state
                .fetcher
                .bearer_token
                .as_deref()
                .filter(|s| !s.is_empty())
            {
                req = req.header("Authorization", format!("Bearer {dev}"));
            }
            if let Some(ut) = state
                .fetcher
                .user_token
                .as_deref()
                .filter(|s| !s.is_empty())
            {
                req = req.header("Media-User-Token", ut);
            }
        }
        if let Some((len, off)) = seg.byterange
            && len > 0
        {
            let end = off.saturating_add(len).saturating_sub(1);
            req = req.header("Range", format!("bytes={off}-{end}"));
        }

        let fetched = async {
            let resp = req.send().await.ok()?;
            if !resp.status().is_success() {
                return None;
            }
            let raw = resp.bytes().await.ok()?.to_vec();
            let plain = if let Some(ref crypto) = seg.crypto {
                cenc::decrypt_fragment_buffer(&raw, Some(&crypto.defaults), &crypto.keys).ok()?
            } else {
                raw
            };
            Some(Arc::new(plain))
        }
        .await;

        if let Some(ref data) = fetched {
            state
                .cache
                .write()
                .await
                .insert(path.to_owned(), Arc::clone(data));
        }

        drop(_in_flight_guard);
        return fetched.map(|d| (seg.content_type, d));
    }
}

pub async fn start_local_hls_server(media: HlsServeMedia) -> std::io::Result<LocalHlsServerHandle> {
    let listener = TcpListener::bind("0.0.0.0:0").await?;
    let port = listener.local_addr()?.port();
    let master_url = format!("http://127.0.0.1:{port}/master.m3u8");
    let stop = Arc::new(AtomicBool::new(false));
    let stop_flag = stop.clone();

    let mut routes: HashMap<String, (&'static str, Arc<Vec<u8>>)> = media
        .files
        .into_iter()
        .map(|(k, (ct, v))| (k, (ct, Arc::new(v))))
        .collect();
    routes.insert(
        "/master.m3u8".into(),
        (
            "application/vnd.apple.mpegurl",
            Arc::new(media.master_m3u8.into_bytes()),
        ),
    );
    routes.insert(
        "/video.m3u8".into(),
        (
            "application/vnd.apple.mpegurl",
            Arc::new(media.video_m3u8.into_bytes()),
        ),
    );
    for (path, playlist) in media.audio_playlists {
        routes.insert(
            path,
            (
                "application/vnd.apple.mpegurl",
                Arc::new(playlist.into_bytes()),
            ),
        );
    }
    let default_audio_prefix = media.default_audio_prefix;
    let routes = Arc::new(routes);
    let stop_notify = Arc::new(Notify::new());
    let lazy_state = media.lazy.map(|fetcher| {
        Arc::new(LazyState {
            fetcher,
            cache: RwLock::new(SegmentCache::new()),
            in_flight: StdMutex::new(HashMap::new()),
        })
    });

    let prefetch_cursor = Arc::new(AtomicUsize::new(0));
    if let Some(ref st) = lazy_state {
        let mut video_count = 0usize;
        while st
            .fetcher
            .segments
            .contains_key(&format!("/video/seg_{video_count}.m4s"))
        {
            video_count += 1;
        }
        let mut audio_count = 0usize;
        if let Some(ref audio_prefix) = default_audio_prefix {
            while st
                .fetcher
                .segments
                .contains_key(&format!("/{audio_prefix}/seg_{audio_count}.m4s"))
            {
                audio_count += 1;
            }
        }
        let max_idx = video_count.max(audio_count);
        if max_idx > 0 {
            let st_bg = Arc::clone(st);
            let stop_bg = stop_flag.clone();
            let cursor_bg = Arc::clone(&prefetch_cursor);
            let audio_prefix_bg = default_audio_prefix.clone();
            tokio::spawn(async move {
                // Prioritize seg_0 (default audio + video) exclusively first so first-frame startup
                // gets 100% of download bandwidth instead of competing with later segments.
                let a0_path = audio_prefix_bg
                    .as_deref()
                    .map(|p| format!("/{p}/seg_0.m4s"));
                let v0 = "/video/seg_0.m4s";
                let a0_fut = async {
                    if let Some(ref a0) = a0_path
                        && st_bg.fetcher.segments.contains_key(a0)
                        && !stop_bg.load(Ordering::SeqCst)
                    {
                        let _ = fetch_and_cache_segment(&st_bg, a0).await;
                    }
                };
                let v0_fut = async {
                    if st_bg.fetcher.segments.contains_key(v0) && !stop_bg.load(Ordering::SeqCst) {
                        let _ = fetch_and_cache_segment(&st_bg, v0).await;
                    }
                };
                tokio::join!(a0_fut, v0_fut);

                let sem = Arc::new(Semaphore::new(4));
                const PREFETCH_WINDOW: usize = 6;
                let mut i = 1usize;
                let mut prefixes: Vec<String> = Vec::with_capacity(2);
                if let Some(ref p) = audio_prefix_bg {
                    prefixes.push(p.clone());
                }
                prefixes.push("video".into());
                while !stop_bg.load(Ordering::SeqCst) {
                    let target = cursor_bg.load(Ordering::Relaxed);
                    if target > i && target < max_idx {
                        i = target;
                    }
                    let window_end = target.saturating_add(PREFETCH_WINDOW).min(max_idx);
                    if i >= window_end {
                        tokio::time::sleep(std::time::Duration::from_millis(250)).await;
                        continue;
                    }
                    let idx = i;
                    i += 1;
                    for prefix in &prefixes {
                        if stop_bg.load(Ordering::SeqCst) {
                            break;
                        }
                        let p = format!("/{prefix}/seg_{idx}.m4s");
                        if !st_bg.fetcher.segments.contains_key(&p) {
                            continue;
                        }
                        if st_bg.cache.read().await.contains_key(&p) {
                            continue;
                        }
                        let Ok(permit) = Arc::clone(&sem).acquire_owned().await else {
                            return;
                        };
                        let st_w = Arc::clone(&st_bg);
                        let stop_w = stop_bg.clone();
                        tokio::spawn(async move {
                            let _p = permit;
                            if !stop_w.load(Ordering::SeqCst) {
                                let _ = fetch_and_cache_segment(&st_w, &p).await;
                            }
                        });
                    }
                }
            });
        }
    }

    let stop_notify_srv = Arc::clone(&stop_notify);
    tokio::spawn(async move {
        loop {
            if stop_flag.load(Ordering::SeqCst) {
                break;
            }
            let accept = tokio::select! {
                res = listener.accept() => res,
                _ = stop_notify_srv.notified() => break,
            };
            let Ok((mut sock, _)) = accept else {
                continue;
            };
            let _ = sock.set_nodelay(true);
            let routes = routes.clone();
            let lazy_state = lazy_state.clone();
            let stop_req = stop_flag.clone();
            let cursor_req = Arc::clone(&prefetch_cursor);
            tokio::spawn(async move {
                let mut req_bytes = Vec::with_capacity(1024);
                let mut tmp = [0u8; 2048];
                while req_bytes.len() < 8192 {
                    let read_res = tokio::time::timeout(
                        std::time::Duration::from_secs(5),
                        sock.read(&mut tmp),
                    )
                    .await;
                    let Ok(Ok(n)) = read_res else {
                        return;
                    };
                    if n == 0 {
                        break;
                    }
                    req_bytes.extend_from_slice(&tmp[..n]);
                    if req_bytes.windows(4).any(|w| w == b"\r\n\r\n") {
                        break;
                    }
                }
                if req_bytes.is_empty() {
                    return;
                }
                let req = String::from_utf8_lossy(&req_bytes);
                let mut lines = req.lines();
                let first = lines.next().unwrap_or("");
                let mut parts = first.split_whitespace();
                let method = parts.next().unwrap_or("GET");
                let raw_path = parts.next().unwrap_or("/");
                let path = raw_path.split('?').next().unwrap_or(raw_path);

                if method.eq_ignore_ascii_case("OPTIONS") {
                    let _ = sock
                        .write_all(
                            b"HTTP/1.1 204 No Content\r\n                              Access-Control-Allow-Origin: *\r\n                              Access-Control-Allow-Methods: GET, HEAD, OPTIONS\r\n                              Access-Control-Allow-Headers: Range\r\n                              Content-Length: 0\r\n                              Connection: close\r\n\r\n",
                        )
                        .await;
                    return;
                }

                let mut range_hdr: Option<&str> = None;
                for line in lines {
                    if let Some((k, v)) = line.split_once(':')
                        && k.trim().eq_ignore_ascii_case("range")
                    {
                        range_hdr = Some(v.trim());
                        break;
                    }
                }

                let resolved: Option<(&'static str, Arc<Vec<u8>>)> =
                    if let Some((ct, data)) = routes.get(path) {
                        Some((*ct, Arc::clone(data)))
                    } else if let Some(ref st) = lazy_state {
                        if let Some(num_str) = path
                            .rsplit_once("seg_")
                            .and_then(|(_, rest)| rest.strip_suffix(".m4s"))
                            && let Ok(req_idx) = num_str.parse::<usize>()
                        {
                            cursor_req.store(req_idx.saturating_add(1), Ordering::Relaxed);
                        }
                        if !stop_req.load(Ordering::SeqCst)
                            && let Some(seg) = st.fetcher.segments.get(path)
                        {
                            for next_p in &seg.next_paths {
                                let st_bg = Arc::clone(st);
                                let p_bg = next_p.clone();
                                let stop_bg = stop_req.clone();
                                tokio::spawn(async move {
                                    if !stop_bg.load(Ordering::SeqCst) {
                                        let _ = fetch_and_cache_segment(&st_bg, &p_bg).await;
                                    }
                                });
                            }
                        }
                        fetch_and_cache_segment(st, path).await
                    } else {
                        None
                    };

                let Some((ctype, data)) = resolved else {
                    let _ = sock
                        .write_all(b"HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                        .await;
                    return;
                };

                let total = data.len();
                let mut start = 0usize;
                let mut end = total.saturating_sub(1);
                let mut is_partial = false;
                if let Some(r) = range_hdr.and_then(|s| s.strip_prefix("bytes="))
                    && let Some((a, b)) = r.split_once('-')
                    && let Ok(sa) = a.trim().parse::<usize>()
                {
                    start = sa.min(total);
                    end = b
                        .trim()
                        .parse::<usize>()
                        .map(|eb| eb.min(total.saturating_sub(1)))
                        .unwrap_or_else(|_| total.saturating_sub(1));
                    is_partial = start <= end && total > 0;
                }

                let slice = if total == 0 || start >= total || start > end {
                    &[][..]
                } else {
                    &data[start..=end]
                };
                let status = if is_partial {
                    "206 Partial Content"
                } else {
                    "200 OK"
                };
                let range_line = if is_partial {
                    format!("Content-Range: bytes {start}-{end}/{total}\r\n")
                } else {
                    String::new()
                };
                let hdr = format!(
                    "HTTP/1.1 {status}\r\nContent-Type: {ctype}\r\nAccept-Ranges: bytes\r\nCache-Control: public, max-age=3600\r\nAccess-Control-Allow-Origin: *\r\nAccess-Control-Allow-Headers: Range\r\n{range_line}Content-Length: {}\r\nConnection: close\r\n\r\n",
                    slice.len()
                );
                let _ = sock.write_all(hdr.as_bytes()).await;
                if method != "HEAD" && !slice.is_empty() {
                    let _ = sock.write_all(slice).await;
                }
            });
        }
    });

    Ok(LocalHlsServerHandle {
        master_url,
        _guard: Arc::new(ServerStopGuard {
            stop,
            notify: stop_notify,
        }),
    })
}
