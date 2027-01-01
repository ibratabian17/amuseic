use super::qobject;
use super::state::{log_error, shared_library_store, shared_runtime};
use amuseic_engine::external_lyrics::{LyricsConfig, clear_all_lyrics_caches};
use amuseic_engine::lyrics::{
    LyricsLoadOutcome, LyricsLoadRequest, LyricsSnippetRequest, PreparedLyricsPayload,
    apply_offline_romanization_to_parsed, fetch_lyrics_snippet, load_lyrics, merge_translation,
    merge_transliteration, needs_transliteration_fetch, prefers_offline_romanization,
    prepare_lyrics_payload, romanize_track_lyrics, spawn_lyric_telemetry, translate_track_lyrics,
};
use amuseic_lyrics::{
    LyricDisplayTracker, LyricsSyncEngine, LyricsTiming, ParsedLyrics, parse_lyrics,
};
use cxx_qt::{CxxQtType, Threading};
use cxx_qt_lib::QString;
use std::pin::Pin;

const SAMPLE_MOCK_TTML: &str = r#"<?xml version="1.0" encoding="UTF-8"?>
<tt xmlns="http://www.w3.org/ns/ttml"
    xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
    xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
    itunes:timing="Word"
    xml:lang="es">
  <head>
    <metadata>
      <ttm:agent type="person" xml:id="v1"/>
      <ttm:agent type="person" xml:id="v2"/>
      <iTunesMetadata>
        <songwriters>
          <songwriter>Camilo Echeverry</songwriter>
          <songwriter>Evaluna Montaner</songwriter>
        </songwriters>
        <translations>
          <translation type="subtitle" xml:lang="en">
            <text for="L1">I feel like I knew you already <span ttm:role="x-bg">(oh yeah)</span></text>
            <text for="L2">From the very first time I saw you</text>
            <text for="L3">Counting every beat tonight</text>
          </translation>
        </translations>
        <transliterations>
          <transliteration xml:lang="en-Latn">
            <text for="L1">Sien-to que ya te co-no-cí-a</text>
            <text for="L2">Des-de la pri-me-ra vez</text>
          </transliteration>
        </transliterations>
      </iTunesMetadata>
    </metadata>
  </head>
  <body dur="0:30.000">
    <div begin="0:02.000" end="0:28.000" itunes:songPart="Chorus">
      <p begin="0:02.000" end="0:08.500" itunes:key="L1" ttm:agent="v1">
        <span begin="0:02.000" end="0:03.200">Siento</span> <span begin="0:03.200" end="0:04.200">que</span> <span begin="0:04.200" end="0:05.000">ya</span> <span begin="0:05.000" end="0:07.200">te conocía</span>
        <span ttm:role="x-bg" begin="0:07.200" end="0:08.500"><span begin="0:07.200" end="0:07.800">(oh</span> <span begin="0:07.800" end="0:08.500">yeah)</span></span>
      </p>
      <p begin="0:10.000" end="0:17.500" itunes:key="L2" ttm:agent="v2">
        <span begin="0:10.000" end="0:12.000">Desde</span> <span begin="0:12.000" end="0:13.500">la</span> <span begin="0:13.500" end="0:15.500">prime</span><span begin="0:15.500" end="0:16.500">ra</span> <span begin="0:16.500" end="0:17.000">vez</span>
      </p>
      <p begin="0:18.500" end="0:26.000" itunes:key="L3" ttm:agent="v1">
        <span begin="0:18.500" end="0:21.000">Contando</span> <span begin="0:21.000" end="0:23.500">cada</span> <span begin="0:23.500" end="0:26.000">latido hoy</span>
      </p>
    </div>
  </body>
</tt>"#;

pub struct LyricsBridgeRust {
    pub(super) loading: bool,
    pub(super) has_lyrics: bool,
    pub(super) is_synced: bool,
    pub(super) is_word_synced: bool,
    pub(super) song_id: QString,
    pub(super) language: QString,
    pub(super) timing_mode: QString,
    pub(super) has_translations: bool,
    pub(super) has_transliterations: bool,
    pub(super) show_translation: bool,
    pub(super) show_transliteration: bool,
    pub(super) translation_loading: bool,
    pub(super) transliteration_loading: bool,
    pub(super) offline_romanization_enabled: bool,
    pub(super) lines_json: QString,
    pub(super) agents_json: QString,
    pub(super) songwriters_json: QString,
    pub(super) lyrics_source: QString,
    pub(super) lyrics_source_url: QString,
    pub(super) lyrics_curator: QString,
    pub(super) lyrics_curator_url: QString,
    pub(super) active_provider: QString,
    pub(super) external_lyrics_enabled: bool,
    pub(super) prefer_external_lyrics: bool,
    pub(super) preferred_provider: QString,
    pub(super) custom_kpoe_url: QString,
    pub(super) error_message: QString,
    pub(super) active_line_index: i32,
    pub(super) active_word_index: i32,
    pub(super) active_word_progress: f64,
    pub(super) active_bg_word_index: i32,
    pub(super) snippet_loading: bool,
    pub(super) snippet_json: QString,
    pub(super) snippet_error: QString,
    pub(super) engine: Option<LyricsSyncEngine>,
    pub(super) tracker: LyricDisplayTracker,
    pub(super) active_req_id: u64,
    pub(super) trans_req_id: u64,
    pub(super) rom_req_id: u64,
    pub(super) snippet_req_id: u64,
    pub(super) loaded_song_id: String,
    pub(super) drawer_open: bool,
    pub(super) lyrics_config: LyricsConfig,
}

impl Default for LyricsBridgeRust {
    fn default() -> Self {
        Self {
            loading: false,
            has_lyrics: false,
            is_synced: false,
            is_word_synced: false,
            song_id: QString::default(),
            language: QString::default(),
            timing_mode: QString::from("None"),
            has_translations: false,
            has_transliterations: false,
            show_translation: false,
            show_transliteration: false,
            translation_loading: false,
            transliteration_loading: false,
            offline_romanization_enabled: false,
            lines_json: QString::from("[]"),
            agents_json: QString::from("{}"),
            songwriters_json: QString::from("[]"),
            lyrics_source: QString::default(),
            lyrics_source_url: QString::default(),
            lyrics_curator: QString::default(),
            lyrics_curator_url: QString::default(),
            active_provider: QString::default(),
            external_lyrics_enabled: true,
            prefer_external_lyrics: false,
            preferred_provider: QString::from("auto"),
            custom_kpoe_url: QString::default(),
            error_message: QString::default(),
            active_line_index: -1,
            active_word_index: -1,
            active_word_progress: 0.0,
            active_bg_word_index: -1,
            snippet_loading: false,
            snippet_json: QString::from("{}"),
            snippet_error: QString::default(),
            engine: None,
            tracker: LyricDisplayTracker::default(),
            active_req_id: 0,
            trans_req_id: 0,
            rom_req_id: 0,
            snippet_req_id: 0,
            loaded_song_id: String::new(),
            drawer_open: false,
            lyrics_config: LyricsConfig::default(),
        }
    }
}

fn now_epoch_ms() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_millis() as u64
}

fn apply_parsed_lyrics(
    qobj: Pin<&mut qobject::LyricsBridge>,
    song_id: &str,
    provider: &str,
    parsed: ParsedLyrics,
) {
    let prep = prepare_lyrics_payload(song_id.to_owned(), provider.to_owned(), parsed);
    apply_prepared_lyrics(qobj, prep);
}

fn apply_prepared_lyrics(mut qobj: Pin<&mut qobject::LyricsBridge>, prep: PreparedLyricsPayload) {
    let song_id = prep.song_id;
    let provider = prep.provider;
    let parsed = prep.parsed;
    let lines_json = prep.lines_json;
    let agents_json = prep.agents_json;
    let writers_json = prep.writers_json;
    let engine = LyricsSyncEngine::new(parsed.clone());
    let synced = engine.is_synced();
    let word_synced = parsed.timing == LyricsTiming::Word;
    let has_lines = !parsed.lines.is_empty();

    qobj.as_mut().set_loading(false);
    qobj.as_mut().set_has_lyrics(has_lines);
    qobj.as_mut().set_is_synced(synced);
    qobj.as_mut().set_is_word_synced(word_synced);
    qobj.as_mut().set_song_id(QString::from(&song_id));
    qobj.as_mut().set_language(QString::from(&parsed.lang));
    qobj.as_mut()
        .set_timing_mode(QString::from(parsed.timing.as_display_type()));
    qobj.as_mut().set_has_translations(parsed.has_translations);
    qobj.as_mut()
        .set_has_transliterations(parsed.has_transliterations);
    qobj.as_mut().set_agents_json(QString::from(&agents_json));
    qobj.as_mut().set_lines_json(QString::from(&lines_json));
    qobj.as_mut()
        .set_songwriters_json(QString::from(&writers_json));
    qobj.as_mut()
        .set_lyrics_source(QString::from(parsed.source_name.as_deref().unwrap_or("")));
    qobj.as_mut()
        .set_lyrics_source_url(QString::from(parsed.source_url.as_deref().unwrap_or("")));
    qobj.as_mut()
        .set_lyrics_curator(QString::from(parsed.curator_name.as_deref().unwrap_or("")));
    qobj.as_mut()
        .set_lyrics_curator_url(QString::from(parsed.curator_url.as_deref().unwrap_or("")));
    qobj.as_mut().set_active_provider(QString::from(&provider));
    qobj.as_mut().set_error_message(QString::default());
    qobj.as_mut().set_active_line_index(-1);
    qobj.as_mut().set_active_word_index(-1);
    qobj.as_mut().set_active_word_progress(0.0);
    qobj.as_mut().set_active_bg_word_index(-1);

    let drawer_open = qobj.as_ref().drawer_open;
    let show_tr = qobj.as_ref().show_translation;
    let show_tl = qobj.as_ref().show_transliteration;
    let mut rust = qobj.as_mut().rust_mut();
    rust.loaded_song_id = song_id.clone();
    rust.engine = Some(engine);
    if drawer_open && has_lines {
        let ev = rust
            .tracker
            .start(&song_id, &parsed, show_tr, show_tl, now_epoch_ms());
        spawn_lyric_telemetry(
            ev.lyric_id,
            ev.language,
            ev.display_type,
            ev.display_translation,
            ev.display_transliteration,
            ev.duration_ms,
        );
    }
}

impl qobject::LyricsBridge {
    pub fn load_for_track(self: Pin<&mut Self>, song_id: &QString) {
        self.start_lyrics_load(song_id.to_string(), None);
    }

    pub fn reload_with_provider(self: Pin<&mut Self>, provider: &QString) {
        let sid = self.song_id.to_string();
        if sid.trim().is_empty() {
            return;
        }
        let prov = provider.to_string().trim().to_owned();
        let override_prov = if prov.is_empty() { None } else { Some(prov) };
        self.start_lyrics_load(sid, override_prov);
    }

    pub fn reload_saved_lyrics(mut self: Pin<&mut Self>, daap_id: i32) {
        let sid = self.song_id.to_string();
        let shown = shared_library_store().daap_id_for_song(&sid);
        if shown.is_none() || shown != u32::try_from(daap_id).ok() {
            return;
        }
        self.as_mut().rust_mut().loaded_song_id.clear();
        self.start_lyrics_load(sid, None);
    }

    fn start_lyrics_load(
        mut self: Pin<&mut Self>,
        raw_song_id: String,
        provider_override: Option<String>,
    ) {
        let sid = raw_song_id.trim().to_owned();
        if sid.is_empty() || sid.starts_with("ra.") {
            if let Some(stop_ev) = self.as_mut().rust_mut().tracker.stop(now_epoch_ms()) {
                spawn_lyric_telemetry(
                    stop_ev.lyric_id,
                    stop_ev.language,
                    stop_ev.display_type,
                    stop_ev.display_translation,
                    stop_ev.display_transliteration,
                    stop_ev.duration_ms,
                );
            }
            let next_req = self.active_req_id.wrapping_add(1);
            let mut rust = self.as_mut().rust_mut();
            rust.active_req_id = next_req;
            rust.loaded_song_id.clear();
            rust.engine = None;
            self.as_mut().set_loading(false);
            self.as_mut().set_has_lyrics(false);
            self.as_mut().set_is_synced(false);
            self.as_mut().set_is_word_synced(false);
            self.as_mut().set_song_id(QString::default());
            self.as_mut().set_agents_json(QString::from("{}"));
            self.as_mut().set_lines_json(QString::from("[]"));
            self.as_mut().set_songwriters_json(QString::from("[]"));
            self.as_mut().set_lyrics_source(QString::default());
            self.as_mut().set_lyrics_source_url(QString::default());
            self.as_mut().set_lyrics_curator(QString::default());
            self.as_mut().set_lyrics_curator_url(QString::default());
            self.as_mut().set_active_provider(QString::default());
            self.as_mut().set_active_line_index(-1);
            return;
        }
        if provider_override.is_none() && sid == self.loaded_song_id && self.has_lyrics {
            return;
        }

        if let Some(stop_ev) = self.as_mut().rust_mut().tracker.stop(now_epoch_ms()) {
            spawn_lyric_telemetry(
                stop_ev.lyric_id,
                stop_ev.language,
                stop_ev.display_type,
                stop_ev.display_translation,
                stop_ev.display_transliteration,
                stop_ev.duration_ms,
            );
        }

        let external_enabled = self.external_lyrics_enabled;
        let prefer_external = self.prefer_external_lyrics;
        let preferred_provider = self
            .preferred_provider
            .to_string()
            .trim()
            .to_ascii_lowercase();
        let custom_kpoe_url = self.custom_kpoe_url.to_string();
        let mut lyrics_cfg = self.lyrics_config.clone();
        if lyrics_cfg.custom_kpoe_url.trim().is_empty() && !custom_kpoe_url.trim().is_empty() {
            lyrics_cfg.custom_kpoe_url = custom_kpoe_url;
        }
        let offline_rom =
            self.offline_romanization_enabled && prefers_offline_romanization(&lyrics_cfg);
        let force_reload = provider_override.is_some();
        let saved_first = provider_override
            .as_deref()
            .is_none_or(|provider| provider.eq_ignore_ascii_case("auto"));
        let source_mode = provider_override
            .map(|p| p.to_ascii_lowercase())
            .unwrap_or_else(|| {
                if preferred_provider.is_empty() {
                    "auto".to_owned()
                } else {
                    preferred_provider
                }
            });

        let req_id = self.active_req_id.wrapping_add(1);
        {
            let mut rust = self.as_mut().rust_mut();
            rust.active_req_id = req_id;
            rust.loaded_song_id = sid.clone();
            rust.engine = None;
        }
        self.as_mut().set_loading(true);
        self.as_mut().set_translation_loading(false);
        self.as_mut().set_transliteration_loading(false);
        self.as_mut().set_has_lyrics(false);
        self.as_mut().set_is_synced(false);
        self.as_mut().set_is_word_synced(false);
        self.as_mut().set_has_translations(false);
        self.as_mut().set_has_transliterations(false);
        self.as_mut().set_song_id(QString::from(&sid));
        self.as_mut().set_agents_json(QString::from("{}"));
        self.as_mut().set_lines_json(QString::from("[]"));
        self.as_mut().set_songwriters_json(QString::from("[]"));
        self.as_mut().set_lyrics_source(QString::default());
        self.as_mut().set_lyrics_source_url(QString::default());
        self.as_mut().set_lyrics_curator(QString::default());
        self.as_mut().set_lyrics_curator_url(QString::default());
        self.as_mut().set_active_provider(QString::default());
        self.as_mut().set_error_message(QString::default());
        self.as_mut().set_active_line_index(-1);
        self.as_mut().set_active_word_index(-1);
        self.as_mut().set_active_word_progress(0.0);
        self.as_mut().set_active_bg_word_index(-1);

        let qt_thread = self.qt_thread();
        let req = LyricsLoadRequest {
            song_id: sid,
            source_mode,
            external_enabled,
            prefer_external,
            offline_romanization: offline_rom,
            force_reload,
            saved_first,
            lyrics_config: lyrics_cfg,
        };

        shared_runtime().spawn(async move {
            let prepared_outcome = match load_lyrics(req).await {
                LyricsLoadOutcome::Found {
                    song_id,
                    provider,
                    parsed,
                } => Ok(prepare_lyrics_payload(song_id, provider, parsed)),
                LyricsLoadOutcome::NotFound => Err(None),
                LyricsLoadOutcome::Error(msg) => Err(Some(msg)),
            };

            let _ = qt_thread.queue(move |mut qobj| {
                if qobj.as_ref().active_req_id != req_id {
                    return;
                }
                match prepared_outcome {
                    Ok(prep) => {
                        let has_tr = prep.parsed.has_translations;
                        let need_tl_for_parsed =
                            needs_transliteration_fetch(&prep.parsed, &qobj.as_ref().lyrics_config);
                        let has_lines = !prep.parsed.lines.is_empty();
                        apply_prepared_lyrics(qobj.as_mut(), prep);
                        if has_lines {
                            let allow_ext_tr_tl = qobj.as_ref().offline_romanization_enabled;
                            let need_tr = allow_ext_tr_tl
                                && qobj.as_ref().show_translation
                                && (!has_tr
                                    || qobj.as_ref().lyrics_config.override_translate_target);
                            let need_tl = allow_ext_tr_tl
                                && qobj.as_ref().show_transliteration
                                && need_tl_for_parsed;
                            if need_tr {
                                qobj.as_mut().request_translation(false);
                            }
                            if need_tl {
                                qobj.as_mut().request_transliteration(false);
                            }
                        }
                    }
                    Err(None) => {
                        qobj.as_mut().set_loading(false);
                        qobj.as_mut().set_has_lyrics(false);
                        qobj.as_mut().set_error_message(QString::default());
                    }
                    Err(Some(msg)) => {
                        log_error("lyrics", &msg);
                        qobj.as_mut().set_loading(false);
                        qobj.as_mut().set_has_lyrics(false);
                        qobj.as_mut()
                            .set_error_message(QString::from("Unable to load lyrics"));
                    }
                }
            });
        });
    }

    pub fn update_playback_position(mut self: Pin<&mut Self>, pos_ms: i64) {
        let Some(state) = self
            .as_ref()
            .engine
            .as_ref()
            .map(|e| e.state_at(pos_ms.max(0) as u64))
        else {
            return;
        };
        let line_idx = state.active_line_index.map(|i| i as i32).unwrap_or(-1);
        let word_idx = state.active_word_index.map(|i| i as i32).unwrap_or(-1);
        let bg_idx = state.active_bg_word_index.map(|i| i as i32).unwrap_or(-1);

        if self.active_line_index != line_idx {
            self.as_mut().set_active_line_index(line_idx);
        }
        if self.active_word_index != word_idx {
            self.as_mut().set_active_word_index(word_idx);
        }
        if (self.active_word_progress - state.active_word_progress).abs() > 0.015 {
            self.as_mut()
                .set_active_word_progress(state.active_word_progress);
        }
        if self.active_bg_word_index != bg_idx {
            self.as_mut().set_active_bg_word_index(bg_idx);
        }
    }

    pub fn update_lyrics_config(mut self: Pin<&mut Self>, config_json: &QString) {
        let cfg = LyricsConfig::from_json(&config_json.to_string());
        let rom_cfg_changed = {
            let prev = &self.as_ref().lyrics_config;
            prev.romanization_provider != cfg.romanization_provider
                || prev.transliteration_target_script != cfg.transliteration_target_script
                || prev.gemini_romanization_model != cfg.gemini_romanization_model
                || prev.open_router_model != cfg.open_router_model
        };
        let custom_url = cfg.custom_kpoe_url.clone();
        self.as_mut().rust_mut().lyrics_config = cfg;
        self.as_mut()
            .set_custom_kpoe_url(QString::from(&custom_url));
        if rom_cfg_changed
            && self.offline_romanization_enabled
            && self.show_transliteration
            && self.has_lyrics
        {
            let need_tl = self
                .as_ref()
                .engine
                .as_ref()
                .map(|e| needs_transliteration_fetch(e.parsed(), &self.as_ref().lyrics_config))
                .unwrap_or(false);
            if need_tl {
                self.request_transliteration(false);
            }
        }
    }

    pub fn clear_lyrics_cache(self: Pin<&mut Self>) {
        shared_runtime().spawn(async {
            let _ = tokio::task::spawn_blocking(clear_all_lyrics_caches).await;
        });
    }

    pub fn request_translation(mut self: Pin<&mut Self>, force_reload: bool) {
        let Some(parsed) = self.as_ref().engine.as_ref().map(|e| e.parsed().clone()) else {
            return;
        };
        if parsed.lines.is_empty() {
            return;
        }
        let sid = self.song_id.to_string();
        let active_prov = self.active_provider.to_string();
        let cfg = self.lyrics_config.clone();
        let base_req_id = self.active_req_id;
        let next_trans_req = self.trans_req_id.wrapping_add(1);
        self.as_mut().rust_mut().trans_req_id = next_trans_req;
        self.as_mut().set_translation_loading(true);

        let qt_thread = self.qt_thread();

        shared_runtime().spawn(async move {
            let res = translate_track_lyrics(&parsed, &sid, &active_prov, &cfg, force_reload).await;

            let _ = qt_thread.queue(move |mut qobj| {
                if qobj.as_ref().active_req_id != base_req_id
                    || qobj.as_ref().trans_req_id != next_trans_req
                {
                    return;
                }
                qobj.as_mut().set_translation_loading(false);
                match res {
                    Ok(translated) => {
                        let mut merged = qobj
                            .as_ref()
                            .engine
                            .as_ref()
                            .map(|e| e.parsed().clone())
                            .unwrap_or_else(|| translated.clone());
                        merge_translation(&mut merged, translated);
                        apply_parsed_lyrics(qobj, &sid, &active_prov, merged);
                    }
                    Err(err) => {
                        log_error("lyrics_translation", &err);
                    }
                }
            });
        });
    }

    pub fn request_transliteration(mut self: Pin<&mut Self>, force_reload: bool) {
        let Some(parsed) = self.as_ref().engine.as_ref().map(|e| e.parsed().clone()) else {
            return;
        };
        if parsed.lines.is_empty() {
            return;
        }
        let sid = self.song_id.to_string();
        let active_prov = self.active_provider.to_string();
        let cfg = self.lyrics_config.clone();
        let base_req_id = self.active_req_id;
        let next_rom_req = self.rom_req_id.wrapping_add(1);
        self.as_mut().rust_mut().rom_req_id = next_rom_req;
        self.as_mut().set_transliteration_loading(true);

        let qt_thread = self.qt_thread();

        shared_runtime().spawn(async move {
            let res = romanize_track_lyrics(&parsed, &sid, &active_prov, &cfg, force_reload).await;

            let _ = qt_thread.queue(move |mut qobj| {
                if qobj.as_ref().active_req_id != base_req_id
                    || qobj.as_ref().rom_req_id != next_rom_req
                {
                    return;
                }
                qobj.as_mut().set_transliteration_loading(false);
                match res {
                    Ok(romanized) => {
                        let mut merged = qobj
                            .as_ref()
                            .engine
                            .as_ref()
                            .map(|e| e.parsed().clone())
                            .unwrap_or_else(|| romanized.clone());
                        merge_transliteration(&mut merged, romanized);
                        apply_parsed_lyrics(qobj, &sid, &active_prov, merged);
                    }
                    Err(err) => {
                        log_error("lyrics_romanization", &err);
                    }
                }
            });
        });
    }

    pub fn set_translation_enabled(mut self: Pin<&mut Self>, enabled: bool) {
        self.as_mut().set_show_translation(enabled);
        let show_tl = self.show_transliteration;
        if let Some(ev) = self
            .as_mut()
            .rust_mut()
            .tracker
            .update(enabled, show_tl, now_epoch_ms())
        {
            spawn_lyric_telemetry(
                ev.lyric_id,
                ev.language,
                ev.display_type,
                ev.display_translation,
                ev.display_transliteration,
                ev.duration_ms,
            );
        }
        if enabled
            && self.offline_romanization_enabled
            && self.has_lyrics
            && (!self.has_translations || self.lyrics_config.override_translate_target)
        {
            self.request_translation(false);
        }
    }

    pub fn set_transliteration_enabled(mut self: Pin<&mut Self>, enabled: bool) {
        self.as_mut().set_show_transliteration(enabled);
        let show_tr = self.show_translation;
        if let Some(ev) = self
            .as_mut()
            .rust_mut()
            .tracker
            .update(show_tr, enabled, now_epoch_ms())
        {
            spawn_lyric_telemetry(
                ev.lyric_id,
                ev.language,
                ev.display_type,
                ev.display_translation,
                ev.display_transliteration,
                ev.duration_ms,
            );
        }
        if enabled && self.offline_romanization_enabled && self.has_lyrics {
            let need_tl = self
                .as_ref()
                .engine
                .as_ref()
                .map(|e| needs_transliteration_fetch(e.parsed(), &self.as_ref().lyrics_config))
                .unwrap_or(!self.has_transliterations);
            if need_tl {
                self.request_transliteration(false);
            }
        }
    }

    pub fn set_offline_romanizer_enabled(mut self: Pin<&mut Self>, enabled: bool) {
        self.as_mut().set_offline_romanization_enabled(enabled);
        if !enabled {
            let needs_clean_reload = self.has_lyrics
                && self.as_ref().engine.as_ref().is_some_and(|e| {
                    let p = e.parsed();
                    p.is_transliteration_automatically_created == Some(true)
                        || p.is_translation_automatically_created == Some(true)
                });
            if needs_clean_reload {
                let sid = self.song_id.to_string();
                if !sid.trim().is_empty() {
                    self.as_mut().rust_mut().loaded_song_id.clear();
                    self.start_lyrics_load(sid, None);
                }
            }
            return;
        }
        if !prefers_offline_romanization(&self.as_ref().lyrics_config) {
            if self.show_transliteration && self.has_lyrics {
                let need_tl = self
                    .as_ref()
                    .engine
                    .as_ref()
                    .map(|e| needs_transliteration_fetch(e.parsed(), &self.as_ref().lyrics_config))
                    .unwrap_or(false);
                if need_tl {
                    self.request_transliteration(false);
                }
            }
            return;
        }
        let sid = self.song_id.to_string();
        let maybe_updated = self
            .as_ref()
            .engine
            .as_ref()
            .map(|e| e.parsed().clone())
            .filter(|p| !p.has_transliterations)
            .and_then(|mut parsed| {
                apply_offline_romanization_to_parsed(&mut parsed).then_some(parsed)
            });
        if let Some(parsed) = maybe_updated {
            let cur_prov = self.active_provider.to_string();
            apply_parsed_lyrics(self, &sid, &cur_prov, parsed);
        }
    }

    pub fn set_drawer_open(mut self: Pin<&mut Self>, open: bool) {
        let was_open = self.drawer_open;
        let show_tr = self.show_translation;
        let show_tl = self.show_transliteration;
        let sid = self.song_id.to_string();
        let mut rust = self.as_mut().rust_mut();
        rust.drawer_open = open;
        if open && !was_open {
            let rust_ref = &mut *rust;
            if let Some(parsed) = rust_ref.engine.as_ref().map(|e| e.parsed())
                && !parsed.lines.is_empty()
                && !sid.is_empty()
            {
                let ev = rust_ref
                    .tracker
                    .start(&sid, parsed, show_tr, show_tl, now_epoch_ms());
                spawn_lyric_telemetry(
                    ev.lyric_id,
                    ev.language,
                    ev.display_type,
                    ev.display_translation,
                    ev.display_transliteration,
                    ev.duration_ms,
                );
            }
        } else if !open
            && was_open
            && let Some(stop_ev) = rust.tracker.stop(now_epoch_ms())
        {
            spawn_lyric_telemetry(
                stop_ev.lyric_id,
                stop_ev.language,
                stop_ev.display_type,
                stop_ev.display_translation,
                stop_ev.display_transliteration,
                stop_ev.duration_ms,
            );
        }
    }

    pub fn fetch_snippet(
        mut self: Pin<&mut Self>,
        song_id: &QString,
        ts_ms: i64,
        te_ms: i64,
        tk: &QString,
        fallback_lines_json: &QString,
        title: &QString,
        artist: &QString,
        album: &QString,
        artwork_url: &QString,
    ) {
        let ts = ts_ms.max(0) as u64;
        let te = te_ms.max(ts_ms).max(0) as u64;
        let req = LyricsSnippetRequest {
            song_id: song_id.to_string(),
            ts_ms: ts,
            te_ms: te,
            tk: tk.to_string(),
            fallback_lines: serde_json::from_str(&fallback_lines_json.to_string())
                .unwrap_or_default(),
            title: title.to_string(),
            artist: artist.to_string(),
            album: album.to_string(),
            artwork_url: artwork_url.to_string(),
        };

        let req_id = self.snippet_req_id.wrapping_add(1);
        self.as_mut().rust_mut().snippet_req_id = req_id;
        self.as_mut().set_snippet_loading(true);
        self.as_mut().set_snippet_error(QString::default());

        let qt_thread = self.qt_thread();

        shared_runtime().spawn(async move {
            let payload = fetch_lyrics_snippet(req).await;
            let json = serde_json::to_string(&payload).unwrap_or_else(|_| "{}".into());
            let _ = qt_thread.queue(move |mut qobj| {
                if qobj.as_ref().snippet_req_id != req_id {
                    return;
                }
                qobj.as_mut().set_snippet_loading(false);
                qobj.as_mut().set_snippet_json(QString::from(&json));
            });
        });
    }

    pub fn load_mock_ttml_sample(mut self: Pin<&mut Self>) {
        if let Ok(parsed) = parse_lyrics(SAMPLE_MOCK_TTML) {
            let next_req = self.active_req_id.wrapping_add(1);
            self.as_mut().rust_mut().active_req_id = next_req;
            apply_parsed_lyrics(self.as_mut(), "1506824657-1", "apple", parsed);
            self.as_mut().set_show_translation(true);
            self.as_mut().update_playback_position(14_000);
        }
    }
}
