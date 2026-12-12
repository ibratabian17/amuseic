// Adapted from YouLyPlus (https://github.com/ibratabian17/YouLyPlus), licensed under Apache-2.0.

use std::collections::{HashMap, HashSet};
use std::path::PathBuf;
use std::sync::{LazyLock, Mutex};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use amuseic_lyrics::external::{
    parse_kpoe_json, parse_lrclib_json, parse_unison_json, score_lyrics,
};
use amuseic_lyrics::{ParseOptions, ParsedLyrics, parse_lyrics_with_options};
use reqwest::Client;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use tokio::task::JoinSet;
use tokio::time::Instant;

const KPOE_SERVERS: &[&str] = &[
    "https://lyricsplus.prjktla.my.id",
    "https://lyricsplus.binimum.org",
    "https://lyricsplus.prjktla.workers.dev",
];
const DEFAULT_PROVIDER_ORDER: &str = "kpoe,lrcred,unison,lrclib";
const DEFAULT_KPOE_SOURCE_ORDER: &str = "lyricsplus,qq";
const CACHE_TTL_AGGRESSIVE_SECS: u64 = 24 * 60 * 60;
const CACHE_TTL_MODERATE_SECS: u64 = 12 * 60 * 60;
const SMART_PICKER_GRACE_MS: u64 = 2000;

const LRCRED_BASE_URL: &str = "https://lrc.red/api/v1";
const UNISON_BASE_URL: &str = "https://unison.boidu.dev";
const LRCLIB_BASE_URL: &str = "https://lrclib.net/api/get";

const MODIFIER_KEYWORDS: &[&str] = &[
    "slowed",
    "reverb",
    "remix",
    "mixed",
    "dj mix",
    "mashup",
    "cover",
    "tribute",
    "karaoke",
    "instrumental",
    "acoustic",
    "sped up",
    "speed up",
    "live",
    "edit",
    "versión",
    "version",
    "bpm",
    "guitar",
    "piano",
    "lofi",
    "lo-fi",
    "nightcore",
    "club mix",
    "extended mix",
    "radio edit",
];

static EXT_HTTP_CLIENT: LazyLock<Client> = LazyLock::new(|| {
    Client::builder()
        .timeout(Duration::from_secs(8))
        .user_agent("Amuseic/0.1 (YouLyPlus-ExternalLyrics)")
        .build()
        .unwrap_or_else(|_| Client::new())
});

static LAST_KPOE_SERVER: LazyLock<Mutex<Option<String>>> = LazyLock::new(|| Mutex::new(None));

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase", default)]
pub struct LyricsConfig {
    pub lyrics_provider_order: String,
    pub lyrics_source_order: String,
    pub custom_kpoe_url: String,
    pub prefer_unison_video: bool,
    pub cache_strategy: String,
    pub translation_provider: String,
    pub romanization_provider: String,
    pub transliteration_target_script: String,
    pub override_translate_target: bool,
    pub custom_translate_target: String,
    pub gemini_api_key: String,
    pub gemini_model: String,
    pub gemini_romanization_model: String,
    pub open_router_api_key: String,
    pub open_router_model: String,
    pub deepl_api_key: String,
    pub override_gemini_prompt: bool,
    pub custom_gemini_prompt: String,
    pub override_gemini_romanize_prompt: bool,
    pub custom_gemini_romanize_prompt: String,
}

impl Default for LyricsConfig {
    fn default() -> Self {
        Self {
            lyrics_provider_order: DEFAULT_PROVIDER_ORDER.to_owned(),
            lyrics_source_order: DEFAULT_KPOE_SOURCE_ORDER.to_owned(),
            custom_kpoe_url: String::new(),
            prefer_unison_video: false,
            cache_strategy: "aggressive".to_owned(),
            translation_provider: "google".to_owned(),
            romanization_provider: "offline".to_owned(),
            transliteration_target_script: "latin".to_owned(),
            override_translate_target: false,
            custom_translate_target: String::new(),
            gemini_api_key: String::new(),
            gemini_model: "gemini-2.5-flash".to_owned(),
            gemini_romanization_model: "gemini-2.5-flash".to_owned(),
            open_router_api_key: String::new(),
            open_router_model: "google/gemini-2.0-flash-001".to_owned(),
            deepl_api_key: String::new(),
            override_gemini_prompt: false,
            custom_gemini_prompt: String::new(),
            override_gemini_romanize_prompt: false,
            custom_gemini_romanize_prompt: String::new(),
        }
    }
}

impl LyricsConfig {
    pub fn from_json(raw: &str) -> Self {
        serde_json::from_str(raw).unwrap_or_default()
    }

    pub fn normalized_kpoe_source_order(&self) -> String {
        let mut sources: Vec<String> = self
            .lyrics_source_order
            .split(',')
            .map(|s| s.trim().to_ascii_lowercase())
            .filter(|s| matches!(s.as_str(), "lyricsplus" | "qq"))
            .collect();
        let mut deduped = Vec::new();
        for s in sources.drain(..) {
            if !deduped.contains(&s) {
                deduped.push(s);
            }
        }
        if deduped.is_empty() {
            DEFAULT_KPOE_SOURCE_ORDER.to_owned()
        } else {
            deduped.join(",")
        }
    }

    pub fn normalized_provider_order(&self, is_video: bool) -> Vec<String> {
        let mut list: Vec<String> = self
            .lyrics_provider_order
            .split(',')
            .map(|p| {
                let t = p.trim();
                if t.eq_ignore_ascii_case("binilyrics") {
                    "lrcred".to_owned()
                } else if t.eq_ignore_ascii_case("customkpoe") {
                    "customKpoe".to_owned()
                } else {
                    t.to_ascii_lowercase()
                }
            })
            .filter(|p| {
                matches!(
                    p.as_str(),
                    "kpoe" | "customKpoe" | "unison" | "lrcred" | "lrclib"
                )
            })
            .collect();

        let mut deduped = Vec::new();
        for p in list.drain(..) {
            if !deduped.contains(&p) {
                deduped.push(p);
            }
        }

        if deduped.is_empty() {
            deduped = vec![
                "kpoe".to_owned(),
                "lrcred".to_owned(),
                "unison".to_owned(),
                "lrclib".to_owned(),
            ];
        }

        if self.custom_kpoe_url.trim().is_empty() {
            deduped.retain(|p| p != "customKpoe");
        }

        if self.prefer_unison_video
            && is_video
            && let Some(pos) = deduped.iter().position(|p| p == "unison")
            && pos > 0
        {
            let u = deduped.remove(pos);
            deduped.insert(0, u);
        }

        deduped
    }

    pub fn cache_ttl_secs(&self) -> Option<u64> {
        match self.cache_strategy.trim().to_ascii_lowercase().as_str() {
            "none" => None,
            "moderate" => Some(CACHE_TTL_MODERATE_SECS),
            _ => Some(CACHE_TTL_AGGRESSIVE_SECS),
        }
    }

    pub fn custom_kpoe_url_opt(&self) -> Option<&str> {
        let trimmed = self.custom_kpoe_url.trim();
        if trimmed.is_empty() {
            None
        } else {
            Some(trimmed)
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct CachedLyricsEntry {
    pub song_id: String,
    pub provider: String,
    pub parsed: ParsedLyrics,
}

#[derive(Debug, Serialize, Deserialize)]
struct DiskExternalCacheEntry {
    cached_at_epoch_secs: u64,
    song_id: String,
    provider: String,
    parsed: ParsedLyrics,
}

static SESSION_LYRICS_CACHE: LazyLock<Mutex<HashMap<String, CachedLyricsEntry>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));

static SONG_PROVIDERS_CACHE: LazyLock<Mutex<HashMap<String, HashMap<String, ParsedLyrics>>>> =
    LazyLock::new(|| Mutex::new(HashMap::new()));

pub(crate) fn now_epoch_secs() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs()
}

pub(crate) fn external_lyrics_cache_dir() -> PathBuf {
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
    base.join("external_lyrics")
}

pub(crate) fn fnv1a_hex(input: &str) -> String {
    let mut hash: u64 = 0xcbf29ce484222325;
    for &b in input.as_bytes() {
        hash ^= b as u64;
        hash = hash.wrapping_mul(0x100000001b3);
    }
    format!("{hash:016x}")
}

pub fn get_cached_session_lyrics(key: &str) -> Option<CachedLyricsEntry> {
    SESSION_LYRICS_CACHE
        .lock()
        .ok()
        .and_then(|map| map.get(key).cloned())
}

pub fn put_cached_session_lyrics(key: String, entry: CachedLyricsEntry) {
    if let Ok(mut map) = SESSION_LYRICS_CACHE.lock() {
        if map.len() >= 128
            && let Some(first_key) = map.keys().next().cloned()
        {
            map.remove(&first_key);
        }
        map.insert(key, entry);
    }
}

pub fn put_song_provider_cache(song_key: &str, provider: &str, parsed: ParsedLyrics) {
    if parsed.lines.is_empty() {
        return;
    }
    if let Ok(mut map) = SONG_PROVIDERS_CACHE.lock() {
        if map.len() >= 32
            && !map.contains_key(song_key)
            && let Some(first_key) = map.keys().next().cloned()
        {
            map.remove(&first_key);
        }
        map.entry(song_key.to_owned())
            .or_default()
            .insert(provider.to_ascii_lowercase(), parsed);
    }
}

pub fn get_song_provider_cache(song_key: &str, provider: &str) -> Option<ParsedLyrics> {
    SONG_PROVIDERS_CACHE.lock().ok().and_then(|map| {
        map.get(song_key)
            .and_then(|m| m.get(&provider.to_ascii_lowercase()).cloned())
    })
}

pub fn get_cached_external_disk(key: &str, ttl_secs: Option<u64>) -> Option<CachedLyricsEntry> {
    let ttl = ttl_secs?;
    let path = external_lyrics_cache_dir().join(format!("{}.json", fnv1a_hex(key)));
    get_cached_external_disk_at(&path, now_epoch_secs(), ttl)
}

fn get_cached_external_disk_at(
    path: &std::path::Path,
    now_secs: u64,
    ttl_secs: u64,
) -> Option<CachedLyricsEntry> {
    let raw = std::fs::read_to_string(path).ok()?;
    let entry: DiskExternalCacheEntry = serde_json::from_str(&raw).ok()?;
    if now_secs.saturating_sub(entry.cached_at_epoch_secs) >= ttl_secs {
        let _ = std::fs::remove_file(path);
        return None;
    }
    Some(CachedLyricsEntry {
        song_id: entry.song_id,
        provider: entry.provider,
        parsed: entry.parsed,
    })
}

pub fn put_cached_external_disk(key: &str, entry: &CachedLyricsEntry, ttl_secs: Option<u64>) {
    if ttl_secs.is_none() {
        return;
    }
    let dir = external_lyrics_cache_dir();
    let path = dir.join(format!("{}.json", fnv1a_hex(key)));
    put_cached_external_disk_at(&path, entry, now_epoch_secs());
}

pub(crate) fn atomic_write(path: &std::path::Path, data: &[u8]) -> std::io::Result<()> {
    static COUNTER: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    if let Some(parent) = path.parent() {
        std::fs::create_dir_all(parent)?;
    }
    let seq = COUNTER.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
    let mut tmp_name = path
        .file_name()
        .map(|n| n.to_os_string())
        .unwrap_or_else(|| std::ffi::OsString::from("file"));
    tmp_name.push(format!(".tmp.{}.{seq}", std::process::id()));
    let tmp_path = path.with_file_name(tmp_name);
    std::fs::write(&tmp_path, data)?;
    if let Err(rename_err) = std::fs::rename(&tmp_path, path) {
        #[cfg(windows)]
        {
            let _ = std::fs::remove_file(path);
            if std::fs::rename(&tmp_path, path).is_ok() {
                return Ok(());
            }
        }
        let _ = std::fs::remove_file(&tmp_path);
        return Err(rename_err);
    }
    Ok(())
}

fn put_cached_external_disk_at(path: &std::path::Path, entry: &CachedLyricsEntry, now_secs: u64) {
    let disk_entry = DiskExternalCacheEntry {
        cached_at_epoch_secs: now_secs,
        song_id: entry.song_id.clone(),
        provider: entry.provider.clone(),
        parsed: entry.parsed.clone(),
    };
    if let Ok(json) = serde_json::to_string(&disk_entry) {
        let _ = atomic_write(path, json.as_bytes());
    }
}

pub fn clear_all_lyrics_caches() {
    if let Ok(mut map) = SESSION_LYRICS_CACHE.lock() {
        map.clear();
    }
    if let Ok(mut map) = SONG_PROVIDERS_CACHE.lock() {
        map.clear();
    }
    let dir = external_lyrics_cache_dir();
    if dir.exists() {
        let _ = std::fs::remove_dir_all(&dir);
    }
    crate::lyrics_translation::clear_translation_caches();
}

#[derive(Debug, Clone)]
pub struct TrackLyricsQuery {
    pub title: String,
    pub artist: String,
    pub album: String,
    pub duration_secs: f64,
    pub is_video: bool,
    pub isrc: Option<String>,
}

impl TrackLyricsQuery {
    pub fn cache_key(&self) -> String {
        let dur = if self.duration_secs > 0.0 {
            (self.duration_secs.round() as u64).to_string()
        } else {
            String::new()
        };
        format!(
            "{} - {} - {} - {}",
            self.title, self.artist, self.album, dur
        )
    }
}

fn clean_video_title(title: &str) -> String {
    title
        .replace("(Official Video)", "")
        .replace("(Official Music Video)", "")
        .trim()
        .to_owned()
}

fn build_kpoe_findlyrics_url(query: &TrackLyricsQuery) -> String {
    let mut params: Vec<(&str, String)> = Vec::new();
    if !query.title.is_empty() {
        params.push(("title", query.title.clone()));
    }
    if !query.artist.is_empty() {
        params.push(("artist", query.artist.clone()));
    }
    if !query.album.is_empty() {
        params.push(("album", query.album.clone()));
    }
    if query.duration_secs > 0.0 {
        params.push(("duration", (query.duration_secs.round() as u64).to_string()));
    }
    let qs = serde_urlencoded_pairs(&params);
    if qs.is_empty() {
        "https://youlyplus.prjktla.my.id/findlyrics.html".to_owned()
    } else {
        format!("https://youlyplus.prjktla.my.id/findlyrics.html?{qs}")
    }
}

fn serde_urlencoded_pairs(pairs: &[(&str, String)]) -> String {
    let mut out = String::new();
    for (idx, (k, v)) in pairs.iter().enumerate() {
        if idx > 0 {
            out.push('&');
        }
        out.push_str(k);
        out.push('=');
        for b in v.as_bytes() {
            match b {
                b'A'..=b'Z' | b'a'..=b'z' | b'0'..=b'9' | b'-' | b'_' | b'.' | b'~' => {
                    out.push(*b as char);
                }
                b' ' => out.push('+'),
                _ => {
                    const HEX: &[u8; 16] = b"0123456789ABCDEF";
                    out.push('%');
                    out.push(HEX[(b >> 4) as usize] as char);
                    out.push(HEX[(b & 0x0f) as usize] as char);
                }
            }
        }
    }
    out
}

fn prioritized_kpoe_servers() -> Vec<String> {
    let last = LAST_KPOE_SERVER.lock().ok().and_then(|g| g.clone());
    let mut out = Vec::with_capacity(KPOE_SERVERS.len());
    if let Some(ref l) = last
        && KPOE_SERVERS.contains(&l.as_str())
    {
        out.push(l.clone());
    }
    for &srv in KPOE_SERVERS {
        if last.as_deref() != Some(srv) {
            out.push(srv.to_owned());
        }
    }
    out
}

async fn fetch_kpoe_from_base(
    base_url: &str,
    query: &TrackLyricsQuery,
    source_order: &str,
    force_reload: bool,
    opts: &ParseOptions,
) -> Option<ParsedLyrics> {
    let endpoint = format!("{}/v2/lyrics/get", base_url.trim_end_matches('/'));
    let mut attempts = Vec::new();
    attempts.push(query.clone());
    if query.isrc.is_some() {
        let mut no_isrc = query.clone();
        no_isrc.isrc = None;
        attempts.push(no_isrc);
    }

    for attempt in attempts {
        let mut params: Vec<(&str, String)> = vec![
            ("title", attempt.title.clone()),
            ("artist", attempt.artist.clone()),
        ];
        if !source_order.trim().is_empty() {
            params.push(("source", source_order.trim().to_owned()));
        }
        if attempt.duration_secs > 0.0 {
            params.push((
                "duration",
                (attempt.duration_secs.round() as u64).to_string(),
            ));
        }
        if !attempt.album.is_empty() {
            params.push(("album", attempt.album.clone()));
        }
        if let Some(ref isrc) = attempt.isrc
            && !isrc.trim().is_empty()
        {
            params.push(("isrc", isrc.trim().to_owned()));
        }
        if force_reload {
            params.push(("forceReload", "true".to_owned()));
        }

        let Ok(resp) = EXT_HTTP_CLIENT.get(&endpoint).query(&params).send().await else {
            continue;
        };
        if resp.status().is_success() {
            let Ok(body) = resp.text().await else {
                continue;
            };
            if let Some(mut parsed) = parse_kpoe_json(&body, opts) {
                if parsed.source_name.is_none() {
                    parsed.source_name = Some("Lyrics+".to_owned());
                }
                if parsed.source_url.is_none() {
                    parsed.source_url = Some(build_kpoe_findlyrics_url(&attempt));
                }
                return Some(parsed);
            }
        } else if resp.status().as_u16() != 404 {
            return None;
        }
    }
    None
}

async fn fetch_kpoe(
    query: &TrackLyricsQuery,
    custom_url: Option<&str>,
    source_order: &str,
    force_reload: bool,
    opts: &ParseOptions,
) -> Option<ParsedLyrics> {
    if let Some(custom) = custom_url.map(str::trim).filter(|s| !s.is_empty()) {
        if let Some(p) = fetch_kpoe_from_base(custom, query, source_order, force_reload, opts).await
        {
            return Some(p);
        }
        if query.is_video {
            let clean = clean_video_title(&query.title);
            let mut q2 = query.clone();
            q2.title = clean;
            q2.duration_secs = 0.0;
            if let Some(p) =
                fetch_kpoe_from_base(custom, &q2, source_order, force_reload, opts).await
            {
                return Some(p);
            }
        }
        return None;
    }

    for srv in prioritized_kpoe_servers() {
        if let Some(p) = fetch_kpoe_from_base(&srv, query, source_order, force_reload, opts).await {
            if let Ok(mut guard) = LAST_KPOE_SERVER.lock() {
                *guard = Some(srv);
            }
            return Some(p);
        }
        if query.is_video {
            let clean = clean_video_title(&query.title);
            if clean != query.title || query.duration_secs > 0.0 {
                let mut q2 = query.clone();
                q2.title = clean;
                q2.duration_secs = 0.0;
                if let Some(p) =
                    fetch_kpoe_from_base(&srv, &q2, source_order, force_reload, opts).await
                {
                    if let Ok(mut guard) = LAST_KPOE_SERVER.lock() {
                        *guard = Some(srv);
                    }
                    return Some(p);
                }
            }
        }
    }
    None
}

fn normalize_match_str(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    let mut prev_space = true;
    for ch in s.to_lowercase().chars() {
        if ch.is_alphanumeric() {
            out.push(ch);
            prev_space = false;
        } else if !prev_space {
            out.push(' ');
            prev_space = true;
        }
    }
    out.trim().to_owned()
}

fn strip_bracketed_tags(input: &str) -> String {
    const TAG_PREFIXES: &[&str] = &[
        "feat.",
        "feat",
        "ft.",
        "ft",
        "with",
        "prod.",
        "prod",
        "bonus track",
        "remastered",
        "remaster",
        "official",
        "music video",
        "video",
        "audio",
        "lyrics",
        "lyric",
        "visualizer",
        "album version",
        "explicit",
    ];
    let chars: Vec<char> = input.chars().collect();
    let mut out = String::with_capacity(input.len());
    let mut i = 0;
    while i < chars.len() {
        let c = chars[i];
        if c == '(' || c == '[' {
            let close = if c == '(' { ')' } else { ']' };
            if let Some(rel_end) = chars[i + 1..].iter().position(|&x| x == close) {
                let inner: String = chars[i + 1..i + 1 + rel_end].iter().collect();
                let inner_trim = inner.trim().to_lowercase();
                let is_tag = TAG_PREFIXES.iter().any(|pref| {
                    inner_trim == *pref
                        || inner_trim.starts_with(&format!("{pref} "))
                        || inner_trim.starts_with(&format!("{pref}."))
                        || inner_trim.starts_with(&format!("{pref}:"))
                });
                if is_tag {
                    i += rel_end + 2;
                    continue;
                }
            }
        }
        out.push(c);
        i += 1;
    }
    out
}

fn clean_base_title(s: &str) -> String {
    let stripped = strip_bracketed_tags(s);
    let lower = stripped.to_lowercase();
    let mut cut_at = lower.len();
    for marker in [" feat. ", " feat ", " ft. ", " ft ", " with "] {
        if let Some(pos) = lower.find(marker)
            && pos < cut_at
        {
            cut_at = pos;
        }
    }
    normalize_match_str(&lower[..cut_at])
}

fn extract_artists(s: &str) -> Vec<String> {
    let lower = s
        .to_lowercase()
        .replace(" feat. ", ",")
        .replace(" feat ", ",")
        .replace(" ft. ", ",")
        .replace(" ft ", ",")
        .replace(" with ", ",")
        .replace(" x ", ",");
    lower
        .split([',', '&', '/'])
        .map(normalize_match_str)
        .filter(|a| !a.is_empty())
        .collect()
}

fn pick_best_lrcred_match<'a>(query: &TrackLyricsQuery, results: &'a [Value]) -> Option<&'a Value> {
    if results.is_empty() {
        return None;
    }
    if let Some(ref isrc) = query.isrc {
        let target = isrc.trim().to_ascii_uppercase();
        if !target.is_empty()
            && let Some(m) = results.iter().find(|r| {
                r.get("isrc")
                    .and_then(Value::as_str)
                    .is_some_and(|s| s.trim().eq_ignore_ascii_case(&target))
            })
        {
            return Some(m);
        }
    }

    let target_duration = query.duration_secs;
    let target_full_title = normalize_match_str(&query.title);
    let target_base_title = clean_base_title(&query.title);
    let target_artist = normalize_match_str(&query.artist);
    let target_album = normalize_match_str(&query.album);
    let target_artists = extract_artists(&query.artist);

    let title_lower = query.title.to_lowercase();
    let album_lower = query.album.to_lowercase();
    let target_modifiers: Vec<&str> = MODIFIER_KEYWORDS
        .iter()
        .copied()
        .filter(|kw| title_lower.contains(kw) || album_lower.contains(kw))
        .collect();

    let mut best: Option<(&Value, i32)> = None;

    for r in results {
        let has_url = r
            .get("lyricsUrl")
            .and_then(Value::as_str)
            .is_some_and(|s| !s.trim().is_empty());
        if !has_url {
            continue;
        }

        let item_duration = r.get("duration").and_then(Value::as_f64).unwrap_or(0.0);
        if target_duration > 0.0
            && item_duration > 0.0
            && (item_duration - target_duration).abs() > 2.0
        {
            continue;
        }

        let raw_title = r.get("track_name").and_then(Value::as_str).unwrap_or("");
        let raw_artist = r.get("artist_name").and_then(Value::as_str).unwrap_or("");
        let raw_album = r.get("album_name").and_then(Value::as_str).unwrap_or("");

        let item_full_title = normalize_match_str(raw_title);
        let item_base_title = clean_base_title(raw_title);
        let item_artist = normalize_match_str(raw_artist);
        let item_album = normalize_match_str(raw_album);

        let mut score = 0i32;

        if !target_full_title.is_empty() && item_full_title == target_full_title {
            score += 50;
        } else if !target_base_title.is_empty() && !item_base_title.is_empty() {
            if target_base_title == item_base_title {
                score += 35;
            } else if item_base_title.contains(&target_base_title)
                || target_base_title.contains(&item_base_title)
            {
                score += 15;
            } else {
                score -= 40;
            }
        }

        if !target_artist.is_empty() && !item_artist.is_empty() {
            if target_artist == item_artist {
                score += 30;
            } else if item_artist.contains(&target_artist) || target_artist.contains(&item_artist) {
                score += 15;
            } else {
                let item_artists = extract_artists(raw_artist);
                let has_overlap = target_artists.iter().any(|ta| {
                    item_artists
                        .iter()
                        .any(|ia| ia == ta || ia.contains(ta.as_str()) || ta.contains(ia.as_str()))
                });
                if has_overlap {
                    score += 10;
                } else {
                    score -= 50;
                }
            }
        }

        if !target_album.is_empty() && !item_album.is_empty() {
            if target_album == item_album {
                score += 35;
            } else if item_album.contains(&target_album) || target_album.contains(&item_album) {
                score += 20;
            }

            let target_is_single = target_album.contains("single");
            let item_is_single = item_album.contains("single");
            if !target_is_single && item_is_single {
                score -= 15;
            } else if target_is_single && item_is_single {
                score += 10;
            }
        }

        if target_duration > 0.0 && item_duration > 0.0 {
            let diff = (item_duration - target_duration).abs();
            if diff < 0.001 {
                score += 25;
            } else if diff <= 1.0 {
                score += 20;
            } else if diff <= 2.0 {
                score += 15;
            }
        }

        match r.get("timing_type").and_then(Value::as_str).unwrap_or("") {
            "word" => score += 15,
            "line" => score += 8,
            _ => score -= 10,
        }

        let item_title_lower = raw_title.to_lowercase();
        let item_album_lower = raw_album.to_lowercase();
        for &kw in MODIFIER_KEYWORDS {
            if (item_title_lower.contains(kw) || item_album_lower.contains(kw))
                && !target_modifiers.contains(&kw)
            {
                score -= 30;
            }
        }

        if best.is_none_or(|(_, bs)| score > bs) {
            best = Some((r, score));
        }
    }

    best.filter(|(_, s)| *s > 0).map(|(v, _)| v)
}

async fn fetch_lrcred_once(query: &TrackLyricsQuery, opts: &ParseOptions) -> Option<ParsedLyrics> {
    let q_str = format!("{} {}", query.title.trim(), query.artist.trim())
        .trim()
        .to_owned();
    if q_str.is_empty() {
        return None;
    }

    let resp = EXT_HTTP_CLIENT
        .get(LRCRED_BASE_URL)
        .query(&[("q", q_str.as_str())])
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let data: Value = resp.json().await.ok()?;
    let results = data.get("results").and_then(Value::as_array)?;
    let matched = pick_best_lrcred_match(query, results)?;
    let lyrics_url = matched.get("lyricsUrl").and_then(Value::as_str)?;

    let ttml_resp = EXT_HTTP_CLIENT.get(lyrics_url).send().await.ok()?;
    if !ttml_resp.status().is_success() {
        return None;
    }
    let ttml = ttml_resp.text().await.ok()?;
    let mut parsed = parse_lyrics_with_options(&ttml, opts).ok()?;
    if parsed.lines.is_empty() {
        return None;
    }

    let isrc = matched
        .get("isrc")
        .or_else(|| matched.get("id"))
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .or(query.isrc.as_deref());

    parsed.source_name = Some("lrc.red".to_owned());
    parsed.source_url = Some(match isrc {
        Some(code) => format!("https://lrc.red/s/{code}"),
        None => "https://lrc.red/".to_owned(),
    });
    Some(parsed)
}

async fn fetch_lrcred(query: &TrackLyricsQuery, opts: &ParseOptions) -> Option<ParsedLyrics> {
    if let Some(p) = fetch_lrcred_once(query, opts).await {
        return Some(p);
    }
    if query.is_video {
        let clean = clean_video_title(&query.title);
        if clean != query.title || query.duration_secs > 0.0 {
            let mut q2 = query.clone();
            q2.title = clean;
            q2.duration_secs = 0.0;
            return fetch_lrcred_once(&q2, opts).await;
        }
    }
    None
}

async fn fetch_unison_once(query: &TrackLyricsQuery, opts: &ParseOptions) -> Option<ParsedLyrics> {
    let url = format!("{UNISON_BASE_URL}/lyrics");
    let mut params: Vec<(&str, String)> = vec![
        ("song", query.title.clone()),
        ("artist", query.artist.clone()),
    ];
    if !query.album.is_empty() {
        params.push(("album", query.album.clone()));
    }
    if query.duration_secs > 0.0 {
        params.push(("duration", (query.duration_secs.round() as u64).to_string()));
    }

    let resp = EXT_HTTP_CLIENT.get(&url).query(&params).send().await.ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let body = resp.text().await.ok()?;
    parse_unison_json(&body, None, opts)
}

async fn fetch_unison(query: &TrackLyricsQuery, opts: &ParseOptions) -> Option<ParsedLyrics> {
    if let Some(p) = fetch_unison_once(query, opts).await {
        return Some(p);
    }
    if query.is_video {
        let clean = clean_video_title(&query.title);
        if clean != query.title || query.duration_secs > 0.0 {
            let mut q2 = query.clone();
            q2.title = clean;
            q2.duration_secs = 0.0;
            return fetch_unison_once(&q2, opts).await;
        }
    }
    None
}

async fn fetch_lrclib_once(query: &TrackLyricsQuery, opts: &ParseOptions) -> Option<ParsedLyrics> {
    let mut params: Vec<(&str, String)> = vec![
        ("artist_name", query.artist.clone()),
        ("track_name", query.title.clone()),
    ];
    if !query.album.is_empty() {
        params.push(("album_name", query.album.clone()));
    }
    if query.duration_secs > 0.0 {
        params.push(("duration", (query.duration_secs.round() as u64).to_string()));
    }

    let resp = EXT_HTTP_CLIENT
        .get(LRCLIB_BASE_URL)
        .query(&params)
        .send()
        .await
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let body = resp.text().await.ok()?;
    parse_lrclib_json(&body, opts)
}

async fn fetch_lrclib(query: &TrackLyricsQuery, opts: &ParseOptions) -> Option<ParsedLyrics> {
    if let Some(p) = fetch_lrclib_once(query, opts).await {
        return Some(p);
    }
    if query.is_video {
        let clean = clean_video_title(&query.title);
        if clean != query.title || query.duration_secs > 0.0 {
            let mut q2 = query.clone();
            q2.title = clean;
            q2.duration_secs = 0.0;
            return fetch_lrclib_once(&q2, opts).await;
        }
    }
    None
}

pub async fn fetch_external_specific(
    provider: &str,
    query: &TrackLyricsQuery,
    config: &LyricsConfig,
    force_reload: bool,
    opts: &ParseOptions,
) -> Option<(String, ParsedLyrics)> {
    let p = provider.trim().to_ascii_lowercase();
    let song_key = query.cache_key();
    if !force_reload && let Some(cached) = get_song_provider_cache(&song_key, &p) {
        return Some((p, cached));
    }

    let kpoe_order = config.normalized_kpoe_source_order();
    let res = match p.as_str() {
        "kpoe" | "lyrics+" => fetch_kpoe(query, None, &kpoe_order, force_reload, opts).await,
        "customkpoe" => {
            fetch_kpoe(
                query,
                config.custom_kpoe_url_opt(),
                &kpoe_order,
                force_reload,
                opts,
            )
            .await
        }
        "lyricsplus" | "qq" => {
            let mut r = fetch_kpoe(query, None, &p, force_reload, opts).await;
            if r.is_none() && config.custom_kpoe_url_opt().is_some() {
                r = fetch_kpoe(query, config.custom_kpoe_url_opt(), &p, force_reload, opts).await;
            }
            r
        }
        "lrcred" | "lrc.red" | "binilyrics" => fetch_lrcred(query, opts).await,
        "unison" => fetch_unison(query, opts).await,
        "lrclib" => fetch_lrclib(query, opts).await,
        _ => None,
    }?;
    put_song_provider_cache(&song_key, &p, res.clone());
    Some((p, res))
}

pub async fn fetch_external_best(
    query: &TrackLyricsQuery,
    config: &LyricsConfig,
    force_reload: bool,
    opts: &ParseOptions,
) -> Option<(String, ParsedLyrics)> {
    if query.title.trim().is_empty() && query.artist.trim().is_empty() {
        return None;
    }

    let providers = config.normalized_provider_order(query.is_video);
    if providers.is_empty() {
        return None;
    }

    let word_providers: HashSet<usize> = providers
        .iter()
        .enumerate()
        .filter_map(|(i, p)| {
            let low = p.to_ascii_lowercase();
            if matches!(
                low.as_str(),
                "kpoe" | "customkpoe" | "unison" | "lrcred" | "binilyrics"
            ) {
                Some(i)
            } else {
                None
            }
        })
        .collect();

    let mut set = JoinSet::new();
    let mut pending: HashSet<usize> = (0..providers.len()).collect();
    let mut results: Vec<Option<(String, ParsedLyrics, u32)>> = vec![None; providers.len()];
    let song_key = query.cache_key();

    for (priority, prov) in providers.iter().enumerate() {
        let q = query.clone();
        let o = *opts;
        let cfg = config.clone();
        let prov_owned = prov.clone();
        set.spawn(async move {
            let parsed = fetch_external_specific(&prov_owned, &q, &cfg, force_reload, &o).await;
            (priority, parsed)
        });
    }

    let pick_best = |results: &[Option<(String, ParsedLyrics, u32)>], pending: &HashSet<usize>| {
        let mut best_idx: Option<usize> = None;
        let mut best_score: u32 = 0;
        for (i, slot) in results.iter().enumerate() {
            if pending.contains(&i) {
                continue;
            }
            if let Some((_, _, sc)) = slot
                && (best_idx.is_none() || *sc > best_score)
            {
                best_score = *sc;
                best_idx = Some(i);
            }
        }
        best_idx.map(|i| (i, best_score))
    };

    let mut grace_deadline: Option<Instant> = None;

    loop {
        let next_event = async {
            if let Some(deadline) = grace_deadline {
                tokio::select! {
                    joined = set.join_next() => Some(joined),
                    _ = tokio::time::sleep_until(deadline) => None,
                }
            } else {
                Some(set.join_next().await)
            }
        }
        .await;

        match next_event {
            None => {
                if let Some((best_idx, _)) = pick_best(&results, &pending) {
                    return results[best_idx]
                        .take()
                        .map(|(prov, parsed, _)| (prov, parsed));
                }
                return None;
            }
            Some(None) => {
                if let Some((best_idx, _)) = pick_best(&results, &pending) {
                    return results[best_idx]
                        .take()
                        .map(|(prov, parsed, _)| (prov, parsed));
                }
                return None;
            }
            Some(Some(joined)) => {
                if let Ok((idx, maybe_res)) = joined {
                    pending.remove(&idx);
                    if let Some((prov, parsed)) = maybe_res {
                        put_song_provider_cache(&song_key, &prov, parsed.clone());
                        let sc = score_lyrics(&parsed);
                        results[idx] = Some((prov, parsed, sc));
                    }
                }
            }
        }

        if pending.is_empty() {
            if let Some((best_idx, _)) = pick_best(&results, &pending) {
                return results[best_idx]
                    .take()
                    .map(|(prov, parsed, _)| (prov, parsed));
            }
            return None;
        }

        if let Some((best_idx, best_score)) = pick_best(&results, &pending) {
            let pending_word_exists = pending.iter().any(|i| word_providers.contains(i));
            if best_score >= 3000 {
                if !pending_word_exists {
                    return results[best_idx]
                        .take()
                        .map(|(prov, parsed, _)| (prov, parsed));
                }
                let blocked_by_earlier = pending
                    .iter()
                    .any(|&i| word_providers.contains(&i) && i < best_idx);
                if best_score >= 3150 && !blocked_by_earlier {
                    return results[best_idx]
                        .take()
                        .map(|(prov, parsed, _)| (prov, parsed));
                }
                if grace_deadline.is_none() {
                    grace_deadline =
                        Some(Instant::now() + Duration::from_millis(SMART_PICKER_GRACE_MS));
                }
            } else if best_score >= 2000 && !pending_word_exists {
                let blocked_by_earlier = pending.iter().any(|&i| i < best_idx);
                if !blocked_by_earlier {
                    return results[best_idx]
                        .take()
                        .map(|(prov, parsed, _)| (prov, parsed));
                }
            }
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use amuseic_lyrics::LyricsTiming;

    #[test]
    fn disk_cache_respects_ttl() {
        let dir =
            std::env::temp_dir().join(format!("amuseic_ext_cache_test_{}", std::process::id()));
        let path = dir.join("entry.json");
        let entry = CachedLyricsEntry {
            song_id: "123".into(),
            provider: "lrclib".into(),
            parsed: ParsedLyrics {
                timing: LyricsTiming::Line,
                source_name: Some("LRCLIB".into()),
                ..Default::default()
            },
        };

        put_cached_external_disk_at(&path, &entry, 1_000_000);
        let hit = get_cached_external_disk_at(
            &path,
            1_000_000 + CACHE_TTL_AGGRESSIVE_SECS - 1,
            CACHE_TTL_AGGRESSIVE_SECS,
        );
        assert!(hit.is_some());
        assert_eq!(hit.unwrap().provider, "lrclib");

        let miss = get_cached_external_disk_at(
            &path,
            1_000_000 + CACHE_TTL_AGGRESSIVE_SECS,
            CACHE_TTL_AGGRESSIVE_SECS,
        );
        assert!(miss.is_none());
        assert!(!path.exists());
        let _ = std::fs::remove_dir_all(&dir);
    }

    #[test]
    fn provider_order_respects_custom_kpoe_and_unison_video() {
        let mut cfg = LyricsConfig {
            lyrics_provider_order: "kpoe,customKpoe,lrcred,unison,lrclib".into(),
            custom_kpoe_url: String::new(),
            prefer_unison_video: true,
            ..Default::default()
        };
        let order = cfg.normalized_provider_order(true);
        assert_eq!(order, vec!["unison", "kpoe", "lrcred", "lrclib"]);

        cfg.custom_kpoe_url = "https://example.com".into();
        let order2 = cfg.normalized_provider_order(false);
        assert_eq!(
            order2,
            vec!["kpoe", "customKpoe", "lrcred", "unison", "lrclib"]
        );
    }
}
