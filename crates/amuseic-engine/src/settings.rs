use serde::{Deserialize, Serialize};
use serde_json::{Map, Value};
use std::path::Path;

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq)]
#[serde(rename_all = "camelCase", default)]
pub struct CoreSettings {
    pub color_mode: String,
    pub accent_preset: String,
    pub increased_contrast: bool,
    pub reduced_motion: bool,
    pub animated_art: bool,
    pub search_scope: String,
    pub startup_route: String,
    pub use_listening_history: bool,
    pub notify_artists_and_shows: bool,
    pub notify_friends: bool,
    pub lyrics_font_size: i32,
    pub fullscreen_lyrics_font_size: i32,
    pub lyrics_blur_inactive: bool,
    pub lyrics_relax_scroll: bool,
    pub lyrics_larger_text_mode: String,
    pub lyrics_offline_romanization: bool,
    pub lyrics_compact_pronunciation: bool,
    pub lyrics_pronounce_latin_words: bool,
    pub lyrics_external_enabled: bool,
    pub lyrics_prefer_external: bool,
    pub lyrics_preferred_provider: String,
    pub lyrics_custom_kpoe_url: String,
    pub lyrics_provider_order: String,
    pub lyrics_source_order: String,
    pub lyrics_prefer_unison_video: bool,
    pub lyrics_cache_strategy: String,
    pub lyrics_translation_provider: String,
    pub lyrics_romanization_provider: String,
    pub lyrics_transliteration_target_script: String,
    pub lyrics_override_translate_target: bool,
    pub lyrics_custom_translate_target: String,
    pub lyrics_gemini_api_key: String,
    pub lyrics_gemini_model: String,
    pub lyrics_gemini_romanization_model: String,
    pub lyrics_open_router_api_key: String,
    pub lyrics_open_router_model: String,
    #[serde(rename = "lyricsDeepLApiKey")]
    pub lyrics_deepl_api_key: String,
    pub lyrics_override_gemini_prompt: bool,
    pub lyrics_custom_gemini_prompt: String,
    pub lyrics_override_gemini_romanize_prompt: bool,
    pub lyrics_custom_gemini_romanize_prompt: String,
    pub gapless_playback: bool,
    pub sound_check: bool,
    pub dolby_passthrough: bool,
    pub cast_tv_visuals: bool,
    pub cast_tv_preset: String,
    pub cast_tv_bitrate_kbps: i32,
    pub recent_searches: Vec<String>,
    pub cast_local_screen: bool,
    pub crossfade_mode: String,
    pub crossfade_duration_sec: i32,
    pub eq_enabled: bool,
    pub eq_preset: String,
    pub eq_bands: Vec<f64>,
    pub eq_preamp_db: f64,
    pub eq_spatializer: f64,
    pub eq_bass_boost: f64,
    pub eq_clarity: f64,
    pub eq_auto_preamp: bool,
    pub eq_limiter_enabled: bool,
    pub eq_limiter_ceiling_db: f64,
    pub eq_band_q: f64,
    pub eq_balance: f64,
    pub eq_mono_downmix: bool,
    pub eq_subsonic_hpf_hz: f64,
    pub eq_crossfeed: f64,
    pub eq_bass_freq_hz: f64,
    pub eq_clarity_freq_hz: f64,
    pub audio_quality: String,
    pub song_cache_enabled: bool,
    pub song_cache_max_mb: u64,
    pub sing_feature_enabled: bool,
    pub sing_backend: String,
    pub sing_model: String,
    pub lastfm_enabled: bool,
    pub lastfm_api_key: String,
    pub lastfm_api_secret: String,
    pub lastfm_session_key: String,
    pub lastfm_username: String,
    pub lastfm_scrobble_percent: i32,
    pub listenbrainz_enabled: bool,
    pub listenbrainz_token: String,
    pub listenbrainz_username: String,
    pub listenbrainz_scrobble_percent: i32,
    pub wrapper_enabled: Option<bool>,
    pub wrapper_url: String,
    pub app_language: String,
    pub auth_storefront: String,
    pub albums_sort_key: String,
    pub albums_sort_asc: bool,
    pub songs_sort_key: String,
    pub songs_sort_asc: bool,
    pub lyrics_show_translation: bool,
    pub lyrics_show_transliteration: bool,
    pub download_audio_quality: String,
    pub download_dolby_atmos: bool,
    pub video_cc_language: String,
    pub library_visible_sections: Vec<String>,
    pub library_section_order: Vec<String>,
    pub restrictions_pin_hash: String,
    pub restrictions_movies_rating: String,
    pub restrictions_tv_rating: String,
    pub restrictions_restrict_music_videos: bool,
}

impl Default for CoreSettings {
    fn default() -> Self {
        Self {
            color_mode: "auto".into(),
            accent_preset: "blue".into(),
            increased_contrast: false,
            reduced_motion: false,
            animated_art: true,
            search_scope: "apple_music".into(),
            startup_route: "/home".into(),
            use_listening_history: true,
            notify_artists_and_shows: true,
            notify_friends: true,
            lyrics_font_size: 34,
            fullscreen_lyrics_font_size: 38,
            lyrics_blur_inactive: true,
            lyrics_relax_scroll: false,
            lyrics_larger_text_mode: "lyrics".into(),
            lyrics_offline_romanization: false,
            lyrics_compact_pronunciation: true,
            lyrics_pronounce_latin_words: true,
            lyrics_external_enabled: true,
            lyrics_prefer_external: false,
            lyrics_preferred_provider: "auto".into(),
            lyrics_custom_kpoe_url: String::new(),
            lyrics_provider_order: "kpoe,lrcred,unison,lrclib".into(),
            lyrics_source_order: "lyricsplus,qq".into(),
            lyrics_prefer_unison_video: false,
            lyrics_cache_strategy: "aggressive".into(),
            lyrics_translation_provider: "google".into(),
            lyrics_romanization_provider: "offline".into(),
            lyrics_transliteration_target_script: "latin".into(),
            lyrics_override_translate_target: false,
            lyrics_custom_translate_target: String::new(),
            lyrics_gemini_api_key: String::new(),
            lyrics_gemini_model: "gemini-2.5-flash".into(),
            lyrics_gemini_romanization_model: "gemini-2.5-flash".into(),
            lyrics_open_router_api_key: String::new(),
            lyrics_open_router_model: "google/gemini-2.0-flash-001".into(),
            lyrics_deepl_api_key: String::new(),
            lyrics_override_gemini_prompt: false,
            lyrics_custom_gemini_prompt: String::new(),
            lyrics_override_gemini_romanize_prompt: false,
            lyrics_custom_gemini_romanize_prompt: String::new(),
            gapless_playback: true,
            sound_check: false,
            dolby_passthrough: false,
            cast_tv_visuals: false,
            cast_tv_preset: "1080p60".into(),
            cast_tv_bitrate_kbps: 8000,
            recent_searches: Vec::new(),
            cast_local_screen: false,
            crossfade_mode: "automatic".into(),
            crossfade_duration_sec: 5,
            eq_enabled: false,
            eq_preset: "Flat".into(),
            eq_bands: vec![0.0; 10],
            eq_preamp_db: 0.0,
            eq_spatializer: 0.0,
            eq_bass_boost: 0.0,
            eq_clarity: 0.0,
            eq_auto_preamp: true,
            eq_limiter_enabled: true,
            eq_limiter_ceiling_db: -0.5,
            eq_band_q: 1.41,
            eq_balance: 0.0,
            eq_mono_downmix: false,
            eq_subsonic_hpf_hz: 0.0,
            eq_crossfeed: 0.0,
            eq_bass_freq_hz: 85.0,
            eq_clarity_freq_hz: 3500.0,
            audio_quality: "aac".into(),
            song_cache_enabled: true,
            song_cache_max_mb: 512,
            sing_feature_enabled: false,
            sing_backend: "auto".into(),
            sing_model: String::new(),
            lastfm_enabled: false,
            lastfm_api_key: String::new(),
            lastfm_api_secret: String::new(),
            lastfm_session_key: String::new(),
            lastfm_username: String::new(),
            lastfm_scrobble_percent: 50,
            listenbrainz_enabled: false,
            listenbrainz_token: String::new(),
            listenbrainz_username: String::new(),
            listenbrainz_scrobble_percent: 50,
            wrapper_enabled: None,
            wrapper_url: String::new(),
            app_language: "auto".into(),
            auth_storefront: String::new(),
            albums_sort_key: "title".to_string(),
            albums_sort_asc: true,
            songs_sort_key: "title".to_string(),
            songs_sort_asc: true,
            lyrics_show_translation: false,
            lyrics_show_transliteration: false,
            download_audio_quality: "aac".into(),
            download_dolby_atmos: false,
            video_cc_language: String::new(),
            library_visible_sections: vec![
                "recently_added".into(),
                "artists".into(),
                "albums".into(),
                "songs".into(),
                "downloaded".into(),
                "music_videos".into(),
                "made_for_you".into(),
            ],
            library_section_order: vec![
                "recently_added".into(),
                "artists".into(),
                "albums".into(),
                "songs".into(),
                "downloaded".into(),
                "music_videos".into(),
                "made_for_you".into(),
                "composers".into(),
                "genres".into(),
                "compilations".into(),
                "tv_and_movies".into(),
            ],
            restrictions_pin_hash: String::new(),
            restrictions_movies_rating: "allow_all".into(),
            restrictions_tv_rating: "allow_all".into(),
            restrictions_restrict_music_videos: false,
        }
    }
}

impl CoreSettings {
    pub fn validate(&mut self, legacy_extra: Option<&Map<String, Value>>) {
        if self.search_scope != "apple_music" && self.search_scope != "library" {
            self.search_scope = "apple_music".into();
        }
        const STARTUP_ROUTES: [&str; 14] = [
            "/home",
            "/new",
            "/radio",
            "/search",
            "/library/recently-added",
            "/library/songs",
            "/library/albums",
            "/library/artist/all",
            "/library/made-for-you",
            "/library/downloaded",
            "/library/composers",
            "/library/genres",
            "/library/compilations",
            "/library/tv-and-movies",
        ];
        if !STARTUP_ROUTES.contains(&self.startup_route.trim()) {
            self.startup_route = "/home".into();
        }
        self.lyrics_font_size = self.lyrics_font_size.clamp(18, 36);
        self.fullscreen_lyrics_font_size = self.fullscreen_lyrics_font_size.clamp(28, 56);
        if self.lyrics_larger_text_mode != "lyrics"
            && self.lyrics_larger_text_mode != "romanization"
        {
            self.lyrics_larger_text_mode = "lyrics".into();
        }
        let ksrc: Vec<&str> = self
            .lyrics_source_order
            .split(',')
            .map(str::trim)
            .filter(|x| matches!(x.to_ascii_lowercase().as_str(), "lyricsplus" | "qq"))
            .collect();
        self.lyrics_source_order = if ksrc.is_empty() {
            "lyricsplus,qq".into()
        } else {
            ksrc.join(",").to_ascii_lowercase()
        };
        if !matches!(
            self.cast_tv_preset.as_str(),
            "720p30" | "720p60" | "1080p30" | "1080p60"
        ) {
            self.cast_tv_preset = "1080p60".into();
        }
        let rounded_bitrate = ((self.cast_tv_bitrate_kbps as f64 / 500.0).round() as i32) * 500;
        self.cast_tv_bitrate_kbps = rounded_bitrate.clamp(2500, 16000);
        self.recent_searches.retain(|s| !s.trim().is_empty());
        self.recent_searches.truncate(8);
        self.crossfade_duration_sec = self.crossfade_duration_sec.clamp(1, 12);
        if self.eq_bands.len() != 10 {
            self.eq_bands.resize(10, 0.0);
        }
        for b in &mut self.eq_bands {
            *b = if b.is_finite() {
                b.clamp(-12.0, 12.0)
            } else {
                0.0
            };
        }
        self.eq_preamp_db = self.eq_preamp_db.clamp(-12.0, 6.0);
        self.eq_spatializer = self.eq_spatializer.clamp(0.0, 1.0);
        self.eq_bass_boost = self.eq_bass_boost.clamp(0.0, 1.0);
        self.eq_clarity = self.eq_clarity.clamp(0.0, 1.0);
        self.eq_limiter_ceiling_db = self.eq_limiter_ceiling_db.clamp(-6.0, -0.1);
        self.eq_band_q = self.eq_band_q.clamp(0.4, 4.0);
        self.eq_balance = self.eq_balance.clamp(-1.0, 1.0);
        self.eq_subsonic_hpf_hz = self.eq_subsonic_hpf_hz.clamp(0.0, 80.0);
        self.eq_crossfeed = self.eq_crossfeed.clamp(0.0, 1.0);
        self.eq_bass_freq_hz = self.eq_bass_freq_hz.clamp(45.0, 180.0);
        self.eq_clarity_freq_hz = self.eq_clarity_freq_hz.clamp(2000.0, 8000.0);
        self.song_cache_max_mb = self.song_cache_max_mb.clamp(64, 8192);
        self.lastfm_scrobble_percent = self.lastfm_scrobble_percent.clamp(25, 95);
        self.listenbrainz_scrobble_percent = self.listenbrainz_scrobble_percent.clamp(25, 95);
        if self.wrapper_url.is_empty()
            && let Some(legacy) = legacy_extra
                .and_then(|extra| extra.get("temariServerUrl"))
                .and_then(Value::as_str)
        {
            self.wrapper_url = legacy.to_owned();
        }
        if self.wrapper_enabled.is_none() {
            self.wrapper_enabled = Some(!self.wrapper_url.trim().is_empty());
        }
        if !matches!(
            self.download_audio_quality.as_str(),
            "aac" | "aac_high" | "alac_lossless" | "alac_hires"
        ) {
            self.download_audio_quality = "aac".into();
        }
        if !matches!(
            self.restrictions_movies_rating.as_str(),
            "allow_all" | "pg13" | "pg" | "g" | "dont_allow"
        ) {
            self.restrictions_movies_rating = "allow_all".into();
        }
        if !matches!(
            self.restrictions_tv_rating.as_str(),
            "allow_all" | "tv14" | "tvpg" | "tvg" | "dont_allow"
        ) {
            self.restrictions_tv_rating = "allow_all".into();
        }
    }

    pub fn load_from_json_str(raw: &str) -> Self {
        let mut s: Self = serde_json::from_str(raw).unwrap_or_default();
        let legacy_extra = serde_json::from_str::<Map<String, Value>>(raw).ok();
        s.validate(legacy_extra.as_ref());
        s
    }

    pub fn load_from_path(path: &Path) -> Self {
        match std::fs::read_to_string(path) {
            Ok(raw) => Self::load_from_json_str(&raw),
            Err(_) => Self::default(),
        }
    }

    pub fn save_to_path(&self, path: &Path) -> Result<(), String> {
        let mut sanitized = self.clone();
        sanitized.validate(None);
        let bytes = serde_json::to_vec(&sanitized).map_err(|e| e.to_string())?;
        crate::external_lyrics::atomic_write(path, &bytes).map_err(|e| e.to_string())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_core_settings_round_trip() {
        let def = CoreSettings::default();
        let json = serde_json::to_string(&def).expect("serialize default");
        let parsed = CoreSettings::load_from_json_str(&json);
        assert_eq!(parsed.song_cache_max_mb, 512);
        assert_eq!(parsed.eq_bands.len(), 10);
        assert_eq!(parsed.wrapper_enabled, Some(false));
    }

    #[test]
    fn startup_route_keeps_known_routes_and_rejects_unknown() {
        let mut settings = CoreSettings::default();
        assert_eq!(settings.startup_route, "/home");

        settings.startup_route = "/library/recently-added".into();
        settings.validate(None);
        assert_eq!(settings.startup_route, "/library/recently-added");

        settings.startup_route = "/not-a-route".into();
        settings.validate(None);
        assert_eq!(settings.startup_route, "/home");

        let parsed = CoreSettings::load_from_json_str(r#"{"startupRoute":"/library/songs"}"#);
        assert_eq!(parsed.startup_route, "/library/songs");
    }

    #[test]
    fn core_settings_clamping_and_legacy_wrapper_url() {
        let raw = r#"{
            "lyricsFontSize": 99,
            "songCacheMaxMb": 10,
            "castTvBitrateKbps": 7300,
            "temariServerUrl": "http://127.0.0.1:12340"
        }"#;
        let parsed = CoreSettings::load_from_json_str(raw);
        assert_eq!(parsed.lyrics_font_size, 36);
        assert_eq!(parsed.song_cache_max_mb, 64);
        assert_eq!(parsed.cast_tv_bitrate_kbps, 7500);
        assert_eq!(parsed.wrapper_url, "http://127.0.0.1:12340");
        assert_eq!(parsed.wrapper_enabled, Some(true));
    }
}
