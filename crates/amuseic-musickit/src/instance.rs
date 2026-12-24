use crate::media_item::MediaItem;
use crate::storekit::{AuthorizationStatus, StoreKit};
use serde::{Deserialize, Serialize};
use std::sync::{Arc, OnceLock};
use tokio::sync::broadcast;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[repr(i32)]
pub enum PlaybackStates {
    #[default]
    None = 0,
    Loading = 1,
    Playing = 2,
    Paused = 3,
    Stopped = 4,
    Ended = 5,
    Seeking = 6,
    Waiting = 8,
    Stalled = 9,
    Completed = 10,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[repr(i32)]
pub enum PlayerRepeatMode {
    Unknown = 0,
    #[default]
    Off = 1,
    One = 2,
    All = 3,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[repr(i32)]
pub enum PlayerShuffleMode {
    Unknown = 0,
    #[default]
    Off = 1,
    On = 2,
}

#[derive(Debug, Clone)]
pub struct MusicKitConfig {
    pub developer_token: String,
    pub app_name: String,
    pub app_build: String,
    pub storefront: String,
    pub language: String,
    pub autoplay_enabled: bool,
}

impl Default for MusicKitConfig {
    fn default() -> Self {
        Self {
            developer_token: String::new(),
            app_name: "AMuseic".into(),
            app_build: "1.0".into(),
            storefront: "us".into(),
            language: "en-GB".into(),
            autoplay_enabled: true,
        }
    }
}

#[derive(Debug, Clone)]
pub enum MusicKitEvent {
    PlaybackStateDidChange {
        state: PlaybackStates,
        old_state: PlaybackStates,
    },
    NowPlayingItemDidChange {
        item: Option<MediaItem>,
    },
    PlaybackTimeDidChange {
        position_ms: u64,
        duration_ms: u64,
    },
    QueueItemsDidChange {
        len: usize,
    },
    QueuePositionDidChange {
        position: Option<usize>,
    },
    RepeatModeDidChange(PlayerRepeatMode),
    ShuffleModeDidChange(PlayerShuffleMode),
    AutoplayModeDidChange(bool),
    AuthorizationStatusDidChange(AuthorizationStatus),
    PlaybackError(String),
}

pub struct MusicKitInstance {
    pub config: MusicKitConfig,
    pub storekit: Arc<StoreKit>,
    events: broadcast::Sender<MusicKitEvent>,
}

static GLOBAL_INSTANCE: OnceLock<Arc<MusicKitInstance>> = OnceLock::new();

impl MusicKitInstance {
    pub fn new(config: MusicKitConfig, storekit: Arc<StoreKit>) -> Arc<Self> {
        let (events, _) = broadcast::channel(128);
        Arc::new(Self {
            config,
            storekit,
            events,
        })
    }

    pub fn configure(config: MusicKitConfig, storekit: Arc<StoreKit>) -> &'static Arc<Self> {
        GLOBAL_INSTANCE.get_or_init(|| Self::new(config, storekit))
    }

    pub fn get_instance() -> Option<&'static Arc<Self>> {
        GLOBAL_INSTANCE.get()
    }

    pub fn emit(&self, event: MusicKitEvent) {
        let _ = self.events.send(event);
    }

    pub fn subscribe(&self) -> broadcast::Receiver<MusicKitEvent> {
        self.events.subscribe()
    }
}
