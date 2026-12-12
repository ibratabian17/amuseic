use std::collections::{HashMap, HashSet};

use serde::{Deserialize, Serialize};

use super::model::RawLyricLine;
use super::text_utils::RawSyllable;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
#[serde(rename_all = "lowercase")]
pub enum DisplayMode {
    #[default]
    None,
    Translate,
    Romanize,
    Both,
}

impl DisplayMode {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::None => "none",
            Self::Translate => "translate",
            Self::Romanize => "romanize",
            Self::Both => "both",
        }
    }

    pub fn from_str_lossy(s: &str) -> Self {
        match s {
            "translate" => Self::Translate,
            "romanize" => Self::Romanize,
            "both" => Self::Both,
            _ => Self::None,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default, Serialize, Deserialize)]
pub enum LyricsType {
    None,
    Line,
    #[default]
    Word,
}

impl LyricsType {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::None => "None",
            Self::Line => "Line",
            Self::Word => "Word",
        }
    }
}

pub const KNOWN_LYRICS_SOURCES: [&str; 18] = [
    "lyrics+",
    "lyricsplus",
    "apple",
    "apple music",
    "qq",
    "unison",
    "lrclib",
    "lrcred",
    "lrc.red",
    "lrc-red",
    "binilyrics",
    "subtitles",
    "youtube captions",
    "youtube subtitles",
    "local",
    "local lyrics",
    "kpoe",
    "customkpoe",
];

pub fn get_primary_language_code(code: &str) -> String {
    let trimmed = code.trim();
    if trimmed.is_empty() {
        return String::new();
    }
    trimmed.split(['-', '_']).next().unwrap_or("").to_string()
}

pub fn get_language_script(tag: &str) -> String {
    let lower = tag.to_lowercase().replace('_', "-");
    if lower.contains("hant") || lower == "zh-tw" || lower == "zh-hk" || lower == "zh-mo" {
        return "Hant".to_string();
    }
    if lower.contains("hans") || lower == "zh-cn" || lower == "zh-sg" {
        return "Hans".to_string();
    }
    let parts: Vec<&str> = lower.split('-').collect();
    if parts.len() > 1 && parts[1].len() == 4 {
        let mut chars = parts[1].chars();
        if let Some(first) = chars.next() {
            return format!("{}{}", first.to_uppercase(), chars.as_str().to_lowercase());
        }
    }
    String::new()
}

pub fn find_fallback_language(
    available_languages: &[String],
    requested_languages: &[String],
) -> Option<String> {
    if available_languages.is_empty() || requested_languages.is_empty() {
        return None;
    }

    for req in requested_languages {
        let req_trimmed = req.trim();
        if req_trimmed.is_empty() {
            continue;
        }

        if let Some(found) = available_languages
            .iter()
            .find(|c| c.as_str() == req_trimmed)
        {
            return Some(found.clone());
        }

        let req_lower = req_trimmed.to_lowercase();
        if let Some(found) = available_languages
            .iter()
            .find(|c| c.to_lowercase() == req_lower)
        {
            return Some(found.clone());
        }

        let req_script = get_language_script(req_trimmed);
        let primary_req = get_primary_language_code(req_trimmed).to_lowercase();

        if !req_script.is_empty() && !primary_req.is_empty() {
            for candidate in available_languages {
                if get_primary_language_code(candidate).to_lowercase() == primary_req {
                    let cand_script = get_language_script(candidate);
                    if !cand_script.is_empty() && cand_script == req_script {
                        return Some(candidate.clone());
                    }
                }
            }
        }

        if !primary_req.is_empty() {
            for candidate in available_languages {
                if get_primary_language_code(candidate).to_lowercase() == primary_req {
                    let cand_script = get_language_script(candidate);
                    if req_script.is_empty() || cand_script.is_empty() || req_script == cand_script
                    {
                        return Some(candidate.clone());
                    }
                }
            }
        }
    }

    None
}

pub fn determine_final_display_mode(
    intended_mode: DisplayMode,
    has_translation: bool,
    has_romanization: bool,
) -> DisplayMode {
    if intended_mode == DisplayMode::Both {
        if has_translation && has_romanization {
            return DisplayMode::Both;
        }
        if has_translation {
            return DisplayMode::Translate;
        }
        if has_romanization {
            return DisplayMode::Romanize;
        }
    }
    if intended_mode == DisplayMode::Translate && has_translation {
        return DisplayMode::Translate;
    }
    if intended_mode == DisplayMode::Romanize && has_romanization {
        return DisplayMode::Romanize;
    }
    DisplayMode::None
}

pub fn normalize_lyrics_type(raw_type: &str) -> LyricsType {
    match raw_type {
        "None" => LyricsType::None,
        "Line" => LyricsType::Line,
        _ => LyricsType::Word,
    }
}

pub fn convert_word_lyrics_to_line(
    lyrics_type: LyricsType,
    lines: &[RawLyricLine],
) -> (LyricsType, Vec<RawLyricLine>) {
    if lyrics_type != LyricsType::Word {
        return (lyrics_type, lines.to_vec());
    }
    let converted = lines
        .iter()
        .map(|l| {
            let mut c = l.clone();
            c.syllabus.clear();
            c.translit_syllabus.clear();
            c
        })
        .collect();
    (LyricsType::Line, converted)
}

#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TranslationLineOverlay {
    pub translated_text: Option<String>,
    pub translated_background_text: Option<String>,
}

#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RomanizationLineOverlay {
    pub text: Option<String>,
    pub romanized_text: Option<String>,
    #[serde(default)]
    pub chunk: Vec<String>,
}

pub fn combine_lyrics_data(
    lyrics_type: LyricsType,
    base_lines: &[RawLyricLine],
    translation: Option<&[TranslationLineOverlay]>,
    romanization: Option<&[RomanizationLineOverlay]>,
) -> Vec<RawLyricLine> {
    if translation.is_none() && romanization.is_none() {
        return base_lines.to_vec();
    }
    let is_word_lyrics = lyrics_type == LyricsType::Word;

    base_lines
        .iter()
        .enumerate()
        .map(|(index, line)| {
            let tr = translation.and_then(|t| t.get(index));
            let rom = romanization.and_then(|r| r.get(index));
            if tr.is_none() && rom.is_none() {
                return line.clone();
            }

            let mut merged = line.clone();

            if let Some(t) = tr {
                if let Some(ref tt) = t.translated_text
                    && !tt.is_empty()
                {
                    merged.translated_text = Some(tt.clone());
                }
                if let Some(ref bgt) = t.translated_background_text
                    && !bgt.is_empty()
                {
                    merged.bg_translated_text = Some(bgt.clone());
                }
            }

            if let Some(r) = rom {
                let has_word_synced_rom =
                    is_word_lyrics && !r.chunk.is_empty() && !merged.syllabus.is_empty();
                if has_word_synced_rom {
                    for (syl_idx, syl) in merged.syllabus.iter_mut().enumerate() {
                        let rom_syl = r
                            .chunk
                            .get(syl_idx)
                            .filter(|s| !s.is_empty())
                            .cloned()
                            .unwrap_or_else(|| syl.text.clone());
                        syl.romanized_text = Some(rom_syl);
                    }
                }
                let line_rom = r
                    .text
                    .as_deref()
                    .filter(|s| !s.is_empty())
                    .or_else(|| r.romanized_text.as_deref().filter(|s| !s.is_empty()));
                if let Some(lr) = line_rom {
                    merged.romanized_text = Some(lr.to_string());
                }
            }

            merged
        })
        .collect()
}

#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EmbeddedTextEntry {
    pub text: String,
    #[serde(default)]
    pub background_text: Option<String>,
    #[serde(default)]
    pub syllabus: Vec<RawSyllable>,
}

pub fn resolve_embedded_translations(
    base_lines: &[RawLyricLine],
    translations_by_lang: &HashMap<String, Vec<Option<EmbeddedTextEntry>>>,
    requested_languages: &[String],
) -> Option<Vec<TranslationLineOverlay>> {
    let available: Vec<String> = translations_by_lang.keys().cloned().collect();
    let matched_lang = find_fallback_language(&available, requested_languages)?;
    let entries = translations_by_lang.get(&matched_lang)?;

    let mut has_any = false;
    let overlays: Vec<TranslationLineOverlay> = base_lines
        .iter()
        .enumerate()
        .map(|(i, line)| {
            let Some(Some(entry)) = entries.get(i) else {
                return TranslationLineOverlay {
                    translated_text: Some(line.text.clone()),
                    translated_background_text: None,
                };
            };
            if entry.text.is_empty() {
                return TranslationLineOverlay {
                    translated_text: Some(line.text.clone()),
                    translated_background_text: None,
                };
            }
            has_any = true;
            let mut combined = entry.text.clone();
            if let Some(ref bg) = entry.background_text
                && !bg.is_empty()
                && !combined.contains(bg.as_str())
            {
                combined = format!("{combined} ({bg})");
            }
            TranslationLineOverlay {
                translated_text: Some(combined),
                translated_background_text: entry.background_text.clone(),
            }
        })
        .collect();

    if has_any { Some(overlays) } else { None }
}

pub fn resolve_embedded_transliterations(
    base_lines: &[RawLyricLine],
    pronunciations_by_lang: &HashMap<String, Vec<Option<EmbeddedTextEntry>>>,
    requested_languages: &[String],
) -> Option<Vec<RomanizationLineOverlay>> {
    let mut available: Vec<String> = pronunciations_by_lang.keys().cloned().collect();
    available.sort();
    let matched_lang = if !available.is_empty() {
        find_fallback_language(&available, requested_languages)
            .or_else(|| available.first().cloned())
    } else {
        None
    };

    let has_any_pron = matched_lang.is_some()
        || base_lines
            .iter()
            .any(|l| l.romanized_text.as_deref().is_some_and(|r| !r.is_empty()));
    if !has_any_pron {
        return None;
    }

    let entries = matched_lang
        .as_deref()
        .and_then(|l| pronunciations_by_lang.get(l));

    let mut has_any = false;
    let overlays: Vec<RomanizationLineOverlay> = base_lines
        .iter()
        .enumerate()
        .map(|(i, line)| {
            let entry = entries.and_then(|e| e.get(i)).and_then(|o| o.as_ref());
            let rom_text = entry
                .filter(|e| !e.text.is_empty())
                .map(|e| e.text.clone())
                .or_else(|| line.romanized_text.clone().filter(|r| !r.is_empty()))
                .unwrap_or_else(|| line.text.clone());

            if entry.is_some_and(|e| !e.text.is_empty())
                || line
                    .romanized_text
                    .as_deref()
                    .is_some_and(|r| !r.is_empty())
            {
                has_any = true;
            }

            let chunk = if let Some(e) = entry.filter(|e| !e.syllabus.is_empty()) {
                e.syllabus.iter().map(|s| s.text.clone()).collect()
            } else if line
                .syllabus
                .iter()
                .any(|s| s.romanized_text.as_deref().is_some_and(|r| !r.is_empty()))
            {
                line.syllabus
                    .iter()
                    .map(|s| {
                        s.romanized_text
                            .as_deref()
                            .filter(|r| !r.is_empty())
                            .unwrap_or(s.text.as_str())
                            .to_string()
                    })
                    .collect()
            } else {
                Vec::new()
            };

            RomanizationLineOverlay {
                text: Some(rom_text.clone()),
                romanized_text: Some(rom_text),
                chunk,
            }
        })
        .collect();

    if has_any { Some(overlays) } else { None }
}

pub fn detect_lyrics_provider_from_source(source: &str) -> &'static str {
    if source.is_empty() {
        return "";
    }
    let s = source.to_lowercase();
    if s.contains("lrcred") || s.contains("lrc-red") || s.contains("lrc.red") || s.contains("bini")
    {
        return "lrcred";
    }
    if s.contains("unison") {
        return "unison";
    }
    if s.contains("lrclib") {
        return "lrclib";
    }
    if s.contains("local") {
        return "local";
    }
    if s.contains("subtitles") || s.contains("captions") {
        return "subtitles";
    }
    if s.contains("lyricfind") || s.contains("youtube music") || s.contains("ytmusic") {
        return "ytmusic";
    }
    if s.contains("apple")
        || s.contains("lyricsplus")
        || s.contains("qq")
        || s.contains("kpoe")
        || s.contains("lyrics+")
    {
        return "kpoe";
    }
    ""
}

pub fn is_valid_lyrics_source(
    source: &str,
    lyrics_source_order: &str,
    lyrics_provider_order: &str,
    lyrics_provider: Option<&str>,
) -> bool {
    let s = source.trim().to_lowercase();
    if s.is_empty()
        || matches!(
            s.as_str(),
            "unknown" | "undefined" | "null" | "none" | "youtube music" | "ytmusic"
        )
    {
        return false;
    }

    let mut valid: HashSet<String> = KNOWN_LYRICS_SOURCES.iter().map(|x| x.to_string()).collect();
    valid.insert("lyricfind".to_string());
    for part in lyrics_source_order.to_lowercase().split(',') {
        let t = part.trim();
        if !t.is_empty() {
            valid.insert(t.to_string());
        }
    }
    for part in lyrics_provider_order.to_lowercase().split(',') {
        let t = part.trim();
        if !t.is_empty() {
            valid.insert(t.to_string());
        }
    }

    if valid
        .iter()
        .any(|known| s.contains(known.as_str()) || known.contains(s.as_str()))
    {
        return true;
    }

    if lyrics_provider == Some("ytmusic") {
        return true;
    }
    false
}

pub fn get_provider_display_name(
    provider: &str,
    metadata_source: Option<&str>,
    yt_music_fallback: Option<&str>,
) -> String {
    match provider {
        "lrcred" | "binilyrics" => "lrc.red".to_string(),
        "kpoe" => "Lyrics+".to_string(),
        "customKpoe" => "Custom Lyrics+".to_string(),
        "unison" => "Unison".to_string(),
        "lrclib" => "LRCLib".to_string(),
        "ytmusic" => metadata_source
            .or(yt_music_fallback)
            .unwrap_or("Lyrics")
            .to_string(),
        "local" => "Local Lyrics".to_string(),
        "subtitles" => "YouTube Subtitles".to_string(),
        "" => "Unknown".to_string(),
        other => {
            let mut chars = other.chars();
            match chars.next() {
                Some(first) => format!("{}{}", first.to_uppercase(), chars.as_str()),
                None => "Unknown".to_string(),
            }
        }
    }
}
