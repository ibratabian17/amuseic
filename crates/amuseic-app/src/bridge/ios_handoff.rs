//! "Continue on iPhone": a small LAN server that hands the current queue to the AMuseic iOS
//! Shortcut. The shortcut requests `http://<computer>.local:<PORT>/<key>`, gets the position
//! and the songs as JSON, and playback here pauses.
//!
//! Off until the user turns it on. The random key in the path is the only access control.

use super::state::{
    current_locale, log_error, settings_dir_path, shared_controller, shared_runtime,
};
use amuseic_musickit::controller::PlaybackSnapshot;
use amuseic_musickit::media_item::MediaItem;
use rand::Rng;
use serde::{Deserialize, Serialize};
use serde_json::{Value, json};
use std::collections::HashSet;
use std::path::PathBuf;
use std::sync::Mutex;
use std::time::Duration;
use tokio::io::{AsyncReadExt, AsyncWriteExt};
use tokio::net::{TcpListener, TcpStream};
use tokio::task::JoinHandle;

/// Fixed, because the shortcut stores the whole address.
const PORT: u16 = 47811;
/// The shortcut looks uploads up one by one, so a long queue would delay playback.
const MAX_SONGS: usize = 100;
/// Shortcuts returns at most 100 results per iTunes lookup.
const LOOKUP_BATCH: usize = 50;
const MAX_REQUEST_BYTES: usize = 8 * 1024;
const REQUEST_TIMEOUT: Duration = Duration::from_secs(5);
/// The iPhone waits for this lookup before it plays.
const LOOKUP_TIMEOUT: Duration = Duration::from_secs(3);
/// Without look-alikes (0/o, 1/l/i), because the address may be typed by hand.
const KEY_ALPHABET: &[u8] = b"abcdefghjkmnpqrstuvwxyz23456789";
const KEY_LEN: usize = 10;

static SERVER: Mutex<Option<JoinHandle<()>>> = Mutex::new(None);

#[derive(Default, Serialize, Deserialize)]
struct Config {
    enabled: bool,
    key: String,
}

fn config_path() -> Result<PathBuf, String> {
    settings_dir_path()
        .map(|dir| dir.join("ios_handoff.json"))
        .ok_or_else(|| "no settings folder".to_owned())
}

fn load_config() -> Result<Config, String> {
    match std::fs::read(config_path()?) {
        Ok(bytes) => serde_json::from_slice(&bytes).map_err(|e| format!("ios_handoff.json: {e}")),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => Ok(Config::default()),
        Err(e) => Err(format!("ios_handoff.json: {e}")),
    }
}

fn save_config(config: &Config) -> Result<(), String> {
    let bytes = serde_json::to_vec(config).map_err(|e| e.to_string())?;
    std::fs::write(config_path()?, bytes).map_err(|e| format!("ios_handoff.json: {e}"))
}

/// Starts the server if the user left it on. Returns the address to show, empty when off.
pub(super) fn restore() -> Result<String, String> {
    let config = load_config()?;
    if config.enabled {
        start(&config.key)
    } else {
        Ok(String::new())
    }
}

/// Turns the server on or off and remembers the choice. The key stays the same, so a
/// shortcut that was already set up keeps working. Returns the address, empty when off.
pub(super) fn set_enabled(enabled: bool) -> Result<String, String> {
    let mut config = load_config()?;
    if config.key.is_empty() {
        config.key = new_key();
    }
    let address = if enabled {
        start(&config.key)?
    } else {
        stop();
        String::new()
    };
    config.enabled = enabled;
    save_config(&config)?;
    Ok(address)
}

fn new_key() -> String {
    let mut rng = rand::thread_rng();
    (0..KEY_LEN)
        .map(|_| char::from(KEY_ALPHABET[rng.gen_range(0..KEY_ALPHABET.len())]))
        .collect()
}

fn stop() {
    if let Some(server) = SERVER.lock().unwrap_or_else(|e| e.into_inner()).take() {
        server.abort();
    }
}

fn start(key: &str) -> Result<String, String> {
    if key.is_empty() {
        return Err("ios_handoff.json has no key".to_owned());
    }
    let address = format!("{}:{PORT}/{key}", local_host_name()?);
    let mut server = SERVER.lock().unwrap_or_else(|e| e.into_inner());
    if server.is_some() {
        return Ok(address);
    }
    let bind = || {
        let listener = std::net::TcpListener::bind(("0.0.0.0", PORT))?;
        listener.set_nonblocking(true)?;
        let _runtime = shared_runtime().enter();
        TcpListener::from_std(listener)
    };
    let listener = bind().map_err(|e| format!("port {PORT}: {e}"))?;
    let path = format!("/{key}");
    *server = Some(shared_runtime().spawn(async move {
        loop {
            match listener.accept().await {
                Ok((stream, _)) => {
                    let path = path.clone();
                    tokio::spawn(async move {
                        if let Err(e) = answer(stream, &path).await {
                            log_error("ios-handoff", &e.to_string());
                        }
                    });
                }
                Err(e) => {
                    log_error("ios-handoff", &format!("accept: {e}"));
                    tokio::time::sleep(Duration::from_secs(1)).await;
                }
            }
        }
    }));
    Ok(address)
}

/// Builds the shortcut with this Mac's address inside, signs it and opens it in Shortcuts,
/// where the user confirms. Blocks for several seconds, because Apple signs it online.
#[cfg(target_os = "macos")]
pub(super) fn add_to_shortcuts(address: &str) -> Result<(), String> {
    const TEMPLATE: &str = include_str!("../../../../assets/shortcuts/ios-handoff.plist");
    let run = |program: &str, args: &[&std::ffi::OsStr]| {
        let out = std::process::Command::new(program)
            .args(args)
            .output()
            .map_err(|e| format!("{program}: {e}"))?;
        if out.status.success() {
            Ok(())
        } else {
            let stderr = String::from_utf8_lossy(&out.stderr);
            Err(format!("{program}: {}", stderr.trim()))
        }
    };
    let dir = std::env::temp_dir().join("amuseic-shortcut");
    let unsigned = dir.join("unsigned.shortcut");
    // Shortcuts names the shortcut after the file.
    let signed = dir.join("Continue from AMuseic.shortcut");
    std::fs::create_dir_all(&dir)
        .and_then(|()| std::fs::write(&unsigned, TEMPLATE.replace("@@address@@", address)))
        .map_err(|e| format!("{}: {e}", dir.display()))?;
    run(
        "/usr/bin/shortcuts",
        &[
            "sign".as_ref(),
            "--mode".as_ref(),
            "anyone".as_ref(),
            "--input".as_ref(),
            unsigned.as_ref(),
            "--output".as_ref(),
            signed.as_ref(),
        ],
    )?;
    run("/usr/bin/open", &[signed.as_ref()])
}

#[cfg(not(target_os = "macos"))]
pub(super) fn add_to_shortcuts(_address: &str) -> Result<(), String> {
    Err("shortcuts can only be signed on macOS".to_owned())
}

/// The mDNS name, which survives a change of IP address.
fn local_host_name() -> Result<String, String> {
    #[cfg(target_os = "macos")]
    let name = std::process::Command::new("/usr/sbin/scutil")
        .args(["--get", "LocalHostName"])
        .output()
        .map(|out| String::from_utf8_lossy(&out.stdout).into_owned())
        .map_err(|e| format!("computer name: {e}"))?;
    #[cfg(target_os = "windows")]
    let name = std::env::var("COMPUTERNAME").map_err(|e| format!("computer name: {e}"))?;
    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
    let name = std::fs::read_to_string("/proc/sys/kernel/hostname")
        .map_err(|e| format!("computer name: {e}"))?;

    match name.trim().split('.').next() {
        Some(name) if !name.is_empty() => Ok(format!("{}.local", name.to_lowercase())),
        _ => Err("this computer has no network name".to_owned()),
    }
}

async fn answer(mut stream: TcpStream, path: &str) -> std::io::Result<()> {
    let head = tokio::time::timeout(REQUEST_TIMEOUT, read_head(&mut stream)).await??;
    let (status, body) = if is_request_for(&head, path) {
        let controller = shared_controller();
        let snapshot = controller.snapshot().await;
        if snapshot.is_playing
            && let Err(e) = controller.pause().await
        {
            log_error("ios-handoff", &format!("pause: {e}"));
        }
        let songs = queued_songs(&snapshot);
        let mut payload = handoff_payload(&snapshot, &songs);
        if let Some(ids) = catalog_ids(&songs) {
            match songs_on_apple_music(&ids).await {
                Ok(found) => payload["missing"] = missing_songs(&songs, &found).into(),
                Err(e) => log_error("ios-handoff", &format!("lookup: {e}")),
            }
        }
        ("200 OK", payload.to_string())
    } else {
        ("404 Not Found", String::new())
    };
    let response = format!(
        "HTTP/1.1 {status}\r\nContent-Type: application/json\r\nContent-Length: {}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n{body}",
        body.len()
    );
    stream.write_all(response.as_bytes()).await?;
    stream.shutdown().await
}

async fn read_head(stream: &mut TcpStream) -> std::io::Result<Vec<u8>> {
    let mut head = Vec::new();
    let mut chunk = [0u8; 1024];
    while !head.windows(4).any(|w| w == b"\r\n\r\n") && head.len() < MAX_REQUEST_BYTES {
        let read = stream.read(&mut chunk).await?;
        if read == 0 {
            break;
        }
        head.extend_from_slice(&chunk[..read]);
    }
    Ok(head)
}

fn is_request_for(head: &[u8], path: &str) -> bool {
    let line = head.split(|&b| b == b'\r').next().unwrap_or_default();
    let mut parts = line.split(|&b| b == b' ');
    parts.next() == Some(b"GET") && parts.next() == Some(path.as_bytes())
}

fn catalog_id(item: &MediaItem) -> Option<&str> {
    item.play_params
        .catalog_id
        .as_deref()
        .into_iter()
        .chain([item.id.as_str()])
        .find(|id| !id.is_empty() && id.bytes().all(|b| b.is_ascii_digit()))
}

/// The catalog ID of every song, or `None` if one is an upload.
fn catalog_ids<'a>(songs: &[&'a MediaItem]) -> Option<Vec<&'a str>> {
    songs.iter().map(|item| catalog_id(item)).collect()
}

/// The IDs that the shortcut's own lookup will find. Apple returns nothing for a removed song.
async fn songs_on_apple_music(ids: &[&str]) -> Result<HashSet<String>, String> {
    if ids.is_empty() {
        return Ok(HashSet::new());
    }
    let (storefront, _) = current_locale();
    let url = format!(
        "https://itunes.apple.com/lookup?country={storefront}&limit={MAX_SONGS}&id={}",
        ids.join(",")
    );
    let client = reqwest::Client::builder()
        .timeout(LOOKUP_TIMEOUT)
        .build()
        .map_err(|e| e.to_string())?;
    let response = client.get(url).send().await.map_err(|e| e.to_string())?;
    let response = response.error_for_status().map_err(|e| e.to_string())?;
    let body: Value = response.json().await.map_err(|e| e.to_string())?;
    let results = body["results"].as_array().ok_or("no results field")?;
    Ok(results
        .iter()
        .filter_map(|song| song["trackId"].as_u64())
        .map(|id| id.to_string())
        .collect())
}

/// Names for the shortcut's "Not found" message.
fn missing_songs(songs: &[&MediaItem], found: &HashSet<String>) -> Vec<String> {
    songs
        .iter()
        .filter(|song| catalog_id(song).is_some_and(|id| !found.contains(id)))
        .map(|song| format!("{} - {}", song.title, song.artist_name))
        .collect()
}

/// Comma-joined batches in queue order. A repeated song starts a new batch, because a lookup
/// returns each song once.
fn lookup_batches(ids: &[&str]) -> Vec<String> {
    let mut batches: Vec<Vec<&str>> = Vec::new();
    for id in ids {
        match batches.last_mut() {
            Some(batch) if batch.len() < LOOKUP_BATCH && !batch.contains(id) => batch.push(id),
            _ => batches.push(vec![id]),
        }
    }
    batches.iter().map(|batch| batch.join(",")).collect()
}

fn is_song(item: &MediaItem) -> bool {
    !item.is_live && !item.is_uts && !item.kind.contains("video")
}

/// The current song and the ones after it.
fn queued_songs(snapshot: &PlaybackSnapshot) -> Vec<&MediaItem> {
    let start = usize::try_from(snapshot.current_index).unwrap_or(0);
    let rest = snapshot.queue.get(start..).unwrap_or_default();
    rest.iter()
        .map(AsRef::as_ref)
        .filter(|item| is_song(item))
        .take(MAX_SONGS)
        .collect()
}

/// What the shortcut plays.
///
/// `ids` holds comma-joined catalog IDs to look up in Apple Music. The first song is alone, so
/// the shortcut knows whether `position` still applies. One Play Music action drops uploads
/// when they are mixed with catalog results, so a queue with an upload fills `songs` instead,
/// to be found in the iPhone's library. The other list is always empty. `missing` names the
/// catalog songs that Apple Music no longer has; the caller fills it.
fn handoff_payload(snapshot: &PlaybackSnapshot, songs: &[&MediaItem]) -> Value {
    let start = usize::try_from(snapshot.current_index).unwrap_or(0);
    let position = if snapshot.queue.get(start).is_some_and(|item| is_song(item)) {
        snapshot.position_ms / 1000
    } else {
        0
    };

    let (ids, details) = match catalog_ids(songs).as_deref() {
        Some([first, rest @ ..]) => {
            let mut batches = vec![(*first).to_owned()];
            batches.extend(lookup_batches(rest));
            (batches, Vec::new())
        }
        Some([]) => (Vec::new(), Vec::new()),
        None => {
            let details = songs
                .iter()
                .map(|s| json!({"title": s.title, "artist": s.artist_name, "album": s.album_name}))
                .collect();
            (Vec::new(), details)
        }
    };
    json!({"position": position, "total": songs.len(), "ids": ids, "songs": details, "missing": []})
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::sync::Arc;

    fn song(id: &str, catalog: Option<&str>) -> MediaItem {
        let mut item = MediaItem {
            id: id.to_owned(),
            kind: "library-songs".to_owned(),
            title: format!("Title {id}"),
            artist_name: "Artist".to_owned(),
            album_name: "Album".to_owned(),
            ..MediaItem::default()
        };
        item.play_params.catalog_id = catalog.map(str::to_owned);
        item
    }

    fn payload(items: Vec<MediaItem>, current_index: i32) -> Value {
        let snapshot = PlaybackSnapshot {
            queue: Arc::new(items.into_iter().map(Arc::new).collect()),
            current_index,
            position_ms: 47_900,
            ..PlaybackSnapshot::default()
        };
        handoff_payload(&snapshot, &queued_songs(&snapshot))
    }

    #[test]
    fn a_catalog_queue_starts_at_the_current_song_and_looks_the_rest_up_in_batches() {
        let mut items = vec![song("i.0", Some("9"))];
        items.extend((0..60).map(|n| song(&(100 + n).to_string(), None)));
        let p = payload(items, 1);
        assert_eq!(p["position"], 47);
        assert_eq!(p["total"], 60);
        assert_eq!(p["songs"], json!([]));
        assert_eq!(p["ids"][0], "100");
        assert!(p["ids"][1].as_str().unwrap().starts_with("101,102,"));
        assert_eq!(p["ids"][1].as_str().unwrap().split(',').count(), 50);
        assert_eq!(p["ids"][2].as_str().unwrap().split(',').count(), 9);
    }

    #[test]
    fn a_repeated_song_is_looked_up_again() {
        let items = ["1", "2", "3", "2", "4"].map(|id| song(id, None));
        assert_eq!(payload(items.into(), 0)["ids"], json!(["1", "2,3", "2,4"]));
    }

    #[test]
    fn a_song_apple_music_no_longer_has_is_named() {
        let (kept, removed) = (song("1", None), song("i.2", Some("2")));
        let found = HashSet::from(["1".to_owned()]);
        assert_eq!(
            missing_songs(&[&kept, &removed], &found),
            ["Title i.2 - Artist"]
        );
    }

    #[test]
    fn one_upload_sends_the_whole_queue_as_library_searches() {
        let p = payload(vec![song("i.1", Some("11")), song("i.2", None)], 0);
        assert_eq!(p["ids"], json!([]));
        assert_eq!(
            p["songs"],
            json!([
                {"title": "Title i.1", "artist": "Artist", "album": "Album"},
                {"title": "Title i.2", "artist": "Artist", "album": "Album"},
            ])
        );
    }

    #[test]
    fn a_video_is_left_out_and_its_position_is_not_used() {
        let mut video = song("5", None);
        video.kind = "music-videos".to_owned();
        let p = payload(vec![video, song("6", None)], 0);
        assert_eq!(p["position"], 0);
        assert_eq!(p["ids"], json!(["6"]));
    }

    #[test]
    fn an_empty_queue_and_a_long_one_stay_within_bounds() {
        assert_eq!(payload(Vec::new(), -1)["total"], 0);
        let long = (0..500).map(|n| song(&format!("i.{n}"), None)).collect();
        assert_eq!(payload(long, 0)["total"], MAX_SONGS);
    }

    #[test]
    fn only_a_get_with_the_exact_key_is_answered() {
        let ask = |line: &str| is_request_for(format!("{line} HTTP/1.1\r\n\r\n").as_bytes(), "/k");
        assert!(ask("GET /k"));
        for line in ["GET /", "GET /k2", "GET /k?x=1", "POST /k", ""] {
            assert!(!ask(line), "{line}");
        }
    }
}
