use crate::client::ApiError;
use reqwest::Client;
use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
use std::time::{SystemTime, UNIX_EPOCH};

pub const DEFAULT_PLAY_ACTIVITY_URL: &str =
    "https://universal-activity-service.itunes.apple.com/play";
const APPLE_MUSIC_WEB_BUILD_VERSION: &str =
    "AppleMusic/1.0 macOS/10.15.7 model/MacIntel build/2646.4.0-external";
const APPLE_MUSIC_WEB_USER_AGENT: &str = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[repr(u8)]
pub enum PlayActivityEventType {
    PlayEnd = 0,
    PlayStart = 1,
    LyricDisplay = 2,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[repr(u8)]
pub enum PlayActivitySourceType {
    OriginatingDevice = 0,
    PairedWatch = 1,
    Sonos = 2,
    CarPlay = 3,
    WebAuc = 4,
    TwitterAuc = 5,
    MusicSdk = 6,
    AtvRemote = 7,
    WebPlayer = 8,
    WebMusicKit = 16,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[repr(u8)]
pub enum PlayActivityItemType {
    Invalid = 0,
    ItunesStoreContent = 1,
    NonSongClip = 2,
    Ad = 3,
    Stream = 4,
    AudioAd = 5,
    VideoAd = 6,
    TimedMetadataPing = 7,
    ArtistUploadedContent = 8,
    AggregateNonCatalogPlayTime = 9,
    OriginalContentMovies = 10,
    OriginalContentShows = 11,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[repr(u8)]
pub enum PlayActivityContainerType {
    Unknown = 0,
    Radio = 1,
    Playlist = 2,
    Album = 3,
    Artist = 4,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[repr(u8)]
pub enum PlayActivityEndReasonType {
    TrackSkipped = 2,
    Paused = 3,
    Stopped = 4,
    ManuallySelectedDifferentItem = 5,
    NaturalEndOfTrack = 7,
    QueueEnded = 8,
    ScrubBegin = 12,
    ScrubEnd = 13,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AudioQualityDescriptor {
    #[serde(
        rename = "audio-sample-rate-in-hz",
        skip_serializing_if = "Option::is_none"
    )]
    pub sample_rate_hz: Option<u32>,
    #[serde(rename = "audio-bit-depth", skip_serializing_if = "Option::is_none")]
    pub bit_depth: Option<u32>,
    #[serde(rename = "bit-rate-in-bps", skip_serializing_if = "Option::is_none")]
    pub bit_rate_bps: Option<u64>,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub codec: Option<u32>,
    #[serde(rename = "audio-channel-type", skip_serializing_if = "Option::is_none")]
    pub channel_type: Option<u32>,
    #[serde(rename = "playback-format", skip_serializing_if = "Option::is_none")]
    pub playback_format: Option<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PlayModePayload {
    #[serde(rename = "auto-play-mode")]
    pub auto_play_mode: i32,
    #[serde(rename = "repeat-play-mode")]
    pub repeat_play_mode: i32,
    #[serde(rename = "shuffle-play-mode")]
    pub shuffle_play_mode: i32,
}

impl Default for PlayModePayload {
    fn default() -> Self {
        Self {
            auto_play_mode: 1,
            repeat_play_mode: 1,
            shuffle_play_mode: 1,
        }
    }
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct PlayActivityRecord {
    #[serde(
        rename = "audio-quality-provided",
        skip_serializing_if = "Option::is_none"
    )]
    pub audio_quality_provided: Option<AudioQualityDescriptor>,
    #[serde(
        rename = "audio-quality-targeted",
        skip_serializing_if = "Option::is_none"
    )]
    pub audio_quality_targeted: Option<AudioQualityDescriptor>,
    #[serde(rename = "bundle-id", skip_serializing_if = "Option::is_none")]
    pub bundle_id: Option<String>,
    #[serde(rename = "build-version")]
    pub build_version: String,
    #[serde(rename = "container-ids", skip_serializing_if = "Option::is_none")]
    pub container_ids: Option<Value>,
    #[serde(rename = "container-type")]
    pub container_type: u8,
    #[serde(rename = "developer-token")]
    pub developer_token: String,
    #[serde(rename = "device-name", skip_serializing_if = "Option::is_none")]
    pub device_name: Option<String>,
    #[serde(
        rename = "display-translation",
        skip_serializing_if = "Option::is_none"
    )]
    pub display_translation: Option<bool>,
    #[serde(
        rename = "display-transliteration",
        skip_serializing_if = "Option::is_none"
    )]
    pub display_transliteration: Option<bool>,
    #[serde(rename = "display-type", skip_serializing_if = "Option::is_none")]
    pub display_type: Option<String>,
    #[serde(
        rename = "end-position-in-milliseconds",
        skip_serializing_if = "Option::is_none"
    )]
    pub end_position_in_milliseconds: Option<u64>,
    #[serde(rename = "end-reason-type", skip_serializing_if = "Option::is_none")]
    pub end_reason_type: Option<u8>,
    #[serde(
        rename = "event-reason-hint-type",
        skip_serializing_if = "Option::is_none"
    )]
    pub event_reason_hint_type: Option<u8>,
    #[serde(rename = "event-type")]
    pub event_type: u8,
    #[serde(rename = "feature-name")]
    pub feature_name: String,
    #[serde(skip_serializing_if = "Option::is_none")]
    pub guid: Option<String>,
    pub ids: Value,
    #[serde(rename = "internal-build")]
    pub internal_build: bool,
    #[serde(rename = "is-collaborative", skip_serializing_if = "Option::is_none")]
    pub is_collaborative: Option<bool>,
    #[serde(rename = "lyric-language", skip_serializing_if = "Option::is_none")]
    pub lyric_language: Option<String>,
    #[serde(rename = "media-duration-in-milliseconds")]
    pub media_duration_in_milliseconds: u64,
    #[serde(rename = "media-type")]
    pub media_type: u8,
    #[serde(rename = "metrics-client-id", skip_serializing_if = "Option::is_none")]
    pub metrics_client_id: Option<String>,
    pub offline: bool,
    #[serde(rename = "persistent-id")]
    pub persistent_id: String,
    #[serde(rename = "play-mode")]
    pub play_mode: PlayModePayload,
    #[serde(rename = "private-enabled")]
    pub private_enabled: bool,
    #[serde(rename = "reco-data", skip_serializing_if = "Option::is_none")]
    pub reco_data: Option<Value>,
    #[serde(rename = "sb-enabled")]
    pub sb_enabled: bool,
    #[serde(rename = "siri-initiated")]
    pub siri_initiated: bool,
    #[serde(rename = "source-type")]
    pub source_type: u8,
    #[serde(rename = "start-position-in-milliseconds")]
    pub start_position_in_milliseconds: u64,
    #[serde(rename = "store-front")]
    pub store_front: String,
    #[serde(rename = "timed-metadata", skip_serializing_if = "Option::is_none")]
    pub timed_metadata: Option<Value>,
    #[serde(skip_serializing)]
    pub timestamp: u64,
    #[serde(rename = "type")]
    pub item_type: u8,
    #[serde(rename = "user-agent")]
    pub user_agent: String,
    #[serde(
        rename = "user-preference-audio-quality",
        skip_serializing_if = "Option::is_none"
    )]
    pub user_preference_audio_quality: Option<String>,
    #[serde(
        rename = "user-preference-playback-format",
        skip_serializing_if = "Option::is_none"
    )]
    pub user_preference_playback_format: Option<String>,
    #[serde(rename = "user-token")]
    pub user_token: String,
    #[serde(rename = "utc-offset-in-seconds")]
    pub utc_offset_in_seconds: i64,
    #[serde(rename = "milliseconds-since-play")]
    pub milliseconds_since_play: u64,
}

fn map_item_type(kind: &str) -> PlayActivityItemType {
    match kind {
        "stations" | "radio-stations" | "radioStation" | "stream" => PlayActivityItemType::Stream,
        "music-movies" | "musicMovie" => PlayActivityItemType::OriginalContentMovies,
        "music-shows" | "musicShow" => PlayActivityItemType::OriginalContentShows,
        _ => PlayActivityItemType::ItunesStoreContent,
    }
}

fn build_ids(
    item_id: &str,
    catalog_id: Option<&str>,
    kind: &str,
    event_type: PlayActivityEventType,
) -> Map<String, Value> {
    let mut ids = Map::new();
    let trimmed = item_id.trim();
    if trimmed.is_empty() {
        return ids;
    }

    if event_type == PlayActivityEventType::LyricDisplay {
        ids.insert("lyric-id".into(), Value::String(trimmed.to_owned()));
        if let Some(cid) = catalog_id.map(str::trim).filter(|s| !s.is_empty()) {
            ids.insert("subscription-adam-id".into(), Value::String(cid.to_owned()));
        }
        return ids;
    }

    let is_radio = matches!(kind, "stations" | "radio-stations" | "radioStation")
        || trimmed.starts_with("st.")
        || trimmed.starts_with("ra.");
    if is_radio {
        let stripped = trimmed.trim_start_matches("st.").trim_start_matches("ra.");
        if let Ok(num) = stripped.parse::<i64>() {
            ids.insert("radio-adam-id".into(), Value::Number(num.into()));
        } else {
            ids.insert("radio-adam-id".into(), Value::String(trimmed.to_owned()));
        }
        return ids;
    }

    let is_library = kind.starts_with("library-") || trimmed.starts_with("i.");
    if is_library {
        ids.insert("cloud-id".into(), Value::String(trimmed.to_owned()));
        if let Some(cid) = catalog_id.map(str::trim).filter(|s| !s.is_empty()) {
            ids.insert("subscription-adam-id".into(), Value::String(cid.to_owned()));
        }
    } else {
        ids.insert(
            "subscription-adam-id".into(),
            Value::String(trimmed.to_owned()),
        );
    }
    ids
}

fn gen_persistent_id() -> String {
    use std::sync::atomic::{AtomicU64, Ordering};
    static COUNTER: AtomicU64 = AtomicU64::new(1);
    let nanos = SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_nanos() as u64)
        .unwrap_or(0);
    let seq = COUNTER.fetch_add(1, Ordering::Relaxed);
    let mixed = nanos ^ seq.wrapping_mul(0x9e37_79b9_7f4a_7c15);
    format!("{mixed:016x}")
}

fn now_epoch_ms() -> u64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as u64
}

fn local_utc_offset_seconds() -> i64 {
    static OFFSET: std::sync::OnceLock<i64> = std::sync::OnceLock::new();
    *OFFSET.get_or_init(|| {
        #[cfg(unix)]
        {
            if let Ok(out) = std::process::Command::new("date").arg("+%z").output()
                && let Ok(raw) = std::str::from_utf8(&out.stdout)
            {
                let t = raw.trim();
                if t.len() == 5 {
                    let sign: i64 = if t.starts_with('-') { -1 } else { 1 };
                    if let (Ok(h), Ok(m)) = (t[1..3].parse::<i64>(), t[3..5].parse::<i64>()) {
                        return sign * (h * 3600 + m * 60);
                    }
                }
            }
        }
        0
    })
}

impl PlayActivityRecord {
    pub fn new(
        event_type: PlayActivityEventType,
        item_id: &str,
        item_type: &str,
        duration_ms: u64,
        start_pos_ms: u64,
        end_pos_ms: u64,
        end_reason: Option<PlayActivityEndReasonType>,
        storefront: &str,
        developer_token: &str,
        user_token: &str,
        feature_name: &str,
        play_mode: PlayModePayload,
    ) -> Self {
        let now_ms = now_epoch_ms();
        let ids = build_ids(item_id, None, item_type, event_type);
        let mapped_type = map_item_type(item_type);

        let media_type = if matches!(
            item_type,
            "music-videos" | "uploaded-videos" | "library-music-videos"
        ) {
            1
        } else {
            0
        };

        let is_play_end = event_type == PlayActivityEventType::PlayEnd;

        Self {
            audio_quality_provided: None,
            audio_quality_targeted: None,
            bundle_id: None,
            build_version: APPLE_MUSIC_WEB_BUILD_VERSION.into(),
            container_ids: None,
            container_type: PlayActivityContainerType::Unknown as u8,
            developer_token: developer_token.to_owned(),
            device_name: None,
            display_translation: None,
            display_transliteration: None,
            display_type: None,
            end_position_in_milliseconds: if event_type == PlayActivityEventType::PlayStart {
                None
            } else {
                Some(end_pos_ms)
            },
            end_reason_type: if is_play_end {
                end_reason.map(|r| r as u8)
            } else {
                None
            },
            event_reason_hint_type: if event_type == PlayActivityEventType::PlayStart {
                Some(1)
            } else {
                None
            },
            event_type: event_type as u8,
            feature_name: if feature_name.is_empty() || feature_name == "browse" {
                "now_playing".into()
            } else {
                feature_name.to_owned()
            },
            guid: None,
            ids: Value::Object(ids),
            internal_build: false,
            is_collaborative: None,
            lyric_language: None,
            media_duration_in_milliseconds: duration_ms,
            media_type,
            metrics_client_id: None,
            offline: false,
            persistent_id: gen_persistent_id(),
            play_mode,
            private_enabled: false,
            reco_data: None,
            sb_enabled: true,
            siri_initiated: false,
            source_type: PlayActivitySourceType::WebMusicKit as u8,
            start_position_in_milliseconds: start_pos_ms,
            store_front: storefront.to_ascii_lowercase(),
            timed_metadata: None,
            timestamp: now_ms,
            item_type: mapped_type as u8,
            user_agent: APPLE_MUSIC_WEB_USER_AGENT.into(),
            user_preference_audio_quality: None,
            user_preference_playback_format: None,
            user_token: user_token.to_owned(),
            utc_offset_in_seconds: local_utc_offset_seconds(),
            milliseconds_since_play: 0,
        }
    }

    pub fn with_catalog_id(mut self, catalog_id: Option<&str>) -> Self {
        if let Some(cid) = catalog_id.map(str::trim).filter(|s| !s.is_empty())
            && let Some(map) = self.ids.as_object_mut()
        {
            map.insert("subscription-adam-id".into(), Value::String(cid.to_owned()));
        }
        self
    }

    pub fn with_subscribed(mut self, subscribed: bool) -> Self {
        self.sb_enabled = subscribed;
        self
    }

    pub fn with_container(mut self, container_type: PlayActivityContainerType) -> Self {
        self.container_type = container_type as u8;
        self
    }

    pub fn with_container_id(mut self, container_id: Option<&str>) -> Self {
        let Some(cid) = container_id.map(str::trim).filter(|s| !s.is_empty()) else {
            return self;
        };
        let mut cids = Map::new();
        if cid.starts_with("ra.") || cid.starts_with("st.") {
            self.container_type = PlayActivityContainerType::Radio as u8;
            cids.insert("station-id".into(), Value::String(cid.to_owned()));
        } else if cid.starts_with("pl.") {
            self.container_type = PlayActivityContainerType::Playlist as u8;
            cids.insert("global-playlist-id".into(), Value::String(cid.to_owned()));
        } else if cid.starts_with("p.") {
            self.container_type = PlayActivityContainerType::Playlist as u8;
            cids.insert("universal-library-id".into(), Value::String(cid.to_owned()));
        } else if cid.starts_with("l.") {
            self.container_type = PlayActivityContainerType::Album as u8;
            cids.insert("cloud-album-id".into(), Value::String(cid.to_owned()));
        } else if cid.chars().all(|c| c.is_ascii_digit()) {
            self.container_type = PlayActivityContainerType::Album as u8;
            cids.insert("album-adam-id".into(), Value::String(cid.to_owned()));
        }
        if !cids.is_empty() {
            self.container_ids = Some(Value::Object(cids));
        }
        self
    }

    pub fn new_lyric_display(
        song_id: &str,
        item_type: &str,
        media_duration_ms: u64,
        lyric_duration_ms: u64,
        lyric_language: &str,
        display_type: &str,
        display_translation: bool,
        display_transliteration: bool,
        storefront: &str,
        developer_token: &str,
        user_token: &str,
    ) -> Self {
        let mut rec = Self::new(
            PlayActivityEventType::LyricDisplay,
            song_id,
            item_type,
            media_duration_ms,
            0,
            lyric_duration_ms,
            None,
            storefront,
            developer_token,
            user_token,
            "lyrics",
            PlayModePayload {
                auto_play_mode: 0,
                repeat_play_mode: 0,
                shuffle_play_mode: 0,
            },
        );
        rec.media_duration_in_milliseconds = 0;
        rec.lyric_language = (!lyric_language.is_empty()).then(|| lyric_language.to_owned());
        rec.display_type = (!display_type.is_empty()).then(|| display_type.to_owned());
        rec.display_translation = Some(display_translation);
        rec.display_transliteration = Some(display_transliteration);
        rec.reco_data = None;
        rec
    }
}

#[derive(Debug, Clone, Serialize)]
struct PlayActivityEnvelope {
    client_id: &'static str,
    event_type: &'static str,
    data: Vec<PlayActivityRecord>,
}

#[derive(Clone)]
pub struct PlayActivityClient {
    http: Client,
    endpoint: String,
}

impl Default for PlayActivityClient {
    fn default() -> Self {
        let http = Client::builder()
            .connect_timeout(std::time::Duration::from_secs(10))
            .timeout(std::time::Duration::from_secs(20))
            .build()
            .unwrap_or_else(|_| Client::new());
        Self::new(http, DEFAULT_PLAY_ACTIVITY_URL)
    }
}

impl PlayActivityClient {
    pub fn new(http: Client, endpoint: impl Into<String>) -> Self {
        Self {
            http,
            endpoint: endpoint.into(),
        }
    }

    pub fn endpoint(&self) -> &str {
        &self.endpoint
    }

    pub async fn send(&self, mut record: PlayActivityRecord) -> Result<(), ApiError> {
        let dev = record.developer_token.clone();
        let ut = record.user_token.clone();
        record.milliseconds_since_play = now_epoch_ms().saturating_sub(record.timestamp);
        let envelope = PlayActivityEnvelope {
            client_id: "JSCLIENT",
            event_type: "JSPLAY",
            data: vec![record],
        };

        let mut req = self
            .http
            .post(&self.endpoint)
            .header("Authorization", format!("Bearer {dev}"))
            .header("Content-Type", "application/json")
            .header("Origin", "https://music.apple.com")
            .header("Referer", "https://music.apple.com/")
            .header("User-Agent", APPLE_MUSIC_WEB_USER_AGENT)
            .json(&envelope);

        if !ut.is_empty() {
            req = req.header("media-user-token", &ut);
        }

        let ev_type = envelope.data.first().map(|r| r.event_type).unwrap_or(0);
        let ids_dbg = envelope
            .data
            .first()
            .map(|r| r.ids.to_string())
            .unwrap_or_default();
        let resp = req.send().await?;
        let status = resp.status();
        let body = resp.text().await.unwrap_or_default();
        if !status.is_success() {
            let preview: String = body.chars().take(300).collect();
            eprintln!(
                "[amuseic-activity] ERROR POST {} -> HTTP {} (event_type={}, ids={}) body={}",
                self.endpoint,
                status.as_u16(),
                ev_type,
                ids_dbg,
                preview
            );
            return Err(ApiError::BadStatus {
                status: status.as_u16(),
                url: self.endpoint.clone(),
                body,
            });
        }
        eprintln!(
            "[amuseic-activity] OK POST {} -> HTTP {} (event_type={}, ids={})",
            self.endpoint,
            status.as_u16(),
            ev_type,
            ids_dbg
        );
        Ok(())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn play_activity_end_reason_codes_match_musickit_js() {
        assert_eq!(PlayActivityEndReasonType::TrackSkipped as u8, 2);
        assert_eq!(PlayActivityEndReasonType::Paused as u8, 3);
        assert_eq!(PlayActivityEndReasonType::Stopped as u8, 4);
        assert_eq!(PlayActivityEndReasonType::NaturalEndOfTrack as u8, 7);
        assert_eq!(PlayActivityEndReasonType::ScrubBegin as u8, 12);
        assert_eq!(PlayActivityEndReasonType::ScrubEnd as u8, 13);
    }

    #[test]
    fn play_mode_payload_uses_integer_enums_and_zero_on_lyric_display() {
        let rec = PlayActivityRecord::new_lyric_display(
            "123", "songs", 180_000, 5_000, "en", "Line", false, false, "us", "dev", "ut",
        );
        let json = serde_json::to_value(&rec).unwrap();
        let pm = json.get("play-mode").unwrap();
        assert_eq!(pm.get("auto-play-mode").unwrap(), &serde_json::json!(0));
        assert_eq!(pm.get("repeat-play-mode").unwrap(), &serde_json::json!(0));
        assert_eq!(pm.get("shuffle-play-mode").unwrap(), &serde_json::json!(0));
        assert_eq!(json["ids"]["lyric-id"], "123");
    }

    #[test]
    fn play_activity_record_matches_musickit_js_schema() {
        let audio = PlayActivityRecord::new(
            PlayActivityEventType::PlayStart,
            "101",
            "songs",
            180_000,
            0,
            0,
            None,
            "us",
            "dev",
            "ut",
            "browse",
            PlayModePayload::default(),
        );
        let video = PlayActivityRecord::new(
            PlayActivityEventType::PlayStart,
            "202",
            "music-videos",
            200_000,
            0,
            0,
            None,
            "us",
            "dev",
            "ut",
            "browse",
            PlayModePayload::default(),
        );
        assert_eq!(audio.media_type, 0);
        assert_eq!(video.media_type, 1, "music-videos must report media_type=1");
        assert!(audio.guid.is_none());
        assert_eq!(audio.source_type, 16);
        let json = serde_json::to_value(&audio).unwrap();
        assert_eq!(json["ids"]["subscription-adam-id"], "101");
        assert!(json["ids"].get("adam-id").is_none());
        assert_eq!(json["type"], 1);
        assert_eq!(json["container-type"], 0);
        assert_eq!(json["sb-enabled"], true);
        assert!(json.get("timestamp").is_none());
        assert!(json.get("end-position-in-milliseconds").is_none());
        assert!(json.get("audio-quality-provided").is_none());

        let lib = PlayActivityRecord::new(
            PlayActivityEventType::PlayEnd,
            "i.abc123",
            "library-songs",
            180_000,
            0,
            45_000,
            Some(PlayActivityEndReasonType::NaturalEndOfTrack),
            "id",
            "dev",
            "ut",
            "browse",
            PlayModePayload::default(),
        )
        .with_catalog_id(Some("999888"));
        let lib_json = serde_json::to_value(&lib).unwrap();
        assert_eq!(lib_json["ids"]["cloud-id"], "i.abc123");
        assert_eq!(lib_json["ids"]["subscription-adam-id"], "999888");
        assert_eq!(lib_json["end-position-in-milliseconds"], 45_000);
        assert_eq!(lib_json["end-reason-type"], 7);
    }
}
