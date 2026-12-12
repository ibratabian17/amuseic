// Adapted from YouLyPlus (https://github.com/ibratabian17/YouLyPlus), licensed under Apache-2.0.

use std::collections::HashMap;

use regex::Regex;
use serde_json::Value;

use crate::parser::{
    BackgroundVocal, LyricLine, LyricVerse, LyricWord, LyricsTiming, ParseOptions, ParsedLyrics,
    parse_lyrics_with_options,
};
use crate::youly::romanizer::apply_offline_romanization;

fn wrap_single_verse(lines: &[LyricLine], timing: LyricsTiming) -> Vec<LyricVerse> {
    if lines.is_empty() {
        return Vec::new();
    }
    let begin_ms = if timing == LyricsTiming::None {
        0
    } else {
        lines.first().map(|l| l.begin_ms).unwrap_or(0)
    };
    let end_ms = if timing == LyricsTiming::None {
        0
    } else {
        lines.last().map(|l| l.end_ms).unwrap_or(0)
    };
    vec![LyricVerse {
        begin_ms,
        end_ms,
        part_type: String::new(),
        lines: lines.to_vec(),
    }]
}

fn finalize_parsed(mut parsed: ParsedLyrics, opts: &ParseOptions) -> Option<ParsedLyrics> {
    if parsed.lines.is_empty() {
        return None;
    }
    if parsed.verses.is_empty() {
        parsed.verses = wrap_single_verse(&parsed.lines, parsed.timing);
    }
    if opts.offline_romanization
        && !parsed.has_transliterations
        && apply_offline_romanization(&mut parsed.lines, &mut parsed.verses)
    {
        parsed.has_transliterations = true;
        if parsed.is_transliteration_automatically_created.is_none() {
            parsed.is_transliteration_automatically_created = Some(true);
        }
    }
    Some(parsed)
}

fn val_u64(v: Option<&Value>) -> u64 {
    let Some(v) = v else { return 0 };
    if let Some(u) = v.as_u64() {
        u
    } else if let Some(f) = v.as_f64() {
        f.max(0.0).round() as u64
    } else if let Some(s) = v.as_str() {
        s.trim().parse::<f64>().unwrap_or(0.0).max(0.0).round() as u64
    } else {
        0
    }
}

fn is_musical_filler(s: &str) -> bool {
    let t = s.trim();
    t.is_empty() || t == "♪" || t == "♪♪" || t == "♫" || t == "♫♫"
}

fn build_translit_words_from_syllabus(
    words: &[LyricWord],
    rom_texts: &[Option<String>],
) -> Vec<LyricWord> {
    if words.is_empty()
        || !rom_texts
            .iter()
            .any(|r| r.as_deref().is_some_and(|s| !s.trim().is_empty()))
    {
        return Vec::new();
    }
    words
        .iter()
        .enumerate()
        .map(|(i, w)| {
            let raw = rom_texts
                .get(i)
                .and_then(|o| o.as_deref())
                .unwrap_or(&w.content);
            let has_ws = raw.ends_with(char::is_whitespace) || w.has_trailing_whitespace;
            LyricWord {
                begin_ms: w.begin_ms,
                end_ms: w.end_ms,
                part_type: w.part_type.clone(),
                content: raw.trim_end().to_owned(),
                has_trailing_whitespace: has_ws,
            }
        })
        .collect()
}

pub fn parse_kpoe_json(json_str: &str, opts: &ParseOptions) -> Option<ParsedLyrics> {
    let root: Value = serde_json::from_str(json_str).ok()?;
    let lyrics_arr = root.get("lyrics").and_then(Value::as_array)?;
    if lyrics_arr.is_empty() {
        return None;
    }

    let raw_type = root
        .get("type")
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_ascii_lowercase();
    let mut timing = match raw_type.as_str() {
        "word" => LyricsTiming::Word,
        "line" => LyricsTiming::Line,
        "none" => LyricsTiming::None,
        _ => LyricsTiming::Line,
    };

    let meta = root.get("metadata").unwrap_or(&Value::Null);
    let lang = meta
        .get("language")
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();
    let source_name = meta
        .get("source")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned);
    let source_url = meta
        .get("sourceUrl")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
        .map(str::to_owned);
    let songwriters: Vec<String> = meta
        .get("songWriters")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(Value::as_str)
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(str::to_owned)
                .collect()
        })
        .unwrap_or_default();

    let song_parts: Vec<String> = meta
        .get("songParts")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .map(|p| {
                    p.get("name")
                        .and_then(Value::as_str)
                        .unwrap_or("")
                        .trim()
                        .to_owned()
                })
                .collect()
        })
        .unwrap_or_default();

    let mut agent_types: HashMap<String, String> = HashMap::new();
    let mut agents: Vec<String> = Vec::new();
    if let Some(obj) = meta.get("agents").and_then(Value::as_object) {
        for (k, v) in obj {
            let t = v
                .get("type")
                .and_then(Value::as_str)
                .unwrap_or("person")
                .to_owned();
            agents.push(k.clone());
            agent_types.insert(k.clone(), t);
        }
    }

    let mut lines = Vec::with_capacity(lyrics_arr.len());
    let mut has_any_syllabus = false;
    let mut has_translations = false;
    let mut has_transliterations = false;
    let mut max_end_ms = 0u64;

    for (idx, item) in lyrics_arr.iter().enumerate() {
        let begin_ms = val_u64(item.get("time"));
        let dur_ms = val_u64(item.get("duration"));
        let end_ms = begin_ms.saturating_add(dur_ms);
        if end_ms > max_end_ms {
            max_end_ms = end_ms;
        }

        let elem = item.get("element").unwrap_or(&Value::Null);
        let agent = elem
            .get("singer")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned();
        if !agent.is_empty() && !agents.contains(&agent) {
            agents.push(agent.clone());
            agent_types
                .entry(agent.clone())
                .or_insert_with(|| "person".to_owned());
        }
        let part_type = elem
            .get("songPart")
            .and_then(Value::as_str)
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_owned)
            .or_else(|| {
                elem.get("songPartIndex")
                    .and_then(Value::as_u64)
                    .and_then(|i| song_parts.get(i as usize))
                    .filter(|s| !s.is_empty())
                    .cloned()
            })
            .unwrap_or_default();

        let mut fg_words = Vec::new();
        let mut bg_words = Vec::new();
        let mut fg_rom_texts: Vec<Option<String>> = Vec::new();
        let mut bg_rom_texts: Vec<Option<String>> = Vec::new();
        let mut fg_text_parts = Vec::new();
        let mut bg_text_parts = Vec::new();

        if let Some(syl_arr) = item.get("syllabus").and_then(Value::as_array) {
            if !syl_arr.is_empty() {
                has_any_syllabus = true;
            }
            for syl in syl_arr {
                let raw_text = syl.get("text").and_then(Value::as_str).unwrap_or("");
                let s_begin = val_u64(syl.get("time"));
                let s_dur = val_u64(syl.get("duration"));
                let s_end = s_begin.saturating_add(s_dur.max(1));
                let is_bg = syl
                    .get("isBackground")
                    .and_then(Value::as_bool)
                    .unwrap_or(false);
                let rom_opt = syl
                    .get("romanizedText")
                    .and_then(Value::as_str)
                    .filter(|s| !s.trim().is_empty())
                    .map(str::to_owned);
                let has_ws = raw_text.ends_with(char::is_whitespace);
                let trimmed = raw_text.trim_end();
                let word = LyricWord {
                    begin_ms: s_begin,
                    end_ms: s_end,
                    part_type: part_type.clone(),
                    content: trimmed.to_owned(),
                    has_trailing_whitespace: has_ws,
                };
                if is_bg {
                    bg_text_parts.push(raw_text);
                    bg_words.push(word);
                    bg_rom_texts.push(rom_opt);
                } else {
                    fg_text_parts.push(raw_text);
                    fg_words.push(word);
                    fg_rom_texts.push(rom_opt);
                }
            }
        }

        let raw_line_text = item.get("text").and_then(Value::as_str).unwrap_or("");
        let content = if !fg_text_parts.is_empty() {
            fg_text_parts.concat().trim().to_owned()
        } else {
            raw_line_text.trim().to_owned()
        };

        let mut bg_translation: Option<String> = None;
        let translation = match item.get("translation") {
            Some(Value::String(s)) if !s.trim().is_empty() => {
                has_translations = true;
                Some(s.trim().to_owned())
            }
            Some(Value::Object(o)) => {
                bg_translation = o
                    .get("backgroundText")
                    .and_then(Value::as_str)
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(str::to_owned);
                o.get("text")
                    .and_then(Value::as_str)
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(|s| {
                        has_translations = true;
                        s.to_owned()
                    })
            }
            _ => None,
        };

        let mut transliteration = build_translit_words_from_syllabus(&fg_words, &fg_rom_texts);
        let mut bg_transliteration = build_translit_words_from_syllabus(&bg_words, &bg_rom_texts);

        if transliteration.is_empty()
            && let Some(tsyl) = item
                .get("transliteration")
                .and_then(|t| t.get("syllabus"))
                .and_then(Value::as_array)
            && tsyl.len() == fg_words.len()
            && !fg_words.is_empty()
        {
            let texts: Vec<Option<String>> = tsyl
                .iter()
                .map(|s| s.get("text").and_then(Value::as_str).map(str::to_owned))
                .collect();
            transliteration = build_translit_words_from_syllabus(&fg_words, &texts);
        }

        let transliteration_text = item
            .get("transliteration")
            .and_then(|t| t.as_str().or_else(|| t.get("text").and_then(Value::as_str)))
            .or_else(|| item.get("romanizedText").and_then(Value::as_str))
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_owned)
            .or_else(|| {
                if !transliteration.is_empty() {
                    let mut joined = String::new();
                    for w in &transliteration {
                        joined.push_str(&w.content);
                        if w.has_trailing_whitespace {
                            joined.push(' ');
                        }
                    }
                    let t = joined.trim().to_owned();
                    if t.is_empty() { None } else { Some(t) }
                } else {
                    None
                }
            });

        if transliteration_text.is_some() || !transliteration.is_empty() {
            has_transliterations = true;
        }

        let bg_transliteration_text = if !bg_transliteration.is_empty() {
            let mut joined = String::new();
            for w in &bg_transliteration {
                joined.push_str(&w.content);
                if w.has_trailing_whitespace {
                    joined.push(' ');
                }
            }
            let t = joined.trim().to_owned();
            if t.is_empty() { None } else { Some(t) }
        } else {
            None
        };

        let bg = if !bg_words.is_empty() {
            let bg_begin = bg_words
                .iter()
                .map(|w| w.begin_ms)
                .min()
                .unwrap_or(begin_ms);
            let bg_end = bg_words.iter().map(|w| w.end_ms).max().unwrap_or(end_ms);
            Some(BackgroundVocal {
                begin_ms: bg_begin,
                end_ms: bg_end,
                content: bg_text_parts.concat().trim().to_owned(),
                words: bg_words,
                translation: bg_translation,
                transliteration: std::mem::take(&mut bg_transliteration),
                transliteration_text: bg_transliteration_text,
                keep_parenthesis: false,
            })
        } else {
            None
        };

        let align_right = agent == "v2" || agent == "v4";

        lines.push(LyricLine {
            begin_ms,
            end_ms,
            key: format!("L{}", idx + 1),
            agent,
            align_right,
            part_type,
            content,
            words: fg_words,
            bg,
            translation,
            transliteration,
            transliteration_text,
        });
    }

    if has_any_syllabus && timing != LyricsTiming::Word {
        timing = LyricsTiming::Word;
    }

    finalize_parsed(
        ParsedLyrics {
            timing,
            lang,
            duration_ms: max_end_ms,
            songwriters,
            is_translation_automatically_created: None,
            is_transliteration_automatically_created: None,
            has_translations,
            has_transliterations,
            agents,
            agent_types,
            lyric_offset_ms: 0,
            leading_silence_ms: None,
            source_name,
            source_url,
            curator_name: None,
            curator_url: None,
            verses: Vec::new(),
            lines,
        },
        opts,
    )
}

pub fn parse_lrc_text(lrc: &str, opts: &ParseOptions) -> Option<ParsedLyrics> {
    static LRC_LINE_RE: std::sync::OnceLock<Regex> = std::sync::OnceLock::new();
    let re = LRC_LINE_RE.get_or_init(|| {
        Regex::new(r"^\[(\d{1,3}):(\d{2})\.(\d{2,3})\](.*)$").expect("valid LRC regex")
    });
    let mut raw_entries: Vec<(u64, String)> = Vec::new();

    for raw_line in lrc.lines() {
        let trimmed = raw_line.trim();
        let Some(caps) = re.captures(trimmed) else {
            continue;
        };
        let mins: u64 = caps[1].parse().ok()?;
        let secs: u64 = caps[2].parse().ok()?;
        let frac_str = &caps[3];
        let frac_ms: u64 = if frac_str.len() == 2 {
            frac_str.parse::<u64>().ok()? * 10
        } else {
            frac_str.parse::<u64>().ok()?
        };
        let begin_ms = mins * 60_000 + secs * 1_000 + frac_ms;
        let text = caps[4].trim().to_owned();
        raw_entries.push((begin_ms, text));
    }

    if raw_entries.is_empty() {
        return None;
    }

    let mut lines = Vec::new();
    for i in 0..raw_entries.len() {
        let (begin_ms, ref text) = raw_entries[i];
        if is_musical_filler(text) {
            continue;
        }
        let end_ms = if i + 1 < raw_entries.len() {
            raw_entries[i + 1].0.max(begin_ms + 100)
        } else {
            begin_ms + 5_000
        };
        let idx = lines.len() + 1;
        lines.push(LyricLine {
            begin_ms,
            end_ms,
            key: format!("L{idx}"),
            agent: String::new(),
            align_right: false,
            part_type: String::new(),
            content: text.clone(),
            words: Vec::new(),
            bg: None,
            translation: None,
            transliteration: Vec::new(),
            transliteration_text: None,
        });
    }

    let duration_ms = lines.last().map(|l| l.end_ms).unwrap_or(0);
    finalize_parsed(
        ParsedLyrics {
            timing: LyricsTiming::Line,
            duration_ms,
            lines,
            ..Default::default()
        },
        opts,
    )
}

pub fn parse_plain_text(text: &str, opts: &ParseOptions) -> Option<ParsedLyrics> {
    let mut lines = Vec::new();
    for raw_line in text.lines() {
        let t = raw_line.trim();
        if is_musical_filler(t) {
            continue;
        }
        let idx = lines.len() + 1;
        lines.push(LyricLine {
            begin_ms: 0,
            end_ms: 0,
            key: format!("L{idx}"),
            agent: String::new(),
            align_right: false,
            part_type: String::new(),
            content: t.to_owned(),
            words: Vec::new(),
            bg: None,
            translation: None,
            transliteration: Vec::new(),
            transliteration_text: None,
        });
    }

    finalize_parsed(
        ParsedLyrics {
            timing: LyricsTiming::None,
            lines,
            ..Default::default()
        },
        opts,
    )
}

pub fn parse_lrclib_json(json_str: &str, opts: &ParseOptions) -> Option<ParsedLyrics> {
    let root: Value = serde_json::from_str(json_str).ok()?;
    let track_id = root.get("id").and_then(Value::as_u64);

    let mut parsed = if let Some(synced) = root.get("syncedLyrics").and_then(Value::as_str) {
        parse_lrc_text(synced, opts)
    } else {
        None
    };

    if parsed.is_none()
        && let Some(plain) = root.get("plainLyrics").and_then(Value::as_str)
    {
        parsed = parse_plain_text(plain, opts);
    }

    let mut parsed = parsed?;
    parsed.source_name = Some("LRCLIB".to_owned());
    parsed.source_url = Some(match track_id {
        Some(id) => format!("https://lrclib.net/tracks/{id}"),
        None => "https://lrclib.net/".to_owned(),
    });
    Some(parsed)
}

pub fn parse_unison_json(
    json_str: &str,
    fallback_video_id: Option<&str>,
    opts: &ParseOptions,
) -> Option<ParsedLyrics> {
    let root: Value = serde_json::from_str(json_str).ok()?;
    if !root
        .get("success")
        .and_then(Value::as_bool)
        .unwrap_or(false)
    {
        return None;
    }
    let data = root.get("data")?;
    let raw_lyrics = data.get("lyrics").and_then(Value::as_str)?;
    let format = data
        .get("format")
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_ascii_lowercase();

    let mut parsed = match format.as_str() {
        "ttml" => parse_lyrics_with_options(raw_lyrics, opts).ok()?,
        "lrc" => parse_lrc_text(raw_lyrics, opts)?,
        _ => parse_plain_text(raw_lyrics, opts)?,
    };

    if parsed.lang.is_empty()
        && let Some(lang) = data.get("language").and_then(Value::as_str)
    {
        parsed.lang = lang.to_owned();
    }

    let video_id = data
        .get("videoId")
        .and_then(Value::as_str)
        .or(fallback_video_id);
    let unison_id = data.get("id").and_then(Value::as_str);

    let source_url = match (video_id, unison_id) {
        (Some(vid), Some(uid)) => {
            format!("https://unison.betterlyrics.org/song/{vid}?variantId={uid}")
        }
        (Some(vid), None) => format!("https://unison.betterlyrics.org/song/{vid}"),
        (None, Some(uid)) => format!("https://unison.betterlyrics.org/song/?variantId={uid}"),
        (None, None) => "https://unison.betterlyrics.org/".to_owned(),
    };

    let submitter = data.get("submitter");
    let curator_name = submitter
        .and_then(|s| {
            if let Some(name) = s.as_str() {
                Some(name.trim().to_owned())
            } else {
                s.get("displayName")
                    .or_else(|| s.get("name"))
                    .and_then(Value::as_str)
                    .map(|n| n.trim().to_owned())
            }
        })
        .filter(|s| !s.is_empty());

    let curator_url = submitter
        .and_then(|s| s.get("keyId").and_then(Value::as_str))
        .filter(|k| !k.is_empty())
        .map(|k| format!("https://unison.betterlyrics.org/curator/{k}"));

    parsed.source_name = Some("Unison".to_owned());
    parsed.source_url = Some(source_url);
    parsed.curator_name = curator_name;
    parsed.curator_url = curator_url;

    Some(parsed)
}

pub fn score_lyrics(parsed: &ParsedLyrics) -> u32 {
    if parsed.lines.is_empty() {
        return 0;
    }

    let has_syllables = parsed.lines.iter().any(|l| !l.words.is_empty());
    let base: u32 = if parsed.timing == LyricsTiming::Word || has_syllables {
        3000
    } else if parsed.timing == LyricsTiming::Line {
        2000
    } else {
        1000
    };

    let mut rich: u32 = 0;
    if !parsed.agent_types.is_empty() {
        rich += 100 + (parsed.agent_types.len().min(5) as u32) * 10;
    } else if parsed.lines.iter().any(|l| !l.agent.is_empty()) {
        rich += 60;
    }

    if parsed.verses.iter().any(|v| !v.part_type.trim().is_empty()) {
        rich += 80;
    } else if parsed.lines.iter().any(|l| !l.part_type.is_empty()) {
        rich += 40;
    }
    if parsed.lines.iter().any(|l| l.bg.is_some()) {
        rich += 40;
    }
    if parsed.has_transliterations
        || parsed
            .lines
            .iter()
            .any(|l| l.transliteration_text.is_some() || !l.transliteration.is_empty())
    {
        rich += 30;
    }
    if parsed.has_translations || parsed.lines.iter().any(|l| l.translation.is_some()) {
        rich += 20;
    }
    if !parsed.songwriters.is_empty() {
        rich += 10;
    }

    base + rich
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_kpoe_word_synced_payload() {
        let json = r#"{
            "type": "Word",
            "metadata": {
                "source": "Apple Music",
                "songWriters": ["Max Martin", "The Weeknd"],
                "agents": { "v1": { "type": "person" } },
                "language": "en"
            },
            "lyrics": [
                {
                    "time": 1000,
                    "duration": 2000,
                    "text": "Hello world",
                    "element": { "singer": "v1", "songPart": "Verse" },
                    "syllabus": [
                        { "time": 1000, "duration": 900, "text": "Hello ", "isBackground": false },
                        { "time": 2000, "duration": 1000, "text": "world", "isBackground": false }
                    ],
                    "translation": "Hola mundo"
                }
            ]
        }"#;
        let parsed = parse_kpoe_json(json, &ParseOptions::default()).unwrap();
        assert_eq!(parsed.timing, LyricsTiming::Word);
        assert_eq!(parsed.songwriters, vec!["Max Martin", "The Weeknd"]);
        assert_eq!(parsed.source_name.as_deref(), Some("Apple Music"));
        assert_eq!(parsed.lines.len(), 1);
        assert_eq!(parsed.lines[0].words.len(), 2);
        assert_eq!(parsed.lines[0].words[0].content, "Hello");
        assert!(parsed.lines[0].words[0].has_trailing_whitespace);
        assert_eq!(parsed.lines[0].translation.as_deref(), Some("Hola mundo"));
        assert!(score_lyrics(&parsed) >= 3100);
    }

    #[test]
    fn parses_lrclib_synced_and_plain() {
        let json = r#"{
            "id": 42,
            "syncedLyrics": "[00:10.50] First line\n[00:15.000] Second line\n[00:18.00] ♪"
        }"#;
        let parsed = parse_lrclib_json(json, &ParseOptions::default()).unwrap();
        assert_eq!(parsed.timing, LyricsTiming::Line);
        assert_eq!(parsed.lines.len(), 2);
        assert_eq!(parsed.lines[0].begin_ms, 10_500);
        assert_eq!(parsed.lines[0].end_ms, 15_000);
        assert_eq!(parsed.source_name.as_deref(), Some("LRCLIB"));
        assert_eq!(
            parsed.source_url.as_deref(),
            Some("https://lrclib.net/tracks/42")
        );
    }

    #[test]
    fn parses_unison_lrc_with_submitter() {
        let json = r#"{
            "success": true,
            "data": {
                "id": "u1",
                "format": "lrc",
                "syncType": "linesync",
                "lyrics": "[00:05.00] Line one\n[00:10.00] Line two",
                "submitter": { "displayName": "Ibra", "keyId": "k99" }
            }
        }"#;
        let parsed = parse_unison_json(json, Some("vid123"), &ParseOptions::default()).unwrap();
        assert_eq!(parsed.timing, LyricsTiming::Line);
        assert_eq!(parsed.source_name.as_deref(), Some("Unison"));
        assert_eq!(parsed.curator_name.as_deref(), Some("Ibra"));
        assert_eq!(
            parsed.curator_url.as_deref(),
            Some("https://unison.betterlyrics.org/curator/k99")
        );
    }
}
