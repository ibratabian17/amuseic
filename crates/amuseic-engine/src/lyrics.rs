use crate::events::{EngineEvent, emit_event};
use crate::external_lyrics::{
    CachedLyricsEntry, LyricsConfig, TrackLyricsQuery, fetch_external_best,
    fetch_external_specific, get_cached_external_disk, get_cached_session_lyrics,
    put_cached_external_disk, put_cached_session_lyrics,
};
use crate::lyrics_translation::{romanize_parsed_lyrics, translate_parsed_lyrics};
use crate::platform::platform;
use crate::state::{
    current_locale, log_error, shared_client, shared_controller, shared_runtime,
    wait_for_session_boot,
};
use amuseic_api::endpoints;
use amuseic_lyrics::{
    LyricsTiming, ParseOptions, ParsedLyrics, parse_lyrics_with_options,
    romanize::apply_offline_romanization,
};
use std::collections::HashMap;
use std::sync::Arc;

/// Provider label while showing lyrics saved with the track by the user.
pub const SAVED_PROVIDER: &str = "saved";

#[derive(Debug, Clone)]
pub struct LyricsLoadRequest {
    pub song_id: String,
    pub source_mode: String,
    pub external_enabled: bool,
    pub prefer_external: bool,
    pub offline_romanization: bool,
    pub force_reload: bool,
    pub saved_first: bool,
    pub lyrics_config: LyricsConfig,
}

#[derive(Debug, Clone)]
pub enum LyricsLoadOutcome {
    Found {
        song_id: String,
        provider: String,
        parsed: ParsedLyrics,
    },
    NotFound,
    Error(String),
}

#[derive(Debug, Clone)]
pub struct PreparedLyricsPayload {
    pub song_id: String,
    pub provider: String,
    pub parsed: ParsedLyrics,
    pub lines_json: String,
    pub agents_json: String,
    pub writers_json: String,
}

#[derive(Debug, Clone)]
pub struct LyricsSnippetRequest {
    pub song_id: String,
    pub ts_ms: u64,
    pub te_ms: u64,
    pub tk: String,
    pub fallback_lines: Vec<String>,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub artwork_url: String,
}

pub fn prefers_offline_romanization(cfg: &LyricsConfig) -> bool {
    let prov = cfg.romanization_provider.trim();
    let script = cfg.transliteration_target_script.trim();
    (prov.is_empty() || prov.eq_ignore_ascii_case("offline"))
        && (script.is_empty() || script.eq_ignore_ascii_case("latin"))
}

pub fn needs_transliteration_fetch(parsed: &ParsedLyrics, cfg: &LyricsConfig) -> bool {
    let script = cfg.transliteration_target_script.trim();
    let non_latin = !script.is_empty() && !script.eq_ignore_ascii_case("latin");
    !parsed.has_transliterations || non_latin
}

pub fn prepare_lyrics_payload(
    song_id: String,
    provider: String,
    parsed: ParsedLyrics,
) -> PreparedLyricsPayload {
    let lines_json = serde_json::to_string(&parsed.lines).unwrap_or_else(|_| "[]".into());
    let agents_map: HashMap<&str, serde_json::Value> = parsed
        .agent_types
        .iter()
        .map(|(k, v)| (k.as_str(), serde_json::json!({ "type": v })))
        .collect();
    let agents_json = serde_json::to_string(&agents_map).unwrap_or_else(|_| "{}".into());
    let writers_json = serde_json::to_string(&parsed.songwriters).unwrap_or_else(|_| "[]".into());
    PreparedLyricsPayload {
        song_id,
        provider,
        parsed,
        lines_json,
        agents_json,
        writers_json,
    }
}

pub fn merge_translation(base: &mut ParsedLyrics, translated: ParsedLyrics) {
    if base.lines.len() == translated.lines.len() {
        for (dst, src) in base.lines.iter_mut().zip(translated.lines.iter()) {
            dst.translation = src.translation.clone();
        }
        for (dv, sv) in base.verses.iter_mut().zip(translated.verses.iter()) {
            for (dl, sl) in dv.lines.iter_mut().zip(sv.lines.iter()) {
                dl.translation = sl.translation.clone();
            }
        }
        base.has_translations = translated.has_translations;
        base.is_translation_automatically_created = translated.is_translation_automatically_created;
    } else {
        *base = translated;
    }
}

pub fn merge_transliteration(base: &mut ParsedLyrics, romanized: ParsedLyrics) {
    if base.lines.len() == romanized.lines.len() {
        for (dst, src) in base.lines.iter_mut().zip(romanized.lines.iter()) {
            dst.transliteration = src.transliteration.clone();
            dst.transliteration_text = src.transliteration_text.clone();
        }
        for (dv, sv) in base.verses.iter_mut().zip(romanized.verses.iter()) {
            for (dl, sl) in dv.lines.iter_mut().zip(sv.lines.iter()) {
                dl.transliteration = sl.transliteration.clone();
                dl.transliteration_text = sl.transliteration_text.clone();
            }
        }
        base.has_transliterations = romanized.has_transliterations;
        base.is_transliteration_automatically_created =
            romanized.is_transliteration_automatically_created;
    } else {
        *base = romanized;
    }
}

pub fn apply_offline_romanization_to_parsed(parsed: &mut ParsedLyrics) -> bool {
    if apply_offline_romanization(&mut parsed.lines, &mut parsed.verses) {
        parsed.has_transliterations = true;
        if parsed.is_transliteration_automatically_created.is_none() {
            parsed.is_transliteration_automatically_created = Some(true);
        }
        true
    } else {
        false
    }
}

pub fn spawn_lyric_telemetry(
    lyric_id: String,
    language: String,
    display_type: String,
    display_translation: bool,
    display_transliteration: bool,
    duration_ms: u64,
) {
    if lyric_id.trim().is_empty() || lyric_id.trim().starts_with("daap.") {
        return;
    }
    let ctrl = Arc::clone(shared_controller());
    shared_runtime().spawn(async move {
        ctrl.send_lyric_display(
            &lyric_id,
            &language,
            &display_type,
            display_translation,
            display_transliteration,
            duration_ms,
        )
        .await;
    });
}

async fn load_saved_lyrics(song_id: &str, opts: ParseOptions) -> Option<ParsedLyrics> {
    let loader = Arc::clone(platform().saved_lyrics_loader.as_ref()?);
    wait_for_session_boot().await;
    let id = song_id.to_owned();
    let loaded = tokio::task::spawn_blocking(move || {
        loader(&id).and_then(|text| amuseic_lyrics::external::parse_user_text(&text, &opts))
    });
    loaded.await.unwrap_or_else(|err| {
        log_error("lyrics", &format!("Saved lyrics task failed: {err}"));
        None
    })
}

async fn current_track_query(song_id: &str) -> Option<TrackLyricsQuery> {
    let snap = shared_controller().snapshot().await;
    if snap.track_id == song_id && (!snap.track_title.is_empty() || !snap.track_artist.is_empty()) {
        Some(TrackLyricsQuery {
            title: snap.track_title,
            artist: snap.track_artist,
            album: snap.track_album,
            duration_secs: (snap.duration_ms as f64) / 1000.0,
            is_video: snap.is_video,
            isrc: None,
        })
    } else {
        None
    }
}

pub async fn load_lyrics(req: LyricsLoadRequest) -> LyricsLoadOutcome {
    let sid = req.song_id;
    let source_mode = req.source_mode;
    let external_enabled = req.external_enabled;
    let prefer_external = req.prefer_external;
    let offline_rom = req.offline_romanization;
    let force_reload = req.force_reload;
    let saved_first = req.saved_first;
    let lyrics_cfg = req.lyrics_config;

    let cfg_sig = format!(
        "{}|{}|{}|{}",
        lyrics_cfg.lyrics_provider_order,
        lyrics_cfg.lyrics_source_order,
        lyrics_cfg.custom_kpoe_url,
        lyrics_cfg.prefer_unison_video
    );
    let cache_ttl = lyrics_cfg.cache_ttl_secs();
    let (init_sf, init_lang) = current_locale();
    let session_key = format!(
        "{sid}|{init_sf}|{init_lang}|{source_mode}|{prefer_external}|{external_enabled}|{offline_rom}|{cfg_sig}"
    );
    let ext_disk_key = format!("{sid}|{source_mode}|{offline_rom}|{cfg_sig}");

    let mut outcome_opt: Option<LyricsLoadOutcome> = None;

    if saved_first {
        let opts = ParseOptions {
            offline_romanization: offline_rom,
        };
        outcome_opt = load_saved_lyrics(&sid, opts)
            .await
            .map(|parsed| LyricsLoadOutcome::Found {
                song_id: sid.clone(),
                provider: SAVED_PROVIDER.to_owned(),
                parsed,
            });
    }

    if outcome_opt.is_none() && !force_reload {
        if let Some(cached) = get_cached_session_lyrics(&session_key) {
            outcome_opt = Some(LyricsLoadOutcome::Found {
                song_id: cached.song_id,
                provider: cached.provider,
                parsed: cached.parsed,
            });
        } else if source_mode != "apple" && source_mode != "auto" && external_enabled {
            let disk_key = ext_disk_key.clone();
            if let Ok(Some(cached)) =
                tokio::task::spawn_blocking(move || get_cached_external_disk(&disk_key, cache_ttl))
                    .await
            {
                let entry = CachedLyricsEntry {
                    song_id: cached.song_id.clone(),
                    provider: cached.provider.clone(),
                    parsed: cached.parsed.clone(),
                };
                put_cached_session_lyrics(session_key.clone(), entry);
                outcome_opt = Some(LyricsLoadOutcome::Found {
                    song_id: cached.song_id,
                    provider: cached.provider,
                    parsed: cached.parsed,
                });
            }
        }
    }

    let outcome = if let Some(cached_outcome) = outcome_opt {
        cached_outcome
    } else {
        wait_for_session_boot().await;
        let client = Arc::clone(shared_client());
        let (sf, lang) = current_locale();
        let opts = ParseOptions {
            offline_romanization: offline_rom,
        };
        let query = current_track_query(&sid).await;

        let ensure_external_songwriters =
            |parsed: &mut ParsedLyrics, fallback_writers: &[String]| {
                if parsed.songwriters.is_empty() && !fallback_writers.is_empty() {
                    parsed.songwriters = fallback_writers.to_vec();
                }
            };

        let res = if source_mode == "apple" {
            match endpoints::fetch_song_lyrics(&client, &sf, &lang, &sid).await {
                Ok(payload) => match parse_lyrics_with_options(&payload.ttml, &opts) {
                    Ok(parsed) => LyricsLoadOutcome::Found {
                        song_id: payload.song_id,
                        provider: "apple".to_owned(),
                        parsed,
                    },
                    Err(err) => LyricsLoadOutcome::Error(err.to_string()),
                },
                Err(err) => {
                    let is_not_found = matches!(
                        err,
                        amuseic_api::client::ApiError::BadStatus { status: 404, .. }
                            | amuseic_api::client::ApiError::EmptyBody(_)
                    );
                    if is_not_found {
                        tracing::debug!(target: "amuseic", scope = "lyrics", "No lyrics available: {err}");
                        LyricsLoadOutcome::NotFound
                    } else {
                        LyricsLoadOutcome::Error(err.to_string())
                    }
                }
            }
        } else if source_mode != "auto" {
            if let Some(ref q) = query {
                if let Some((prov, mut ext_parsed)) =
                    fetch_external_specific(&source_mode, q, &lyrics_cfg, force_reload, &opts).await
                {
                    if ext_parsed.songwriters.is_empty()
                        && let Ok(writers) =
                            endpoints::fetch_song_songwriters(&client, &sf, &lang, &sid).await
                    {
                        ext_parsed.songwriters = writers;
                    }
                    LyricsLoadOutcome::Found {
                        song_id: sid.clone(),
                        provider: prov,
                        parsed: ext_parsed,
                    }
                } else {
                    LyricsLoadOutcome::NotFound
                }
            } else {
                LyricsLoadOutcome::NotFound
            }
        } else {
            let apple_res = endpoints::fetch_song_lyrics(&client, &sf, &lang, &sid).await;
            match apple_res {
                Ok(payload) => match parse_lyrics_with_options(&payload.ttml, &opts) {
                    Ok(apple_parsed) => {
                        if external_enabled
                            && prefer_external
                            && apple_parsed.timing != LyricsTiming::Word
                        {
                            let disk_ext = if !force_reload {
                                let dk = ext_disk_key.clone();
                                tokio::task::spawn_blocking(move || {
                                    get_cached_external_disk(&dk, cache_ttl)
                                        .map(|c| (c.provider, c.parsed))
                                })
                                .await
                                .ok()
                                .flatten()
                            } else {
                                None
                            };
                            let fetched_ext = if disk_ext.is_some() {
                                disk_ext
                            } else if let Some(ref q) = query {
                                fetch_external_best(q, &lyrics_cfg, force_reload, &opts).await
                            } else {
                                None
                            };
                            if let Some((prov, mut ext_parsed)) = fetched_ext {
                                let ext_score = amuseic_lyrics::external::score_lyrics(&ext_parsed);
                                let apple_score =
                                    amuseic_lyrics::external::score_lyrics(&apple_parsed);
                                let use_ext = ext_parsed.timing == LyricsTiming::Word
                                    || (ext_parsed.timing == apple_parsed.timing
                                        && ext_score > apple_score);
                                if use_ext {
                                    ensure_external_songwriters(
                                        &mut ext_parsed,
                                        &apple_parsed.songwriters,
                                    );
                                    if ext_parsed.songwriters.is_empty()
                                        && let Ok(writers) = endpoints::fetch_song_songwriters(
                                            &client, &sf, &lang, &sid,
                                        )
                                        .await
                                    {
                                        ext_parsed.songwriters = writers;
                                    }
                                    LyricsLoadOutcome::Found {
                                        song_id: payload.song_id,
                                        provider: prov,
                                        parsed: ext_parsed,
                                    }
                                } else {
                                    LyricsLoadOutcome::Found {
                                        song_id: payload.song_id,
                                        provider: "apple".to_owned(),
                                        parsed: apple_parsed,
                                    }
                                }
                            } else {
                                LyricsLoadOutcome::Found {
                                    song_id: payload.song_id,
                                    provider: "apple".to_owned(),
                                    parsed: apple_parsed,
                                }
                            }
                        } else {
                            LyricsLoadOutcome::Found {
                                song_id: payload.song_id,
                                provider: "apple".to_owned(),
                                parsed: apple_parsed,
                            }
                        }
                    }
                    Err(err) => LyricsLoadOutcome::Error(err.to_string()),
                },
                Err(err) => {
                    let is_not_found = matches!(
                        err,
                        amuseic_api::client::ApiError::BadStatus { status: 404, .. }
                            | amuseic_api::client::ApiError::EmptyBody(_)
                    );
                    let mut ext_outcome = None;
                    if external_enabled {
                        let disk_ext = if !force_reload {
                            let dk = ext_disk_key.clone();
                            tokio::task::spawn_blocking(move || {
                                get_cached_external_disk(&dk, cache_ttl)
                                    .map(|c| (c.provider, c.parsed))
                            })
                            .await
                            .ok()
                            .flatten()
                        } else {
                            None
                        };
                        let fetched_ext = if disk_ext.is_some() {
                            disk_ext
                        } else if let Some(ref q) = query {
                            fetch_external_best(q, &lyrics_cfg, force_reload, &opts).await
                        } else {
                            None
                        };
                        if let Some((prov, mut ext_parsed)) = fetched_ext {
                            if ext_parsed.songwriters.is_empty()
                                && let Ok(writers) =
                                    endpoints::fetch_song_songwriters(&client, &sf, &lang, &sid)
                                        .await
                            {
                                ext_parsed.songwriters = writers;
                            }
                            ext_outcome = Some(LyricsLoadOutcome::Found {
                                song_id: sid.clone(),
                                provider: prov,
                                parsed: ext_parsed,
                            });
                        }
                    }
                    if let Some(found) = ext_outcome {
                        found
                    } else if is_not_found {
                        tracing::debug!(target: "amuseic", scope = "lyrics", "No lyrics available: {err}");
                        LyricsLoadOutcome::NotFound
                    } else {
                        LyricsLoadOutcome::Error(err.to_string())
                    }
                }
            }
        };

        let res = match res {
            LyricsLoadOutcome::Found {
                song_id,
                provider,
                parsed,
            } => {
                let offline_mgr = Arc::clone(shared_controller().offline_storage());
                if offline_mgr.is_track_downloaded(&sid, &song_id)
                    && let Ok(parsed_json) = serde_json::to_string(&parsed)
                {
                    let tid_c = sid.clone();
                    let cid_c = song_id.clone();
                    let prov_c = provider.clone();
                    tokio::task::spawn_blocking(move || {
                        let _ = offline_mgr.store_offline_lyrics(
                            &tid_c,
                            &cid_c,
                            "parsed_json",
                            &prov_c,
                            &parsed_json,
                        );
                    });
                }
                LyricsLoadOutcome::Found {
                    song_id,
                    provider,
                    parsed,
                }
            }
            other => {
                let offline_mgr = Arc::clone(shared_controller().offline_storage());
                let sid_off = sid.clone();
                let off_payload = tokio::task::spawn_blocking(move || {
                    offline_mgr.load_offline_lyrics(&sid_off, &sid_off)
                })
                .await
                .ok()
                .flatten();
                if let Some(off) = off_payload {
                    let parsed_opt = if off.kind == "ttml" {
                        parse_lyrics_with_options(&off.data, &opts).ok()
                    } else {
                        serde_json::from_str::<ParsedLyrics>(&off.data).ok()
                    };
                    if let Some(parsed) = parsed_opt {
                        LyricsLoadOutcome::Found {
                            song_id: sid.clone(),
                            provider: off.provider,
                            parsed,
                        }
                    } else {
                        other
                    }
                } else {
                    other
                }
            }
        };

        if let LyricsLoadOutcome::Found {
            ref song_id,
            ref provider,
            ref parsed,
        } = res
        {
            let entry = CachedLyricsEntry {
                song_id: song_id.clone(),
                provider: provider.clone(),
                parsed: parsed.clone(),
            };
            let resolved_session_key = format!(
                "{sid}|{sf}|{lang}|{source_mode}|{prefer_external}|{external_enabled}|{offline_rom}|{cfg_sig}"
            );
            put_cached_session_lyrics(resolved_session_key, entry.clone());
            if provider != "apple" {
                let dk = ext_disk_key.clone();
                tokio::task::spawn_blocking(move || {
                    put_cached_external_disk(&dk, &entry, cache_ttl);
                });
            }
        }
        res
    };

    match &outcome {
        LyricsLoadOutcome::Found {
            song_id,
            provider,
            parsed,
        } => emit_event(EngineEvent::LyricsLoaded {
            song_id: song_id.clone(),
            provider: provider.clone(),
            has_lyrics: !parsed.lines.is_empty(),
        }),
        LyricsLoadOutcome::NotFound | LyricsLoadOutcome::Error(_) => {
            emit_event(EngineEvent::LyricsLoaded {
                song_id: sid,
                provider: String::new(),
                has_lyrics: false,
            })
        }
    }

    outcome
}

pub async fn translate_track_lyrics(
    parsed: &ParsedLyrics,
    song_id: &str,
    active_provider: &str,
    cfg: &LyricsConfig,
    force_reload: bool,
) -> Result<ParsedLyrics, String> {
    let (_, app_lang) = current_locale();
    let query = current_track_query(song_id).await;
    translate_parsed_lyrics(
        parsed,
        song_id,
        active_provider,
        query.as_ref(),
        &app_lang,
        cfg,
        force_reload,
    )
    .await
}

pub async fn romanize_track_lyrics(
    parsed: &ParsedLyrics,
    song_id: &str,
    active_provider: &str,
    cfg: &LyricsConfig,
    force_reload: bool,
) -> Result<ParsedLyrics, String> {
    let (_, app_lang) = current_locale();
    let query = current_track_query(song_id).await;
    romanize_parsed_lyrics(
        parsed,
        song_id,
        active_provider,
        query.as_ref(),
        &app_lang,
        cfg,
        force_reload,
    )
    .await
}

pub async fn fetch_lyrics_snippet(req: LyricsSnippetRequest) -> endpoints::LyricsSnippetPayload {
    let client = Arc::clone(shared_client());
    let (sf, lang) = current_locale();
    let share_url = format!(
        "https://music.apple.com/{sf}/lyrics/{}?ts={}&te={}&tk={}",
        req.song_id, req.ts_ms, req.te_ms, req.tk
    );
    match endpoints::fetch_lyrics_snippet(
        &client,
        &sf,
        &lang,
        &req.song_id,
        req.ts_ms,
        req.te_ms,
        &req.tk,
    )
    .await
    {
        Ok(mut p) => {
            if p.snippet_lines.is_empty() {
                p.snippet_lines = req.fallback_lines;
            }
            if p.song_name.is_empty() {
                p.song_name = req.title;
            }
            if p.artist_name.is_empty() {
                p.artist_name = req.artist;
            }
            if p.album_name.is_empty() {
                p.album_name = req.album;
            }
            if p.artwork_url.is_empty() {
                p.artwork_url = req.artwork_url;
            }
            if p.share_url.is_empty() {
                p.share_url = share_url;
            }
            p
        }
        Err(_) => endpoints::LyricsSnippetPayload {
            song_id: req.song_id,
            song_name: req.title,
            artist_name: req.artist,
            album_name: req.album,
            artwork_url: req.artwork_url,
            share_url,
            snippet_lines: req.fallback_lines,
            start_ms: req.ts_ms,
            end_ms: req.te_ms,
        },
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use amuseic_lyrics::{LyricLine, LyricVerse, LyricWord};

    fn sample_parsed() -> ParsedLyrics {
        let line = LyricLine {
            begin_ms: 0,
            end_ms: 1000,
            key: "L1".into(),
            agent: "v1".into(),
            align_right: false,
            part_type: String::new(),
            content: "hello".into(),
            words: vec![LyricWord {
                begin_ms: 0,
                end_ms: 1000,
                part_type: String::new(),
                content: "hello".into(),
                has_trailing_whitespace: false,
            }],
            bg: None,
            translation: Some("orig-tr".into()),
            transliteration: Vec::new(),
            transliteration_text: Some("orig-tl".into()),
        };
        let mut agent_types = HashMap::new();
        agent_types.insert("v1".into(), "person".into());
        ParsedLyrics {
            timing: LyricsTiming::Line,
            lang: "en".into(),
            duration_ms: 1000,
            songwriters: vec!["Writer A".into()],
            has_translations: true,
            has_transliterations: true,
            agents: vec!["v1".into()],
            agent_types,
            lines: vec![line.clone()],
            verses: vec![LyricVerse {
                begin_ms: 0,
                end_ms: 1000,
                part_type: String::new(),
                lines: vec![line],
            }],
            ..Default::default()
        }
    }

    #[test]
    fn prefers_offline_romanization_and_needs_transliteration_fetch() {
        let mut cfg = LyricsConfig {
            romanization_provider: "offline".into(),
            transliteration_target_script: "latin".into(),
            ..Default::default()
        };
        assert!(prefers_offline_romanization(&cfg));

        let mut parsed = sample_parsed();
        assert!(!needs_transliteration_fetch(&parsed, &cfg));

        parsed.has_transliterations = false;
        assert!(needs_transliteration_fetch(&parsed, &cfg));

        parsed.has_transliterations = true;
        cfg.transliteration_target_script = "hiragana".into();
        assert!(!prefers_offline_romanization(&cfg));
        assert!(needs_transliteration_fetch(&parsed, &cfg));
    }

    #[test]
    fn prepare_lyrics_payload_serializes_lines_agents_and_writers() {
        let prep = prepare_lyrics_payload("123".into(), "apple".into(), sample_parsed());
        assert_eq!(prep.song_id, "123");
        assert_eq!(prep.provider, "apple");
        let lines: serde_json::Value = serde_json::from_str(&prep.lines_json).unwrap();
        assert_eq!(lines.as_array().unwrap().len(), 1);
        let agents: serde_json::Value = serde_json::from_str(&prep.agents_json).unwrap();
        assert_eq!(agents["v1"]["type"], "person");
        let writers: serde_json::Value = serde_json::from_str(&prep.writers_json).unwrap();
        assert_eq!(writers[0], "Writer A");
    }

    #[test]
    fn merge_translation_and_transliteration_preserve_other_fields() {
        let mut base = sample_parsed();

        let mut translated = sample_parsed();
        translated.lines[0].translation = Some("new-tr".into());
        translated.verses[0].lines[0].translation = Some("new-tr".into());
        translated.is_translation_automatically_created = Some(true);
        merge_translation(&mut base, translated);

        assert_eq!(base.lines[0].translation.as_deref(), Some("new-tr"));
        assert_eq!(
            base.verses[0].lines[0].translation.as_deref(),
            Some("new-tr")
        );
        assert_eq!(
            base.lines[0].transliteration_text.as_deref(),
            Some("orig-tl")
        );
        assert_eq!(base.is_translation_automatically_created, Some(true));

        let mut romanized = sample_parsed();
        romanized.lines[0].transliteration_text = Some("new-tl".into());
        romanized.verses[0].lines[0].transliteration_text = Some("new-tl".into());
        romanized.is_transliteration_automatically_created = Some(true);
        merge_transliteration(&mut base, romanized);

        assert_eq!(base.lines[0].translation.as_deref(), Some("new-tr"));
        assert_eq!(
            base.lines[0].transliteration_text.as_deref(),
            Some("new-tl")
        );
        assert_eq!(
            base.verses[0].lines[0].transliteration_text.as_deref(),
            Some("new-tl")
        );
        assert_eq!(base.is_transliteration_automatically_created, Some(true));
    }
}
