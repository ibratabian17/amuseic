use super::mapping::{artwork_from_value, attr_str};
use crate::client::{AmpClient, ApiError};
use crate::query::AmpQuery;
use amuseic_core::resource_map::ResourceMapper;
use serde_json::Value;

#[derive(Debug, Clone, Default, serde::Serialize, serde::Deserialize)]
pub struct SongLyricsPayload {
    pub song_id: String,
    pub ttml: String,
    pub is_syllable_synced: bool,
}

#[derive(Debug, Clone, Default, serde::Serialize, serde::Deserialize)]
pub struct LyricsSnippetPayload {
    pub song_id: String,
    pub song_name: String,
    pub artist_name: String,
    pub album_name: String,
    pub artwork_url: String,
    pub share_url: String,
    pub snippet_lines: Vec<String>,
    pub start_ms: u64,
    pub end_ms: u64,
}

fn extract_xml_section<'a>(xml: &'a str, tag: &str) -> Option<&'a str> {
    let bytes = xml.as_bytes();
    let mut offset = 0usize;
    while let Some(rel) = xml[offset..].find('<') {
        let start = offset + rel;
        let rest = &xml[start + 1..];
        if rest.starts_with('/') || rest.starts_with('?') || rest.starts_with('!') {
            offset = start + 1;
            continue;
        }
        let name_end = rest
            .find(|c: char| c.is_ascii_whitespace() || c == '>' || c == '/')
            .unwrap_or(rest.len());
        let full_name = &rest[..name_end];
        let local_name = full_name.rsplit(':').next().unwrap_or(full_name);
        if local_name == tag {
            let close = format!("</{full_name}>");
            if let Some(close_rel) = xml[start..].find(&close) {
                return Some(&xml[start..start + close_rel + close.len()]);
            }
        }
        offset = (start + 1 + name_end).min(bytes.len());
    }
    None
}

fn has_xml_section(xml: &str, tag: &str) -> bool {
    extract_xml_section(xml, tag).is_some()
}

fn has_body_element(xml: &str) -> bool {
    let mut offset = 0usize;
    while let Some(rel) = xml[offset..].find('<') {
        let start = offset + rel;
        let rest = &xml[start + 1..];
        if rest.starts_with('/') || rest.starts_with('?') || rest.starts_with('!') {
            offset = start + 1;
            continue;
        }
        let name_end = rest
            .find(|c: char| c.is_ascii_whitespace() || c == '>' || c == '/')
            .unwrap_or(rest.len());
        let full_name = &rest[..name_end];
        let local_name = full_name.rsplit(':').next().unwrap_or(full_name);
        if local_name == "body" {
            return true;
        }
        offset = start + 1 + name_end;
    }
    false
}

fn insert_itunes_metadata_section(best: &mut String, block: &str) {
    if let Some(ins) = best.find("</iTunesMetadata>") {
        best.insert_str(ins, block);
    } else if let Some(ins) = best.find("</metadata>") {
        best.insert_str(ins, &format!("<iTunesMetadata>{block}</iTunesMetadata>"));
    } else if let Some(ins) = best.find("</head>") {
        best.insert_str(
            ins,
            &format!("<metadata><iTunesMetadata>{block}</iTunesMetadata></metadata>"),
        );
    }
}

fn pick_localized_ttml(attrs: &Value, lang: &str) -> Option<String> {
    let norm = lang.trim().to_ascii_lowercase();
    let base_lang = norm.split(['-', '_']).next().unwrap_or(&norm);

    let score_ttml = |xml: &str, key_lang: Option<&str>| -> i32 {
        if !xml.contains("<tt") {
            return -100;
        }
        let mut s = 0i32;
        if has_body_element(xml) {
            s += 100;
        }
        if has_xml_section(xml, "transliterations") {
            s += 8;
        }
        if xml.contains("Latn") || xml.contains("latn") {
            s += 2;
        }
        if has_xml_section(xml, "translations") {
            s += 4;
        }
        if let Some(kl) = key_lang {
            let kl_low = kl.to_ascii_lowercase();
            if kl_low == norm {
                s += 3;
            } else if kl_low.starts_with(base_lang) {
                s += 2;
            } else if kl_low.starts_with("en") {
                s += 1;
            }
        }
        s
    };

    let mut candidates: Vec<(i32, String)> = Vec::new();
    if let Some(b) = attrs
        .get("ttml")
        .and_then(Value::as_str)
        .map(str::trim)
        .filter(|s| !s.is_empty())
    {
        candidates.push((score_ttml(b, None), b.to_owned()));
    }

    match attrs.get("ttmlLocalizations") {
        Some(Value::String(s)) if !s.trim().is_empty() => {
            let trimmed = s.trim();
            candidates.push((score_ttml(trimmed, Some(&norm)), trimmed.to_owned()));
        }
        Some(Value::Object(map)) => {
            for (k, v) in map {
                if let Some(s) = v.as_str().map(str::trim).filter(|s| !s.is_empty()) {
                    candidates.push((score_ttml(s, Some(k)), s.to_owned()));
                }
            }
        }
        _ => {}
    }

    if candidates.is_empty() {
        return None;
    }

    candidates.sort_by_key(|c| std::cmp::Reverse(c.0));
    let mut best = candidates[0].1.clone();

    if !has_xml_section(&best, "transliterations") {
        let block = candidates
            .iter()
            .skip(1)
            .filter_map(|(_, xml)| extract_xml_section(xml, "transliterations"))
            .find(|b| b.contains("Latn") || b.contains("latn"))
            .or_else(|| {
                candidates
                    .iter()
                    .skip(1)
                    .find_map(|(_, xml)| extract_xml_section(xml, "transliterations"))
            });
        if let Some(block) = block {
            insert_itunes_metadata_section(&mut best, block);
        }
    } else if !(best.contains("Latn") || best.contains("latn"))
        && let Some(latn_block) = candidates
            .iter()
            .skip(1)
            .filter_map(|(_, xml)| extract_xml_section(xml, "transliterations"))
            .find(|b| b.contains("Latn") || b.contains("latn"))
        && let Some(existing) = extract_xml_section(&best, "transliterations").map(str::to_owned)
    {
        best = best.replacen(&existing, latn_block, 1);
    }

    if !has_xml_section(&best, "translations")
        && let Some(block) = candidates
            .iter()
            .skip(1)
            .find_map(|(_, xml)| extract_xml_section(xml, "translations"))
    {
        insert_itunes_metadata_section(&mut best, block);
    }

    Some(best)
}

pub(super) fn extract_ttml_from_lyrics_response(body: &Value, lang: &str) -> Option<String> {
    if let Some(attrs) = body.pointer("/data/0/attributes")
        && let Some(t) = pick_localized_ttml(attrs, lang)
    {
        return Some(t);
    }
    let mapper = ResourceMapper::from_response(body);
    for rtype in ["syllable-lyrics", "lyrics"] {
        for v in mapper.resources_for_type(rtype) {
            if let Some(attrs) = v.get("attributes")
                && let Some(t) = pick_localized_ttml(attrs, lang)
            {
                return Some(t);
            }
        }
    }
    None
}

fn derive_lyrics_script_param(lang: &str) -> String {
    let trimmed = lang.trim();
    if trimmed.is_empty() {
        return "en-Latn".to_owned();
    }
    let parts: Vec<&str> = trimmed
        .split(['-', '_'])
        .filter(|p| !p.is_empty())
        .collect();
    let base = parts.first().copied().unwrap_or("en").to_ascii_lowercase();
    if let Some(&sc) = parts.get(1)
        && sc.len() == 4
        && sc.chars().all(|c| c.is_ascii_alphabetic())
    {
        let mut chars = sc.chars();
        let cap = chars.next().unwrap().to_ascii_uppercase().to_string()
            + &chars.as_str().to_ascii_lowercase();
        return format!("{base}-{cap}");
    }
    let script = match base.as_str() {
        "ja" => "Jpan",
        "ko" => "Kore",
        "zh" => {
            if parts.iter().any(|p| {
                p.eq_ignore_ascii_case("tw")
                    || p.eq_ignore_ascii_case("hk")
                    || p.eq_ignore_ascii_case("mo")
            }) {
                "Hant"
            } else {
                "Hans"
            }
        }
        "ru" | "uk" | "bg" | "sr" | "be" | "kk" | "mn" => "Cyrl",
        "ar" | "fa" | "ur" => "Arab",
        "he" | "iw" => "Hebr",
        "el" => "Grek",
        "th" => "Thai",
        "hi" | "mr" | "ne" => "Deva",
        "bn" => "Beng",
        "ta" => "Taml",
        "te" => "Telu",
        "kn" => "Knda",
        "ml" => "Mlym",
        "gu" => "Gujr",
        "pa" => "Guru",
        _ => "Latn",
    };
    if script == "Latn" {
        "en-Latn".to_owned()
    } else {
        format!("{base}-{script}")
    }
}

pub async fn fetch_song_lyrics(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    song_id: &str,
) -> Result<SongLyricsPayload, ApiError> {
    let mut catalog_id = song_id.trim().to_owned();
    if catalog_id.starts_with("i.") {
        let q = AmpQuery::new(lang).param("include", "catalog");
        if let Ok(lib_body) = client
            .get_json(&format!("/v1/me/library/songs/{catalog_id}"), &q)
            .await
            && let Some(cid) = lib_body
                .pointer("/data/0/relationships/catalog/data/0/id")
                .and_then(Value::as_str)
                .map(str::to_owned)
                .or_else(|| {
                    ResourceMapper::from_response(&lib_body)
                        .resources_for_type("songs")
                        .first()
                        .and_then(|s| s.get("id").and_then(Value::as_str))
                        .map(str::to_owned)
                })
        {
            catalog_id = cid;
        }
    }

    let script_param = derive_lyrics_script_param(lang);
    let q = AmpQuery::new(lang)
        .without_format_map()
        .without_art_url()
        .param("l[lyrics]", lang)
        .param("l[script]", &script_param)
        .add_to_set("extend", &["ttmlLocalizations"]);
    if let Ok(syl) = client
        .get_json(
            &format!("/v1/catalog/{sf}/songs/{catalog_id}/syllable-lyrics"),
            &q,
        )
        .await
        && let Some(ttml) = extract_ttml_from_lyrics_response(&syl, lang)
    {
        return Ok(SongLyricsPayload {
            song_id: catalog_id,
            ttml,
            is_syllable_synced: true,
        });
    }

    let lyr = client
        .get_json(&format!("/v1/catalog/{sf}/songs/{catalog_id}/lyrics"), &q)
        .await?;
    let ttml = extract_ttml_from_lyrics_response(&lyr, lang).ok_or_else(|| {
        ApiError::EmptyBody(format!("/v1/catalog/{sf}/songs/{catalog_id}/lyrics"))
    })?;
    Ok(SongLyricsPayload {
        song_id: catalog_id,
        ttml,
        is_syllable_synced: false,
    })
}

pub(super) fn parse_lyrics_snippet_response(
    body: &Value,
    song_id: &str,
    start_ms: u64,
    end_ms: u64,
) -> LyricsSnippetPayload {
    let album = body.pointer("/results/album").unwrap_or(&Value::Null);
    let song = body.pointer("/data/0").unwrap_or(&Value::Null);
    let primary = if !song.is_null() { song } else { album };
    let song_name = attr_str(primary, "name");
    let artist_name = attr_str(primary, "artistName");
    let album_name = if !album.is_null() {
        attr_str(album, "name")
    } else {
        attr_str(song, "albumName")
    };
    let raw_album_url = attr_str(album, "url");
    let share_url = if !raw_album_url.is_empty() {
        let sep = if raw_album_url.contains('?') {
            '&'
        } else {
            '?'
        };
        format!("{raw_album_url}{sep}i={song_id}")
    } else {
        attr_str(song, "url")
    };
    let artwork_url = if !album.is_null() {
        artwork_from_value(album, 300)
    } else {
        artwork_from_value(song, 300)
    };
    let snippet_lines = match body.pointer("/results/text") {
        Some(Value::String(s)) => s.lines().map(str::to_owned).collect(),
        Some(Value::Array(arr)) => arr
            .iter()
            .filter_map(|v| {
                v.as_str()
                    .or_else(|| v.get("text").and_then(Value::as_str))
                    .map(str::to_owned)
            })
            .collect(),
        _ => body
            .pointer("/meta/snippet/lines")
            .or_else(|| song.pointer("/attributes/snippet/lines"))
            .and_then(Value::as_array)
            .map(|arr| {
                arr.iter()
                    .filter_map(|v| {
                        v.as_str()
                            .or_else(|| v.get("text").and_then(Value::as_str))
                            .map(str::to_owned)
                    })
                    .collect()
            })
            .unwrap_or_default(),
    };
    LyricsSnippetPayload {
        song_id: song_id.to_owned(),
        song_name,
        artist_name,
        album_name,
        artwork_url,
        share_url,
        snippet_lines,
        start_ms,
        end_ms,
    }
}

pub async fn fetch_lyrics_snippet(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    song_id: &str,
    ts_ms: u64,
    te_ms: u64,
    tk: &str,
) -> Result<LyricsSnippetPayload, ApiError> {
    let q = AmpQuery::new(lang)
        .without_format_map()
        .without_language()
        .without_art_url()
        .param("l", lang)
        .param("ts", ts_ms.to_string())
        .param("te", te_ms.to_string())
        .param("tk", tk)
        .param("platform", "web")
        .param("omit[resource]", "autos")
        .add_to_set("with", &["album"]);

    let body = client
        .get_json(&format!("/v1/lyrics/{sf}/snippet/songs/{song_id}"), &q)
        .await?;
    Ok(parse_lyrics_snippet_response(&body, song_id, ts_ms, te_ms))
}
