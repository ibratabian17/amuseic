//! Puts a local song in the cloud library, over the service that Music for Mac uploads with.
//!
//! Apple first registers the song's tags and gives it a cloud ID, then hands out work orders
//! for it (hash, fingerprint, prepare, upload) until it reports that all work is completed.

use crate::client::AppleStoreError;
use crate::playlist_artwork::{gzip_encode, md5_hex, sha256_hex};
use plist::{Dictionary, Value};
use std::io::Read as _;
use std::time::{Duration, Instant, SystemTime, UNIX_EPOCH};

const USER_AGENT: &str =
    "Music/1.7.3 (Macintosh; OS X 27.3) AppleWebKit/625.2.8.11.9 build/36 (dt:1)";
const REQUEST_TIMEOUT: Duration = Duration::from_secs(60);
const AUDIO_TIMEOUT: Duration = Duration::from_secs(60 * 60);
/// How long Apple may go without handing out new work.
const IDLE_LIMIT: Duration = Duration::from_secs(10 * 60);
/// Work replies sent for one song before giving up.
const MAX_ANSWERS: u32 = 50;
const STATUS_CHECKS: u32 = 10;
const STATUS_RETRY_LATER: i64 = 4010;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum SongUploadFormat {
    Mp3,
    /// AAC in an MP4 container.
    M4a,
}

/// A song file with the tags that Apple shows for it. Numbers use 0 for "not set".
#[derive(Debug, Clone)]
pub struct SongUpload {
    pub file_name: String,
    pub format: SongUploadFormat,
    pub audio: Vec<u8>,
    pub duration_ms: u64,
    pub sample_rate: u32,
    pub bit_rate_kbps: u32,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub album_artist: String,
    pub genre: String,
    pub composer: String,
    pub comment: String,
    pub year: u16,
    pub track_number: u16,
    pub track_count: u16,
    pub disc_number: u16,
    pub disc_count: u16,
    pub compilation: bool,
}

type Headers = Vec<(String, String)>;

/// What an upload needs from the signed-in Apple session.
pub(crate) struct UploadSession<'a> {
    pub guid: String,
    pub bag: Dictionary,
    pub cuid: String,
    pub troveid: String,
    pub store_headers: &'a dyn Fn(&str) -> Result<Headers, AppleStoreError>,
    pub sign: &'a dyn Fn(&[u8]) -> Result<String, AppleStoreError>,
}

/// Uploads `song` and returns its cloud ID. `registered` gets the ID as soon as Apple lists
/// the song, which is before it has any audio.
pub(crate) fn upload(
    mut session: UploadSession,
    song: &SongUpload,
    registered: &mut dyn FnMut(u32),
) -> Result<u32, AppleStoreError> {
    let content_hash = content_hash(song)?;
    let added = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map_err(|err| store_error(err.to_string()))?
        .as_secs();

    let mut request = session.envelope();
    request.insert("num-tracks".into(), int(1));
    let url = text(&session.bag, "cloud-library-update-request")?;
    let start = session.post("requestCloudLibraryUpdate", &url, request, true)?;
    session.cuid = text(&start, "cuid")?;
    session.troveid = text(&start, "troveid")?;
    let update_id = required(&start, "update-id")?.clone();

    let mut request = session.envelope();
    request.insert("itre".into(), int(0));
    request.insert(
        "persistent-library-id".into(),
        string(&persistent_id(&session.guid)),
    );
    let track = track_entry(
        song,
        &persistent_id(&format!("{content_hash}{added}")),
        added,
    );
    request.insert(
        "tracks".into(),
        Value::Array(vec![Value::Dictionary(track)]),
    );
    let mut status = session.post("updateLibrary", &text(&start, "url")?, request, true)?;

    let check_url = text(&session.bag, "cloud-library-update-check")?;
    let mut check = |last: &Dictionary| {
        pause(last);
        let mut request = session.envelope();
        request.insert("update-id".into(), update_id.clone());
        session.post("checkCloudUpdateStatus", &check_url, request, true)
    };
    status = wait_for(status, "additional-fields-url", &mut check)?;
    let fields_url = text(&status, "additional-fields-url")?;
    let fields = session.post("additional-fields", &fields_url, session.envelope(), false)?;
    let cloud_id = registered_id(&fields)?;
    registered(cloud_id);

    status = wait_for(status, "download-requests-url", &mut check)?;
    do_work(&session, &status, cloud_id, song, &content_hash)?;
    Ok(cloud_id)
}

fn wait_for(
    mut status: Dictionary,
    key: &str,
    check: &mut dyn FnMut(&Dictionary) -> Result<Dictionary, AppleStoreError>,
) -> Result<Dictionary, AppleStoreError> {
    for _ in 0..STATUS_CHECKS {
        if status.contains_key(key) {
            return Ok(status);
        }
        status = check(&status)?;
    }
    if status.contains_key(key) {
        return Ok(status);
    }
    Err(store_error(format!("Song upload never got {key}")))
}

/// Carries out Apple's work orders until it reports that the song is done.
fn do_work(
    session: &UploadSession,
    status: &Dictionary,
    cloud_id: u32,
    song: &SongUpload,
    content_hash: &str,
) -> Result<(), AppleStoreError> {
    let orders_url = text(status, "download-requests-url")?;
    let answers_url = text(status, "upload-responses-url")?;
    let session_id = required(status, "session-id")?;
    let mut match_state = 12;
    let mut sequence = int(0);
    let mut answers: Vec<Value> = Vec::new();
    let mut last_work = Instant::now();
    let mut answered = 0;
    loop {
        let mut request = session.envelope();
        request.insert("session-id".into(), session_id.clone());
        request.insert("work-in-progress".into(), Value::Boolean(false));
        request.insert("match-state".into(), int(match_state));
        let reply = if answers.is_empty() {
            request.insert("sequence-id".into(), sequence.clone());
            session.post("downloadRequests", &orders_url, request, true)?
        } else {
            request.insert("payload".into(), Value::Array(answers.clone()));
            session.post("uploadResponses", &answers_url, request, true)?
        };
        if retries_later(&reply) && last_work.elapsed() <= IDLE_LIMIT {
            pause(&reply);
            continue;
        }
        answers.clear();
        if let Some(next) = reply.get("sequence-id") {
            sequence = next.clone();
        }
        for item in dictionaries(&reply, "payload") {
            if required(item, "cloud-id")?.as_signed_integer() != Some(cloud_id.into()) {
                return Err(store_error("Apple asked for another song's audio"));
            }
            let mut done = Vec::new();
            for order in dictionaries(item, "actions") {
                match_state = match text(order, "action")?.as_str() {
                    "prepare-track" | "upload-track" | "complete" => 5,
                    _ => 13,
                };
                done.extend(
                    answer(order, song, content_hash, &mut put_audio)?.map(Value::Dictionary),
                );
            }
            if !done.is_empty() {
                let mut entry = Dictionary::new();
                entry.insert("cloud-id".into(), int(cloud_id.into()));
                entry.insert("actions".into(), Value::Array(done));
                answers.push(Value::Dictionary(entry));
            }
        }
        if reply.get("all-work-completed").and_then(Value::as_boolean) == Some(true) {
            return Ok(());
        }
        if !answers.is_empty() {
            answered += 1;
            if answered > MAX_ANSWERS {
                return Err(store_error("Apple keeps asking for the same song"));
            }
            last_work = Instant::now();
        } else if last_work.elapsed() > IDLE_LIMIT {
            return Err(store_error("Apple stopped processing the uploaded song"));
        } else {
            pause(&reply);
        }
    }
}

type PutAudio<'a> = &'a mut dyn FnMut(&Dictionary, &[u8]) -> Result<u16, AppleStoreError>;

/// Carries out one work order. `None` means that Apple expects no answer to it.
fn answer(
    order: &Dictionary,
    song: &SongUpload,
    content_hash: &str,
    put: PutAudio,
) -> Result<Option<Dictionary>, AppleStoreError> {
    let action = text(order, "action")?;
    let mut answer = Dictionary::new();
    answer.insert("action".into(), string(&action));
    if let Some(data) = order.get("response-data") {
        answer.insert("response-data".into(), data.clone());
    }
    let mut audio = Dictionary::new();
    match action.as_str() {
        "complete" => {
            return match order.get("error").and_then(Value::as_signed_integer) {
                None | Some(0) => Ok(None),
                Some(code) => Err(store_error(format!("Apple refused the song: error {code}"))),
            };
        }
        "get-fingerprint" | "prepare-fingerprint" | "upload-fingerprint" => {
            // Says that no fingerprint is available, so Apple takes the audio itself.
            if let Some(kind) = order.get("fingerprint-type") {
                answer.insert("fingerprint-type".into(), kind.clone());
            }
            answer.insert("status".into(), int(-50));
            answer.insert("error".into(), int(105));
            return Ok(Some(answer));
        }
        "hash-track" => {
            audio.insert("status".into(), int(0));
            audio.insert("hash-type".into(), string("sha256"));
            audio.insert("hash-value".into(), string(content_hash));
        }
        "prepare-track" => {
            let upload_type = text(audio_order(order)?, "upload-type")?;
            if upload_type != "clean" {
                return Err(store_error(format!(
                    "Apple does not take this file as it is ({upload_type})"
                )));
            }
            audio.insert("status".into(), int(0));
            audio.insert("file-size".into(), int(length(&song.audio)?));
            audio.insert("hash-type".into(), string("md5"));
            audio.insert(
                "hash-value".into(),
                string(&md5_hex(&song.audio).to_uppercase()),
            );
            audio.insert("upload-type".into(), string(&upload_type));
        }
        "upload-track" => {
            let started = Instant::now();
            let code = put(audio_order(order)?, &song.audio)?;
            let seconds = i64::try_from(started.elapsed().as_secs()).unwrap_or(i64::MAX);
            audio.insert("response-code".into(), int(code.into()));
            audio.insert("upload-seconds".into(), int(seconds.max(1)));
        }
        other => return Err(store_error(format!("Unknown upload step {other}"))),
    }
    let mut assets = Dictionary::new();
    assets.insert("audio".into(), Value::Dictionary(audio));
    answer.insert("assets".into(), Value::Dictionary(assets));
    Ok(Some(answer))
}

fn audio_order(order: &Dictionary) -> Result<&Dictionary, AppleStoreError> {
    order
        .get("assets")
        .and_then(Value::as_dictionary)
        .and_then(|assets| assets.get("audio"))
        .and_then(Value::as_dictionary)
        .ok_or_else(|| store_error("Upload step has no audio details"))
}

/// Sends the audio to the storage addresses in `order`, each with the byte range it asks for.
fn put_audio(order: &Dictionary, audio: &[u8]) -> Result<u16, AppleStoreError> {
    let info = required(order, "upload-info")?
        .as_dictionary()
        .ok_or_else(|| store_error("Upload address has an unknown shape"))?;
    let http = http_client(AUDIO_TIMEOUT)?;
    let mut code = None;
    for operation in dictionaries(info, "operations") {
        let url = text(operation, "endpoint")?;
        if !url.starts_with("https://") {
            return Err(store_error("Upload address is not secure"));
        }
        let mut part = audio;
        if let Some(range) = operation.get("content").and_then(Value::as_dictionary) {
            let number = |key: &str| -> Result<usize, AppleStoreError> {
                required(range, key)?
                    .as_signed_integer()
                    .and_then(|n| usize::try_from(n).ok())
                    .ok_or_else(|| store_error(format!("Invalid upload {key}")))
            };
            let start = number("offset")?;
            part = start
                .checked_add(number("length")?)
                .and_then(|end| audio.get(start..end))
                .ok_or_else(|| store_error("Apple asked for audio past the end of the file"))?;
        }
        let mut request = http.put(url).body(part.to_vec());
        for header in dictionaries(operation, "requiredHeaders") {
            let key = text(header, "key")?;
            if key.eq_ignore_ascii_case("content-length") {
                continue;
            }
            let value = match header.get("value") {
                Some(Value::String(value)) => value.clone(),
                Some(Value::Integer(value)) => value.to_string(),
                _ => continue,
            };
            request = request.header(key, value);
        }
        let status = request.send().map_err(transport_error)?.status();
        if !status.is_success() {
            return Err(store_error(format!("Audio upload returned HTTP {status}")));
        }
        code = Some(status.as_u16());
    }
    code.ok_or_else(|| store_error("Upload step has no address"))
}

impl UploadSession<'_> {
    /// The fields that every request carries.
    fn envelope(&self) -> Dictionary {
        [
            ("auto-update", Value::Boolean(true)),
            ("cloud-incremental-update", Value::Boolean(true)),
            ("cloud-manual-update", Value::Boolean(false)),
            ("cuid", string(&self.cuid)),
            ("troveid", string(&self.troveid)),
            ("incremental", Value::Boolean(false)),
            ("itunes-match-protocol-version", int(16)),
            ("itunes-platform", string("Macintosh")),
            ("itunes-version", string("1.7.3.22")),
            ("library-name", string("AMuseic")),
            ("machine-name", string("AMuseic")),
            ("min-compatible-version", int(1)),
            ("min-itunes-match-compatible-version", int(4)),
            ("protocol-version", int(1)),
            ("signature-generation-capable", Value::Boolean(true)),
            ("sims-are-optional", Value::Boolean(true)),
        ]
        .into_iter()
        .map(|(key, value)| (key.to_owned(), value))
        .collect()
    }

    /// The SDK's own request function replaces the signature and headers given to it, and
    /// Apple then registers the song but never asks for its audio.
    fn post(
        &self,
        step: &str,
        url: &str,
        body: Dictionary,
        signed: bool,
    ) -> Result<Dictionary, AppleStoreError> {
        let parsed = url::Url::parse(url).map_err(|err| store_error(err.to_string()))?;
        let host = parsed.host_str().unwrap_or_default();
        if parsed.scheme() != "https" || !host.ends_with(".itunes.apple.com") {
            return Err(store_error(format!("{step}: unexpected address {host}")));
        }
        let mut xml = Vec::new();
        Value::Dictionary(body)
            .to_writer_xml(&mut xml)
            .map_err(|err| store_error(err.to_string()))?;
        let body = gzip_encode(&xml);

        let headers = (self.store_headers)(url)?;
        let header = |name: &str| {
            headers
                .iter()
                .find(|(key, value)| key.eq_ignore_ascii_case(name) && !value.is_empty())
                .map(|(_, value)| value.as_str())
                .ok_or_else(|| store_error(format!("Apple session has no {name}")))
        };
        let storefront = header("X-Apple-Store-Front")?;
        let storefront = storefront.split([',', '-']).next().unwrap_or(storefront);
        let mut request = http_client(REQUEST_TIMEOUT)?
            .post(url)
            .header("Accept", "*/*")
            .header("Content-Encoding", "gzip")
            .header("Content-Type", "application/x-apple-plist")
            .header("Cookie", header("Cookie")?)
            .header("User-Agent", USER_AGENT)
            .header("X-Apple-Cuid", &self.cuid)
            .header(
                "X-Apple-Store-Front",
                format!("{storefront},42 t:musicstore1"),
            )
            .header("X-Dsid", header("X-Dsid")?)
            .header("X-Token", header("X-Token")?);
        if signed {
            request = request.header("X-Apple-ActionSignature", (self.sign)(&body)?);
        }
        let response = request.body(body).send().map_err(transport_error)?;
        let status = response.status();
        let reply = response.bytes().map_err(transport_error)?;
        if !status.is_success() {
            return Err(store_error(format!("{step} returned HTTP {status}")));
        }
        parse_reply(step, &reply)
    }
}

/// Whether Apple put the request off, so that it has to be sent again.
fn retries_later(reply: &Dictionary) -> bool {
    reply.get("status").and_then(Value::as_signed_integer) == Some(STATUS_RETRY_LATER)
        && reply.contains_key("retry-in-ms")
}

/// Apple gzips some replies whatever the request accepts.
fn parse_reply(step: &str, reply: &[u8]) -> Result<Dictionary, AppleStoreError> {
    let mut unpacked = Vec::new();
    let reply = if reply.starts_with(&[0x1f, 0x8b]) {
        flate2::read::GzDecoder::new(reply)
            .read_to_end(&mut unpacked)
            .map_err(|err| store_error(format!("{step}: {err}")))?;
        &unpacked
    } else {
        reply
    };
    let reply = plist::from_bytes::<Value>(reply)
        .map_err(|err| store_error(format!("{step}: {err}")))?
        .into_dictionary()
        .ok_or_else(|| store_error(format!("{step}: reply is not a dictionary")))?;
    match reply.get("status").and_then(Value::as_signed_integer) {
        None | Some(0) => Ok(reply),
        Some(_) if retries_later(&reply) => Ok(reply),
        Some(status) => Err(store_error(format!("{step} returned status {status}"))),
    }
}

/// How Apple's service describes `song`. A wrong codec makes it ask for a converted file.
fn track_entry(song: &SongUpload, id: &str, added: u64) -> Dictionary {
    let (format, codec, sub_type) = match song.format {
        SongUploadFormat::Mp3 => ("mp3", *b"mpeg", 3),
        SongUploadFormat::M4a => ("m4a", *b"mp4a", 2),
    };
    let added = Value::Date((UNIX_EPOCH + Duration::from_secs(added)).into());
    let album_artist = if song.album_artist.is_empty() {
        &song.artist
    } else {
        &song.album_artist
    };
    [
        ("persistent-id", string(id)),
        ("item-name", string(&song.title)),
        ("artist-name", string(&song.artist)),
        ("playlist-name", string(&song.album)),
        ("playlist-artist-name", string(album_artist)),
        ("genre-name", string(&song.genre)),
        ("composer-name", string(&song.composer)),
        ("comment", string(&song.comment)),
        ("year", int(song.year.into())),
        ("track-number", int(song.track_number.into())),
        ("track-count", int(song.track_count.into())),
        ("disc-number", int(song.disc_number.into())),
        ("disc-count", int(song.disc_count.into())),
        ("compilation", Value::Boolean(song.compilation)),
        ("filename", string(&song.file_name)),
        ("format", string(format)),
        ("kind", string("song")),
        ("audio-codec", int(u32::from_be_bytes(codec).into())),
        ("audio-codec-sub-type", int(sub_type)),
        ("bit-rate", int(song.bit_rate_kbps.into())),
        ("sample-rate", Value::Real(song.sample_rate.into())),
        (
            "duration",
            int(i64::try_from(song.duration_ms).unwrap_or(i64::MAX)),
        ),
        (
            "size",
            int(i64::try_from(song.audio.len()).unwrap_or(i64::MAX)),
        ),
        ("added-date", added.clone()),
        ("modified-date", added),
        ("artwork-size", int(0)),
        ("cddb-fingerprint-not-avail", Value::Boolean(true)),
        ("valid-fields", int(255)),
        ("item-checked", Value::Boolean(true)),
        ("is-ams-video", Value::Boolean(false)),
        ("is-playlist-only", Value::Boolean(false)),
        ("bookmarkable", Value::Boolean(false)),
        ("part-of-gapless-album", Value::Boolean(false)),
    ]
    .into_iter()
    .map(|(key, value)| (key.to_owned(), value))
    .collect()
}

/// SHA-256 of the audio data alone in an MP4 file, and of the whole MP3 file.
fn content_hash(song: &SongUpload) -> Result<String, AppleStoreError> {
    let data = match song.format {
        SongUploadFormat::Mp3 => &song.audio,
        SongUploadFormat::M4a => mp4_audio_data(&song.audio)
            .ok_or_else(|| store_error("The M4A file does not hold its audio in one part"))?,
    };
    Ok(sha256_hex(data).to_uppercase())
}

/// `None` when the file has no audio data, or has it in several parts, for which Apple's hash
/// is not known.
fn mp4_audio_data(file: &[u8]) -> Option<&[u8]> {
    let mut rest = file;
    let mut found = None;
    while let Some((kind, content, next)) = next_atom(rest) {
        if kind == b"mdat" && found.replace(content).is_some() {
            return None;
        }
        rest = next;
    }
    found
}

/// The type and content of the first atom in `data`, and what follows it.
fn next_atom(data: &[u8]) -> Option<(&[u8], &[u8], &[u8])> {
    let (header, size) = match u32::from_be_bytes(data.get(..4)?.try_into().ok()?) {
        0 => (8, data.len()),
        1 => {
            let size = u64::from_be_bytes(data.get(8..16)?.try_into().ok()?);
            (16, usize::try_from(size).ok()?)
        }
        size => (8, usize::try_from(size).ok()?),
    };
    Some((data.get(4..8)?, data.get(header..size)?, &data[size..]))
}

fn registered_id(fields: &Dictionary) -> Result<u32, AppleStoreError> {
    dictionaries(fields, "tracks")
        .next()
        .and_then(|track| track.get("cloud-id"))
        .and_then(Value::as_signed_integer)
        .and_then(|id| u32::try_from(id).ok())
        .filter(|id| *id > 0)
        .ok_or_else(|| store_error("Apple did not register the song"))
}

fn pause(reply: &Dictionary) {
    let wait = ["retry-in-ms", "back-off-delay-in-ms"]
        .iter()
        .find_map(|key| reply.get(key).and_then(Value::as_signed_integer))
        .unwrap_or(2000);
    let wait = u64::try_from(wait).unwrap_or(0).clamp(200, 200_000);
    std::thread::sleep(Duration::from_millis(wait));
}

fn persistent_id(seed: &str) -> String {
    md5_hex(seed.as_bytes())[..16].to_uppercase()
}

fn http_client(timeout: Duration) -> Result<reqwest::blocking::Client, AppleStoreError> {
    reqwest::blocking::Client::builder()
        .redirect(reqwest::redirect::Policy::none())
        .timeout(timeout)
        .build()
        .map_err(transport_error)
}

/// Leaves out the address, which holds the user's session.
fn transport_error(err: reqwest::Error) -> AppleStoreError {
    AppleStoreError::Transport(err.without_url().to_string())
}

fn store_error(message: impl Into<String>) -> AppleStoreError {
    AppleStoreError::Store(message.into())
}

fn string(value: &str) -> Value {
    Value::String(value.to_owned())
}

fn int(value: i64) -> Value {
    Value::Integer(value.into())
}

fn length(data: &[u8]) -> Result<i64, AppleStoreError> {
    i64::try_from(data.len()).map_err(|err| store_error(err.to_string()))
}

fn required<'a>(from: &'a Dictionary, key: &str) -> Result<&'a Value, AppleStoreError> {
    from.get(key)
        .ok_or_else(|| store_error(format!("Upload reply has no {key}")))
}

fn text(from: &Dictionary, key: &str) -> Result<String, AppleStoreError> {
    required(from, key)?
        .as_string()
        .filter(|value| !value.is_empty())
        .map(str::to_owned)
        .ok_or_else(|| store_error(format!("Upload reply has an invalid {key}")))
}

fn dictionaries<'a>(from: &'a Dictionary, key: &str) -> impl Iterator<Item = &'a Dictionary> {
    from.get(key)
        .and_then(Value::as_array)
        .into_iter()
        .flatten()
        .filter_map(Value::as_dictionary)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn song(format: SongUploadFormat, audio: &[u8]) -> SongUpload {
        SongUpload {
            file_name: "song".into(),
            format,
            audio: audio.to_vec(),
            duration_ms: 1000,
            sample_rate: 44_100,
            bit_rate_kbps: 320,
            title: "Title".into(),
            artist: "Artist".into(),
            album: "Album".into(),
            album_artist: String::new(),
            genre: String::new(),
            composer: String::new(),
            comment: String::new(),
            year: 0,
            track_number: 0,
            track_count: 0,
            disc_number: 0,
            disc_count: 0,
            compilation: false,
        }
    }

    fn order(action: &str, audio: &[(&str, Value)]) -> Dictionary {
        let audio: Dictionary = audio
            .iter()
            .map(|(key, value)| ((*key).to_owned(), value.clone()))
            .collect();
        let mut assets = Dictionary::new();
        assets.insert("audio".into(), Value::Dictionary(audio));
        let mut order = Dictionary::new();
        order.insert("action".into(), string(action));
        order.insert("assets".into(), Value::Dictionary(assets));
        order
    }

    fn no_put(_: &Dictionary, _: &[u8]) -> Result<u16, AppleStoreError> {
        panic!("nothing should be uploaded")
    }

    fn atom(kind: &[u8; 4], content: &[u8]) -> Vec<u8> {
        let size = u32::try_from(content.len() + 8).unwrap();
        [&size.to_be_bytes(), &kind[..], content].concat()
    }

    #[test]
    fn describes_each_format_the_way_apple_accepts_it_unconverted() {
        let described = |format| {
            let entry = track_entry(&song(format, b""), "ID", 0);
            let number = |key: &str| entry[key].as_signed_integer().unwrap();
            (
                text(&entry, "format").unwrap(),
                number("audio-codec"),
                number("audio-codec-sub-type"),
            )
        };
        assert_eq!(
            described(SongUploadFormat::Mp3),
            ("mp3".into(), 0x6d70_6567, 3)
        );
        assert_eq!(
            described(SongUploadFormat::M4a),
            ("m4a".into(), 0x6d70_3461, 2)
        );
    }

    #[test]
    fn hashes_only_the_audio_data_of_an_mp4_file() {
        let expected = sha256_hex(b"sound").to_uppercase();
        let file = [atom(b"ftyp", b"M4A "), atom(b"mdat", b"sound")].concat();
        assert_eq!(
            content_hash(&song(SongUploadFormat::M4a, &file)).unwrap(),
            expected
        );

        let mut long = atom(b"ftyp", b"M4A ");
        long.extend_from_slice(&1u32.to_be_bytes());
        long.extend_from_slice(b"mdat");
        long.extend_from_slice(&21u64.to_be_bytes());
        long.extend_from_slice(b"sound");
        assert_eq!(
            content_hash(&song(SongUploadFormat::M4a, &long)).unwrap(),
            expected
        );

        let no_audio = atom(b"ftyp", b"M4A ");
        assert!(content_hash(&song(SongUploadFormat::M4a, &no_audio)).is_err());
        let twice = [atom(b"mdat", b"so"), atom(b"mdat", b"und")].concat();
        assert!(content_hash(&song(SongUploadFormat::M4a, &twice)).is_err());
        let padded = [atom(b"mdat", b"sound"), vec![0; 3]].concat();
        assert_eq!(
            content_hash(&song(SongUploadFormat::M4a, &padded)).unwrap(),
            expected
        );
    }

    #[test]
    fn never_sends_the_original_when_apple_wants_it_converted() {
        let song = song(SongUploadFormat::Mp3, b"sound");
        let clean = order("prepare-track", &[("upload-type", string("clean"))]);
        assert!(answer(&clean, &song, "", &mut no_put).unwrap().is_some());
        let transcode = order("prepare-track", &[("upload-type", string("transcode"))]);
        assert!(answer(&transcode, &song, "", &mut no_put).is_err());
    }

    #[test]
    fn reports_a_song_that_apple_refused() {
        let song = song(SongUploadFormat::Mp3, b"sound");
        let mut complete = order("complete", &[]);
        assert!(answer(&complete, &song, "", &mut no_put).unwrap().is_none());
        complete.insert("error".into(), int(7));
        assert!(answer(&complete, &song, "", &mut no_put).is_err());
    }

    #[test]
    fn a_reply_with_an_error_status_fails_unless_apple_says_to_retry() {
        let reply = |fields: &[(&str, i64)]| {
            let fields: Dictionary = fields
                .iter()
                .map(|(key, value)| ((*key).to_owned(), int(*value)))
                .collect();
            let mut xml = Vec::new();
            Value::Dictionary(fields).to_writer_xml(&mut xml).unwrap();
            parse_reply("step", &gzip_encode(&xml))
        };
        assert!(reply(&[("status", 0)]).is_ok());
        assert!(reply(&[("status", 4010), ("retry-in-ms", 5)]).is_ok());
        assert!(reply(&[("status", 4010)]).is_err());
        assert!(reply(&[("status", 4013)]).is_err());
    }
}
