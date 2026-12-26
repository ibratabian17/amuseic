//! `AMuseic tags`: reads and edits library song tags from a terminal or script.
//!
//! The command talks to the running app, which owns the Apple session, the synced library
//! and the selection. The app listens on a random `127.0.0.1` port and writes the port and
//! a secret to a file only the user can read. Each connection carries one JSON line each way.

use super::qobject;
use super::state::{
    current_auth_bridge_thread, instance_data_dir, log_error, log_info, shared_hls_backend,
    shared_library_store,
};
use amuseic_apple_auth::{DaapSongTags, DaapSongTagsEdit};
use amuseic_core::library_search::LibraryQuery;
use cxx_qt_lib::QString;
use rand::Rng;
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value, json};
use std::io::{BufRead, BufReader, Read, Write};
use std::net::{TcpListener, TcpStream};
use std::path::PathBuf;
use std::pin::Pin;
use std::sync::Mutex;
use std::time::Duration;

const USAGE: &str = "\
usage: AMuseic tags <command>

  list --selected        songs selected in the AMuseic window
  list --album <title>   library songs on the album with this title
  list --find <words>    up to 50 library songs matching the words
  set                    read edits as JSON from standard input

`list` prints a JSON array of songs with their tags, read from Apple.
`set` takes an array in the same shape. Each song needs its `id`; tags you leave
out keep their value. AMuseic must be running and signed in to an Apple Account.";
const MAX_FOUND: usize = 50;
const MAX_REQUEST_BYTES: u64 = 16 << 20;

static SELECTED: Mutex<Vec<String>> = Mutex::new(Vec::new());

#[derive(Serialize, Deserialize)]
struct Endpoint {
    port: u16,
    token: String,
}

#[derive(Serialize, Deserialize)]
struct Request {
    token: String,
    command: Command,
}

#[derive(Debug, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
enum Command {
    List(Source),
    Set(Vec<SongPatch>),
}

#[derive(Debug, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "snake_case")]
enum Source {
    Selected,
    Album(String),
    Find(String),
}

/// Tags to change on one song. `list` output fits here, so it can be edited and sent back.
#[derive(Debug, PartialEq, Serialize, Deserialize)]
struct SongPatch {
    id: String,
    #[serde(flatten)]
    tags: Map<String, Value>,
}

type Reply = Result<Value, String>;

impl qobject::AppBridge {
    /// Remembers the song selection of the page for `AMuseic tags list --selected`.
    pub fn publish_selection(self: Pin<&mut Self>, ids_json: &QString) {
        match serde_json::from_str(&ids_json.to_string()) {
            Ok(ids) => *SELECTED.lock().unwrap_or_else(|e| e.into_inner()) = ids,
            Err(err) => log_error("tags-cli", &format!("invalid selection: {err}")),
        }
    }
}

fn endpoint_path() -> Result<PathBuf, String> {
    instance_data_dir()
        .map(|dir| dir.join("tags-cli.json"))
        .ok_or_else(|| "no AMuseic data folder on this system".into())
}

/// Starts answering `AMuseic tags` for as long as the app runs.
pub(crate) fn start_server() {
    let (listener, token) = match open_endpoint() {
        Ok(opened) => opened,
        Err(err) => {
            log_error("tags-cli", &format!("not available: {err}"));
            return;
        }
    };
    std::thread::spawn(move || {
        for stream in listener.incoming().flatten() {
            let token = token.clone();
            std::thread::spawn(move || {
                if let Err(err) = answer(stream, &token) {
                    log_error("tags-cli", &format!("connection failed: {err}"));
                }
            });
        }
    });
}

fn open_endpoint() -> Result<(TcpListener, String), String> {
    let path = endpoint_path()?;
    let listener = TcpListener::bind(("127.0.0.1", 0)).map_err(|err| err.to_string())?;
    let port = listener.local_addr().map_err(|err| err.to_string())?.port();
    let token = format!("{:032x}", rand::rngs::OsRng.r#gen::<u128>());
    let endpoint = Endpoint {
        port,
        token: token.clone(),
    };
    write_private(&path, &json!(endpoint).to_string())
        .map_err(|err| format!("{}: {err}", path.display()))?;
    Ok((listener, token))
}

fn write_private(path: &std::path::Path, text: &str) -> std::io::Result<()> {
    if let Some(dir) = path.parent() {
        std::fs::create_dir_all(dir)?;
    }
    // Recreated so an existing file cannot keep wider permissions.
    match std::fs::remove_file(path) {
        Err(err) if err.kind() != std::io::ErrorKind::NotFound => return Err(err),
        _ => {}
    }
    let mut options = std::fs::OpenOptions::new();
    options.write(true).create_new(true);
    #[cfg(unix)]
    std::os::unix::fs::OpenOptionsExt::mode(&mut options, 0o600);
    options.open(path)?.write_all(text.as_bytes())
}

fn answer(mut stream: TcpStream, token: &str) -> std::io::Result<()> {
    stream.set_read_timeout(Some(Duration::from_secs(10)))?;
    let mut line = String::new();
    BufReader::new(stream.try_clone()?.take(MAX_REQUEST_BYTES)).read_line(&mut line)?;
    let reply = match serde_json::from_str::<Request>(&line) {
        Ok(request) if request.token == token => run(request.command),
        Ok(_) => Err("wrong token".into()),
        Err(err) => Err(format!("invalid request: {err}")),
    };
    if let Err(err) = &reply {
        log_error("tags-cli", err);
    }
    writeln!(stream, "{}", json!(reply))
}

fn run(command: Command) -> Reply {
    match command {
        Command::List(source) => list(source),
        Command::Set(patches) => set(patches),
    }
}

fn list(source: Source) -> Reply {
    let by_track = matches!(source, Source::Album(_));
    let ids = match source {
        Source::Selected => SELECTED.lock().unwrap_or_else(|e| e.into_inner()).clone(),
        Source::Album(title) => library_ids(|songs| {
            let title = title.to_lowercase();
            songs
                .iter()
                .filter(|song| song.album_name().to_lowercase() == title)
                .map(|song| song.id().to_owned())
                .collect()
        })?,
        Source::Find(words) => library_ids(|songs| {
            LibraryQuery::new(&words)
                .rank_songs(songs, MAX_FOUND)
                .iter()
                .map(|song| song.id.clone())
                .collect()
        })?,
    };
    let (songs, missing): (Vec<_>, Vec<_>) = ids
        .into_iter()
        .map(|id| (shared_library_store().daap_id_for_song(&id), id))
        .partition(|(daap_id, _)| daap_id.is_some());
    let daap_ids: Vec<u32> = songs.iter().filter_map(|(daap_id, _)| *daap_id).collect();
    let mut songs: Vec<_> = load(&daap_ids)?.into_iter().zip(songs).collect();
    if by_track {
        songs.sort_by_key(|(tags, _)| (tags.disc_number, tags.track_number));
    }
    let songs = songs
        .iter()
        .map(|(tags, (_, id))| with_id(id, tags))
        .collect::<Result<Vec<_>, _>>()?;
    Ok(json!({ "songs": songs, "not_in_library": missing.len() }))
}

fn library_ids(
    pick: impl FnOnce(&amuseic_core::song_list::SongList) -> Vec<String>,
) -> Result<Vec<String>, String> {
    let songs = shared_library_store()
        .songs_all()
        .ok_or("the library has not synced yet")?;
    Ok(pick(&songs))
}

fn load(daap_ids: &[u32]) -> Result<Vec<DaapSongTags>, String> {
    if daap_ids.is_empty() {
        return Ok(Vec::new());
    }
    shared_hls_backend()
        .apple_store()
        .daap_song_tags(daap_ids, &mut |_, _| true)
        .map_err(|err| err.to_string())
}

fn with_id(id: &str, tags: &DaapSongTags) -> Result<Value, String> {
    let mut song = serde_json::to_value(tags).map_err(|err| err.to_string())?;
    song["id"] = json!(id);
    Ok(song)
}

fn set(patches: Vec<SongPatch>) -> Reply {
    let store = shared_library_store();
    let daap_ids = patches
        .iter()
        .map(|patch| {
            store
                .daap_id_for_song(&patch.id)
                .ok_or_else(|| format!("song {} is not in the library", patch.id))
        })
        .collect::<Result<Vec<_>, _>>()?;
    let edits = load(&daap_ids)?
        .into_iter()
        .zip(&daap_ids)
        .zip(&patches)
        .map(|((original, &daap_id), patch)| {
            Ok(DaapSongTagsEdit {
                daap_id,
                edited: apply(patch, &original)?,
                original,
            })
        })
        .collect::<Result<Vec<_>, String>>()?;
    if edits.is_empty() {
        return Ok(json!({ "saved": 0 }));
    }
    let mut saved_ids = Vec::new();
    let result = shared_hls_backend()
        .apple_store()
        .daap_edit_song_tags(&edits, &mut |daap_id| saved_ids.push(daap_id));
    let saved_edits = edits.iter().filter(|e| saved_ids.contains(&e.daap_id));
    store.save_song_tags(saved_edits.map(|e| (e.daap_id, &e.edited)), &[], false);
    // A failed batch may have saved some songs, so the library syncs either way.
    super::library_sync::spawn_library_sync_after_change();
    if let Some(thread) = current_auth_bridge_thread() {
        let _ = thread.queue(|mut qobj| {
            let next = qobj.song_tags_revision.wrapping_add(1);
            qobj.as_mut().set_song_tags_revision(next);
        });
    }
    let saved = result.map_err(|err| err.to_string())?;
    log_info("tags-cli", &format!("Saved tags of {saved} songs"));
    Ok(json!({ "saved": saved }))
}

fn apply(patch: &SongPatch, original: &DaapSongTags) -> Result<DaapSongTags, String> {
    let fail = |reason: String| format!("song {}: {reason}", patch.id);
    let mut merged = serde_json::to_value(original).map_err(|err| fail(err.to_string()))?;
    for (tag, value) in &patch.tags {
        let slot = merged
            .get_mut(tag)
            .ok_or_else(|| fail(format!("unknown tag \"{tag}\"")))?;
        *slot = value.clone();
    }
    let edited: DaapSongTags =
        serde_json::from_value(merged).map_err(|err| fail(err.to_string()))?;
    if edited.title.trim().is_empty() {
        return Err(fail("the title cannot be empty".into()));
    }
    Ok(edited)
}

/// Runs `AMuseic tags <args>` and returns the process exit code.
pub(crate) fn run_client(args: &[String]) -> i32 {
    if matches!(args, [flag] if flag == "--help" || flag == "-h") {
        println!("{USAGE}");
        return 0;
    }
    let args: Vec<&str> = args.iter().map(String::as_str).collect();
    let Some(command) = parse_args(&args) else {
        eprintln!("{USAGE}");
        return 2;
    };
    match command.and_then(send) {
        Ok(reply) => print_reply(&reply),
        Err(err) => {
            eprintln!("AMuseic: {err}");
            1
        }
    }
}

/// `None` when the arguments make no sense; reading edits from standard input can also fail.
fn parse_args(args: &[&str]) -> Option<Result<Command, String>> {
    let source = match args {
        ["list", "--selected"] => Source::Selected,
        ["list", "--album", title] => Source::Album((*title).to_owned()),
        ["list", "--find", words @ ..] if !words.is_empty() => Source::Find(words.join(" ")),
        ["set"] => {
            return Some(
                serde_json::from_reader(std::io::stdin().lock())
                    .map(Command::Set)
                    .map_err(|err| format!("invalid JSON on standard input: {err}")),
            );
        }
        _ => return None,
    };
    Some(Ok(Command::List(source)))
}

fn send(command: Command) -> Reply {
    const NOT_RUNNING: &str = "the app is not running";
    let text = std::fs::read_to_string(endpoint_path()?).map_err(|_| NOT_RUNNING)?;
    let endpoint: Endpoint = serde_json::from_str(&text).map_err(|err| err.to_string())?;
    let mut stream = TcpStream::connect(("127.0.0.1", endpoint.port)).map_err(|_| NOT_RUNNING)?;
    let request = Request {
        token: endpoint.token,
        command,
    };
    writeln!(stream, "{}", json!(request)).map_err(|err| err.to_string())?;
    let mut line = String::new();
    BufReader::new(stream)
        .read_line(&mut line)
        .map_err(|err| err.to_string())?;
    serde_json::from_str::<Reply>(&line).map_err(|err| format!("invalid reply: {err}"))?
}

fn print_reply(reply: &Value) -> i32 {
    println!("{:#}", reply.get("songs").unwrap_or(reply));
    if let Some(missing @ 1..) = reply["not_in_library"].as_u64() {
        eprintln!("AMuseic: left out {missing} songs that are not in your library");
    }
    0
}

#[cfg(test)]
mod tests {
    use super::*;

    fn patch(json: Value) -> SongPatch {
        serde_json::from_value(json).unwrap()
    }

    fn original() -> DaapSongTags {
        DaapSongTags {
            title: "01. Song".into(),
            artist: "Artist".into(),
            year: 1998,
            ..Default::default()
        }
    }

    #[test]
    fn a_patch_changes_only_its_own_tags() {
        let edited = apply(
            &patch(json!({ "id": "i.1", "title": "Song", "track_number": 1 })),
            &original(),
        );
        assert_eq!(
            edited,
            Ok(DaapSongTags {
                title: "Song".into(),
                track_number: 1,
                ..original()
            })
        );
    }

    #[test]
    fn listed_songs_can_be_sent_back_unchanged() {
        let listed = with_id("i.1", &original()).unwrap();
        assert_eq!(apply(&patch(listed), &original()), Ok(original()));
    }

    #[test]
    fn bad_patches_are_refused_and_name_the_song() {
        for bad in [
            json!({ "id": "i.1", "titel": "Song" }),
            json!({ "id": "i.1", "track_number": "one" }),
            json!({ "id": "i.1", "year": 70000 }),
            json!({ "id": "i.1", "title": " " }),
        ] {
            let err = apply(&patch(bad), &original()).unwrap_err();
            assert!(err.starts_with("song i.1: "), "{err}");
        }
        assert!(serde_json::from_value::<SongPatch>(json!({ "title": "x" })).is_err());
    }

    #[test]
    fn parses_list_arguments() {
        let list = |args: &[&str]| parse_args(args).map(|command| command.unwrap());
        assert_eq!(
            list(&["list", "--find", "sexy", "boy"]),
            Some(Command::List(Source::Find("sexy boy".into())))
        );
        assert_eq!(
            list(&["list", "--selected"]),
            Some(Command::List(Source::Selected))
        );
        assert_eq!(list(&["list"]), None);
        assert_eq!(list(&["list", "--album"]), None);
        assert_eq!(list(&[]), None);
    }
}
