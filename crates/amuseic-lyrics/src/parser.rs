use crate::timestamp::parse_apple_timestamp_ms;
use roxmltree::{Document, Node};
use serde::{Deserialize, Serialize};
use std::collections::HashMap;
use thiserror::Error;

#[derive(Debug, Error)]
pub enum LyricsParseError {
    #[error("TTML XML parse error: {0}")]
    Xml(#[from] roxmltree::Error),
    #[error("TTML missing root <tt> element")]
    MissingRoot,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize, Default)]
#[serde(rename_all = "lowercase")]
pub enum LyricsTiming {
    Word,
    Line,
    #[default]
    None,
}

impl LyricsTiming {
    pub fn as_display_type(self) -> &'static str {
        match self {
            Self::Word => "Syllable",
            Self::Line => "Line",
            Self::None => "Static",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct LyricWord {
    pub begin_ms: u64,
    pub end_ms: u64,
    pub part_type: String,
    pub content: String,
    pub has_trailing_whitespace: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct BackgroundVocal {
    pub begin_ms: u64,
    pub end_ms: u64,
    pub content: String,
    pub words: Vec<LyricWord>,
    pub translation: Option<String>,
    pub transliteration: Vec<LyricWord>,
    pub transliteration_text: Option<String>,
    #[serde(default)]
    pub keep_parenthesis: bool,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct LyricLine {
    pub begin_ms: u64,
    pub end_ms: u64,
    pub key: String,
    pub agent: String,
    pub align_right: bool,
    pub part_type: String,
    pub content: String,
    pub words: Vec<LyricWord>,
    pub bg: Option<BackgroundVocal>,
    pub translation: Option<String>,
    pub transliteration: Vec<LyricWord>,
    pub transliteration_text: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct LyricVerse {
    pub begin_ms: u64,
    pub end_ms: u64,
    pub part_type: String,
    pub lines: Vec<LyricLine>,
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize, Default)]
pub struct ParsedLyrics {
    pub timing: LyricsTiming,
    pub lang: String,
    pub duration_ms: u64,
    pub songwriters: Vec<String>,
    pub is_translation_automatically_created: Option<bool>,
    pub is_transliteration_automatically_created: Option<bool>,
    pub has_translations: bool,
    pub has_transliterations: bool,
    pub agents: Vec<String>,
    #[serde(default)]
    pub agent_types: HashMap<String, String>,
    #[serde(default)]
    pub lyric_offset_ms: i64,
    #[serde(default)]
    pub leading_silence_ms: Option<i64>,
    #[serde(default)]
    pub source_name: Option<String>,
    #[serde(default)]
    pub source_url: Option<String>,
    #[serde(default)]
    pub curator_name: Option<String>,
    #[serde(default)]
    pub curator_url: Option<String>,
    pub verses: Vec<LyricVerse>,
    pub lines: Vec<LyricLine>,
}

#[inline]
fn is_elem(n: Node<'_, '_>) -> bool {
    n.is_element()
}

#[inline]
fn is_text(n: Node<'_, '_>) -> bool {
    n.is_text()
}

#[inline]
fn tag_eq(n: Node<'_, '_>, tag: &str) -> bool {
    is_elem(n) && n.tag_name().name().eq_ignore_ascii_case(tag)
}

fn attr_local<'a>(n: Node<'a, 'a>, local: &str) -> Option<&'a str> {
    n.attributes()
        .find(|a| a.name().eq_ignore_ascii_case(local))
        .map(|a| a.value())
}

fn attr_nonempty<'a>(n: Node<'a, 'a>, local: &str) -> Option<&'a str> {
    attr_local(n, local).filter(|v| !v.trim().is_empty())
}

fn find_path<'a>(mut node: Node<'a, 'a>, path: &[&str]) -> Option<Node<'a, 'a>> {
    for &seg in path {
        node = node.children().find(|c| tag_eq(*c, seg))?;
    }
    Some(node)
}

fn child_elements<'a>(parent: Node<'a, 'a>, tag: &str) -> Vec<Node<'a, 'a>> {
    parent.children().filter(|c| tag_eq(*c, tag)).collect()
}

fn text_content(node: Node<'_, '_>, skip_bg: bool) -> String {
    if is_text(node) {
        return node.text().unwrap_or("").to_owned();
    }
    if !is_elem(node) {
        return String::new();
    }
    let mut out = String::new();
    for child in node.children() {
        if is_text(child) {
            out.push_str(child.text().unwrap_or(""));
        } else if is_elem(child) {
            if skip_bg && tag_eq(child, "span") && attr_local(child, "role") == Some("x-bg") {
                continue;
            }
            out.push_str(&text_content(child, skip_bg));
        }
    }
    out
}

fn collapse_ws(s: &str) -> String {
    s.split_whitespace().collect::<Vec<_>>().join(" ")
}

fn parse_ts_ms(raw: Option<&str>) -> u64 {
    match raw {
        Some(s) if !s.trim().is_empty() => parse_apple_timestamp_ms(s, 0).max(0) as u64,
        _ => 0,
    }
}

fn parse_word_spans(parent: Node<'_, '_>, include_bg_span: bool) -> Vec<LyricWord> {
    let mut words = Vec::new();
    for span in child_elements(parent, "span") {
        let is_bg = attr_local(span, "role") == Some("x-bg");
        if is_bg && !include_bg_span {
            continue;
        }
        let content = text_content(span, false);
        let begin_ms = parse_ts_ms(attr_local(span, "begin"));
        let raw_end_ms = parse_ts_ms(attr_local(span, "end"));
        let end_ms = if raw_end_ms == begin_ms && attr_local(span, "begin").is_some() {
            begin_ms + 1
        } else {
            raw_end_ms
        };
        let has_trailing_whitespace = span
            .next_sibling()
            .filter(|sib| is_text(*sib))
            .and_then(|sib| sib.text())
            .is_some_and(|t| {
                if t.is_empty() {
                    return false;
                }
                let only_nl_indent =
                    (t.contains('\n') || t.contains('\r')) && t.chars().all(|c| c.is_whitespace());
                if only_nl_indent {
                    span.next_sibling()
                        .and_then(|s| s.next_sibling())
                        .is_some_and(|n| tag_eq(n, "span") && attr_local(n, "role") != Some("x-bg"))
                } else {
                    t.chars().any(|c| c.is_whitespace())
                }
            });
        words.push(LyricWord {
            begin_ms,
            end_ms,
            part_type: "word".into(),
            content,
            has_trailing_whitespace,
        });
    }
    words
}

fn find_aux_target<'a>(
    container: Option<Node<'a, 'a>>,
    key: &str,
    parse_bg: bool,
) -> Option<Node<'a, 'a>> {
    let container = container?;
    if key.is_empty() {
        return None;
    }
    let text_el = container
        .children()
        .find(|c| is_elem(*c) && attr_local(*c, "for") == Some(key))?;
    if parse_bg {
        text_el
            .children()
            .find(|s| tag_eq(*s, "span") && attr_local(*s, "role") == Some("x-bg"))
    } else {
        Some(text_el)
    }
}

fn parse_translation(trans: Option<Node<'_, '_>>, key: &str, parse_bg: bool) -> Option<String> {
    let target = find_aux_target(trans, key, parse_bg)?;
    let raw = text_content(target, !parse_bg);
    let trimmed = raw.trim().to_owned();
    if trimmed.is_empty() {
        None
    } else {
        Some(trimmed)
    }
}

fn parse_translit_spans(parent: Node<'_, '_>, include_bg_span: bool) -> Vec<LyricWord> {
    let mut out = Vec::new();
    for span in child_elements(parent, "span") {
        let is_bg = attr_local(span, "role") == Some("x-bg");
        if is_bg && !include_bg_span {
            continue;
        }
        let content = text_content(span, !include_bg_span);
        if content.is_empty() {
            continue;
        }
        let begin_ms = parse_ts_ms(attr_local(span, "begin"));
        let raw_end_ms = parse_ts_ms(attr_local(span, "end"));
        let end_ms = if raw_end_ms == begin_ms && attr_local(span, "begin").is_some() {
            begin_ms + 1
        } else {
            raw_end_ms
        };
        let has_trailing_whitespace = span
            .next_sibling()
            .filter(|sib| is_text(*sib))
            .and_then(|sib| sib.text())
            .is_some_and(|t| {
                if t.is_empty() {
                    return false;
                }
                let only_nl_indent =
                    (t.contains('\n') || t.contains('\r')) && t.chars().all(|c| c.is_whitespace());
                if only_nl_indent {
                    span.next_sibling()
                        .and_then(|s| s.next_sibling())
                        .is_some_and(|n| {
                            tag_eq(n, "span")
                                && (include_bg_span || attr_local(n, "role") != Some("x-bg"))
                        })
                } else {
                    t.chars().any(|c| c.is_whitespace())
                }
            });
        out.push(LyricWord {
            begin_ms,
            end_ms,
            part_type: "word".into(),
            content,
            has_trailing_whitespace,
        });
    }
    out
}

fn parse_transliteration(
    translit: Option<Node<'_, '_>>,
    key: &str,
    parse_bg: bool,
) -> (Vec<LyricWord>, Option<String>) {
    let Some(target) = find_aux_target(translit, key, parse_bg) else {
        return (Vec::new(), None);
    };
    let words = parse_translit_spans(target, parse_bg);
    if !words.is_empty() {
        let joined = words
            .iter()
            .map(|w| {
                if w.has_trailing_whitespace {
                    format!("{} ", w.content)
                } else {
                    w.content.clone()
                }
            })
            .collect::<String>();
        let text = {
            let t = collapse_ws(&joined);
            if t.is_empty() { None } else { Some(t) }
        };
        (words, text)
    } else {
        let raw = text_content(target, !parse_bg);
        let trimmed = raw.trim().to_owned();
        let text = if trimmed.is_empty() {
            None
        } else {
            Some(trimmed)
        };
        (Vec::new(), text)
    }
}

fn parse_bg_vocal(
    p: Node<'_, '_>,
    trans: Option<Node<'_, '_>>,
    translit: Option<Node<'_, '_>>,
    key: &str,
    fallback_begin_ms: u64,
    fallback_end_ms: u64,
) -> Option<BackgroundVocal> {
    let bg_span = child_elements(p, "span")
        .into_iter()
        .find(|s| attr_local(*s, "role") == Some("x-bg"))?;

    let mut words = parse_word_spans(bg_span, true);
    let raw_content = collapse_ws(&text_content(bg_span, false));
    let keep_parenthesis = raw_content.starts_with('(') && raw_content.ends_with(')');

    let stripped_content = if keep_parenthesis && raw_content.len() >= 2 {
        raw_content[1..raw_content.len() - 1].trim().to_owned()
    } else {
        raw_content.clone()
    };

    if keep_parenthesis {
        if let Some(first) = words.first_mut()
            && let Some(s) = first.content.strip_prefix('(')
        {
            first.content = s.to_owned();
        }
        if let Some(last) = words.last_mut()
            && let Some(s) = last.content.strip_suffix(')')
        {
            last.content = s.to_owned();
        }
    }

    let begin_ms = attr_nonempty(bg_span, "begin")
        .map(|s| parse_ts_ms(Some(s)))
        .or_else(|| words.first().map(|w| w.begin_ms))
        .unwrap_or(fallback_begin_ms);
    let end_ms = attr_nonempty(bg_span, "end")
        .map(|s| parse_ts_ms(Some(s)))
        .or_else(|| words.last().map(|w| w.end_ms))
        .unwrap_or(fallback_end_ms);

    let translation = parse_translation(trans, key, true);
    let (transliteration, transliteration_text) = parse_transliteration(translit, key, true);

    if stripped_content.is_empty() && words.is_empty() {
        return None;
    }

    Some(BackgroundVocal {
        begin_ms,
        end_ms,
        content: stripped_content,
        words,
        translation,
        transliteration,
        transliteration_text,
        keep_parenthesis,
    })
}

fn parse_root_meta(root: Node<'_, '_>) -> (Option<LyricsTiming>, String) {
    let timing = attr_nonempty(root, "timing").map(|t| match t.to_ascii_lowercase().as_str() {
        "word" | "syllable" => LyricsTiming::Word,
        "line" => LyricsTiming::Line,
        _ => LyricsTiming::None,
    });
    let lang = attr_nonempty(root, "lang").unwrap_or("en").to_owned();
    (timing, lang)
}

fn parse_songwriters(root: Node<'_, '_>) -> Vec<String> {
    let scope = find_path(root, &["head"]).unwrap_or(root);
    let Some(sw_node) = scope.descendants().find(|n| tag_eq(*n, "songwriters")) else {
        return Vec::new();
    };
    sw_node
        .children()
        .filter(|c| is_elem(*c))
        .map(|c| collapse_ws(&text_content(c, false)))
        .filter(|s| !s.is_empty())
        .collect()
}

fn parse_auto_created(root: Node<'_, '_>, kind: &str) -> Option<bool> {
    let scope = find_path(root, &["head"]).unwrap_or(root);
    let entry = scope.descendants().find(|c| tag_eq(*c, kind))?;
    match attr_local(entry, "automaticallyCreated") {
        Some("true") => Some(true),
        _ => None,
    }
}

fn parse_agents(root: Node<'_, '_>) -> (Vec<String>, HashMap<String, String>) {
    let mut order = Vec::new();
    let mut types = HashMap::new();
    if let Some(meta) = find_path(root, &["head", "metadata"]) {
        for child in child_elements(meta, "agent") {
            if let Some(id) = attr_nonempty(child, "id") {
                let id_s = id.to_owned();
                let kind = attr_nonempty(child, "type").unwrap_or("person").to_owned();
                if !order.contains(&id_s) {
                    order.push(id_s.clone());
                }
                types.insert(id_s.clone(), kind.clone());
                if let Some(rest) = id_s.strip_prefix("voice") {
                    types.insert(format!("v{rest}"), kind);
                }
            }
        }
    }
    (order, types)
}

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub struct ParseOptions {
    pub offline_romanization: bool,
}

pub fn parse_lyrics(ttml_xml: &str) -> Result<ParsedLyrics, LyricsParseError> {
    parse_lyrics_with_options(ttml_xml, &ParseOptions::default())
}

pub fn parse_lyrics_with_options(
    ttml_xml: &str,
    opts: &ParseOptions,
) -> Result<ParsedLyrics, LyricsParseError> {
    let doc = Document::parse(ttml_xml)?;
    let root = doc.root_element();
    if !tag_eq(root, "tt") {
        return Err(LyricsParseError::MissingRoot);
    }

    let (explicit_timing, lang) = parse_root_meta(root);
    let songwriters = parse_songwriters(root);
    let is_translation_automatically_created = parse_auto_created(root, "translation");
    let mut is_transliteration_automatically_created = parse_auto_created(root, "transliteration");
    let (mut agents_order, mut agent_types) = parse_agents(root);

    let itunes_meta = find_path(root, &["head", "metadata", "iTunesMetadata"]);
    let leading_silence_ms = itunes_meta
        .and_then(|m| attr_nonempty(m, "leadingSilence"))
        .map(|s| parse_apple_timestamp_ms(s, 0));
    let lyric_offset_ms = itunes_meta
        .and_then(|m| attr_nonempty(m, "lyricOffset"))
        .map(|s| parse_apple_timestamp_ms(s, 0))
        .unwrap_or(0);

    let head_scope = find_path(root, &["head"]).unwrap_or(root);
    let primary_translation = head_scope
        .descendants()
        .filter(|n| tag_eq(*n, "translation"))
        .find(|n| {
            n.descendants()
                .any(|c| is_elem(c) && attr_local(c, "for").is_some())
        })
        .or_else(|| head_scope.descendants().find(|n| tag_eq(*n, "translation")));
    let primary_transliteration = head_scope
        .descendants()
        .filter(|n| tag_eq(*n, "transliteration"))
        .enumerate()
        .max_by_key(|(idx, n)| {
            let text_count = n
                .descendants()
                .filter(|c| is_elem(*c) && attr_local(*c, "for").is_some())
                .count();
            let has_timed_spans = n
                .descendants()
                .any(|c| tag_eq(c, "span") && attr_nonempty(c, "begin").is_some());
            (
                text_count > 0,
                has_timed_spans,
                text_count,
                std::cmp::Reverse(*idx),
            )
        })
        .map(|(_, n)| n);

    let body = find_path(root, &["body"]);
    let duration_ms = body
        .and_then(|b| attr_nonempty(b, "dur"))
        .map(|s| parse_ts_ms(Some(s)))
        .unwrap_or(0);

    let mut verses = Vec::new();
    let mut flat_lines = Vec::new();
    let mut detected_any_words = false;
    let mut detected_any_line_times = false;

    if let Some(body_node) = body {
        let divs = child_elements(body_node, "div");
        for div in divs {
            let div_begin_attr = attr_nonempty(div, "begin");
            let div_end_attr = attr_nonempty(div, "end");
            let part_type = attr_nonempty(div, "songPart")
                .map(|s| s.to_ascii_lowercase())
                .unwrap_or_else(|| "verse".into());

            let mut verse_lines = Vec::new();
            for p in child_elements(div, "p") {
                let key = attr_local(p, "key").unwrap_or("").to_owned();
                let raw_agent = attr_nonempty(p, "agent").unwrap_or("v1");
                let agent = if let Some(rest) = raw_agent.strip_prefix("voice") {
                    format!("v{rest}")
                } else {
                    raw_agent.to_owned()
                };
                if !agents_order.contains(&agent) {
                    agents_order.push(agent.clone());
                }
                agent_types
                    .entry(agent.clone())
                    .or_insert_with(|| "person".into());

                let p_begin_raw = attr_nonempty(p, "begin");
                let p_end_raw = attr_nonempty(p, "end");
                let p_dur_raw = attr_nonempty(p, "dur");
                if p_begin_raw.is_some() || p_end_raw.is_some() || p_dur_raw.is_some() {
                    detected_any_line_times = true;
                }

                let shift_ms = |ms: u64| -> u64 { (ms as i64 + lyric_offset_ms).max(0) as u64 };
                let mut words = parse_word_spans(p, false);
                for w in &mut words {
                    w.begin_ms = shift_ms(w.begin_ms);
                    w.end_ms = shift_ms(w.end_ms);
                }
                if !words.is_empty() {
                    detected_any_words = true;
                }

                let raw_begin_ms = p_begin_raw
                    .map(|s| parse_ts_ms(Some(s)))
                    .or_else(|| words.first().map(|w| w.begin_ms))
                    .unwrap_or(0);
                let begin_ms = if p_begin_raw.is_some() {
                    shift_ms(raw_begin_ms)
                } else {
                    raw_begin_ms
                };
                let end_ms = p_end_raw
                    .map(|s| shift_ms(parse_ts_ms(Some(s))))
                    .or_else(|| p_dur_raw.map(|d| begin_ms + parse_ts_ms(Some(d))))
                    .or_else(|| words.last().map(|w| w.end_ms))
                    .unwrap_or(begin_ms);

                let content = collapse_ws(&text_content(p, true));
                let mut bg = parse_bg_vocal(
                    p,
                    primary_translation,
                    primary_transliteration,
                    &key,
                    begin_ms,
                    end_ms,
                );
                if let Some(ref mut b) = bg {
                    for w in &mut b.words {
                        w.begin_ms = shift_ms(w.begin_ms);
                        w.end_ms = shift_ms(w.end_ms);
                    }
                }
                let translation = parse_translation(primary_translation, &key, false);
                let (transliteration, transliteration_text) =
                    parse_transliteration(primary_transliteration, &key, false);

                if content.is_empty() && words.is_empty() && bg.is_none() {
                    continue;
                }

                let primary_agent = agents_order.first().map(String::as_str).unwrap_or("v1");
                let align_right = agent != primary_agent
                    && agent_types.get(&agent).map(String::as_str) != Some("group");

                let line = LyricLine {
                    begin_ms,
                    end_ms,
                    key,
                    agent,
                    align_right,
                    part_type: "line".into(),
                    content,
                    words,
                    bg,
                    translation,
                    transliteration,
                    transliteration_text,
                };
                flat_lines.push(line.clone());
                verse_lines.push(line);
            }

            let v_begin = div_begin_attr
                .map(|s| parse_ts_ms(Some(s)))
                .unwrap_or_else(|| verse_lines.first().map(|l| l.begin_ms).unwrap_or(0));
            let v_end = div_end_attr
                .map(|s| parse_ts_ms(Some(s)))
                .unwrap_or_else(|| verse_lines.last().map(|l| l.end_ms).unwrap_or(v_begin));

            verses.push(LyricVerse {
                begin_ms: v_begin,
                end_ms: v_end,
                part_type,
                lines: verse_lines,
            });
        }
    }

    let timing = explicit_timing.unwrap_or({
        if detected_any_words {
            LyricsTiming::Word
        } else if detected_any_line_times {
            LyricsTiming::Line
        } else {
            LyricsTiming::None
        }
    });

    let has_translations = flat_lines
        .iter()
        .any(|l| l.translation.is_some() || l.bg.as_ref().is_some_and(|b| b.translation.is_some()));
    let mut has_transliterations = flat_lines.iter().any(|l| {
        !l.transliteration.is_empty()
            || l.transliteration_text.is_some()
            || l.bg
                .as_ref()
                .is_some_and(|b| !b.transliteration.is_empty() || b.transliteration_text.is_some())
    });
    if opts.offline_romanization
        && !has_transliterations
        && crate::youly::romanizer::apply_offline_romanization(&mut flat_lines, &mut verses)
    {
        has_transliterations = true;
        if is_transliteration_automatically_created.is_none() {
            is_transliteration_automatically_created = Some(true);
        }
    }

    Ok(ParsedLyrics {
        timing,
        lang,
        duration_ms,
        songwriters,
        is_translation_automatically_created,
        is_transliteration_automatically_created,
        has_translations,
        has_transliterations,
        agents: agents_order,
        agent_types,
        lyric_offset_ms,
        leading_silence_ms,
        source_name: None,
        source_url: None,
        curator_name: None,
        curator_url: None,
        verses,
        lines: flat_lines,
    })
}
