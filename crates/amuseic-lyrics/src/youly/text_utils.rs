use std::sync::OnceLock;

use regex::Regex;
use serde::{Deserialize, Serialize};
use unicode_segmentation::UnicodeSegmentation;

use super::constants::{
    BIDI_CHECK_RE_PATTERN, CJK_RE_PATTERN, FONT_SIZE_RE_PATTERN, JOIN_HEAD_RE_PATTERN,
    JOIN_TAIL_RE_PATTERN, LATIN_RE_PATTERN, LETTER_OR_NUM_RE_PATTERN, NEED_SPLIT_CHAR_RE_PATTERN,
    NEED_SPLIT_ONLY_RE_PATTERN, NEED_SPLIT_RE_PATTERN, RTL_RE_PATTERN, TRAILING_PUNCT_RE_PATTERN,
    WHITESPACE_ONLY_RE_PATTERN,
};

fn re_rtl() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(RTL_RE_PATTERN).expect("valid RTL_RE"))
}

fn re_cjk() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(CJK_RE_PATTERN).expect("valid CJK_RE"))
}

fn re_need_split() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(NEED_SPLIT_RE_PATTERN).expect("valid NEED_SPLIT_RE"))
}

fn re_latin() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(LATIN_RE_PATTERN).expect("valid LATIN_RE"))
}

fn re_bidi_check() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(BIDI_CHECK_RE_PATTERN).expect("valid BIDI_CHECK_RE"))
}

fn re_letter_or_num() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(LETTER_OR_NUM_RE_PATTERN).expect("valid LETTER_OR_NUM_RE"))
}

fn re_need_split_char() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(NEED_SPLIT_CHAR_RE_PATTERN).expect("valid NEED_SPLIT_CHAR_RE"))
}

fn re_need_split_only() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(NEED_SPLIT_ONLY_RE_PATTERN).expect("valid NEED_SPLIT_ONLY_RE"))
}

fn re_join_tail() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(JOIN_TAIL_RE_PATTERN).expect("valid JOIN_TAIL_RE"))
}

fn re_join_head() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(JOIN_HEAD_RE_PATTERN).expect("valid JOIN_HEAD_RE"))
}

fn re_trailing_punct() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(TRAILING_PUNCT_RE_PATTERN).expect("valid TRAILING_PUNCT_RE"))
}

fn re_font_size() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(FONT_SIZE_RE_PATTERN).expect("valid FONT_SIZE_RE"))
}

fn re_whitespace_only() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(WHITESPACE_ONLY_RE_PATTERN).expect("valid WHITESPACE_ONLY_RE"))
}

fn re_open_paren_only() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(r"^\(\s*$").expect("valid open paren regex"))
}

fn re_close_paren_only() -> &'static Regex {
    static RE: OnceLock<Regex> = OnceLock::new();
    RE.get_or_init(|| Regex::new(r"^\)\s*$").expect("valid close paren regex"))
}

pub fn is_rtl(text: &str) -> bool {
    re_rtl().is_match(text)
}

pub fn is_cjk(text: &str) -> bool {
    re_cjk().is_match(text)
}

pub fn is_need_split(text: &str) -> bool {
    re_need_split().is_match(text)
}

pub fn is_purely_latin_script(text: &str) -> bool {
    re_latin().is_match(text)
}

pub fn has_letter_or_num(text: &str) -> bool {
    re_letter_or_num().is_match(text)
}

pub fn js_to_fixed(val: f64, digits: usize) -> String {
    let v = if val == 0.0 { 0.0 } else { val };
    format!("{:.*}", digits, v)
}

pub fn first_letter_or_num(text: &str) -> Option<&str> {
    re_letter_or_num().find(text).map(|m| m.as_str())
}

pub fn has_bidi_check_script(text: &str) -> bool {
    re_bidi_check().is_match(text)
}

pub fn approx_text_width(text: &str) -> f64 {
    text.chars()
        .map(|c| {
            let cp = c as u32;
            let wide = (0x1100..=0x115F).contains(&cp)
                || (0x2E80..=0xA4CF).contains(&cp)
                || (0xAC00..=0xD7A3).contains(&cp)
                || (0xF900..=0xFAFF).contains(&cp)
                || (0xFE30..=0xFE6F).contains(&cp)
                || (0xFF00..=0xFF60).contains(&cp)
                || (0xFFE0..=0xFFE6).contains(&cp);
            if wide {
                16.0
            } else if c == ' ' {
                4.45
            } else {
                8.0
            }
        })
        .sum()
}

pub fn is_need_split_char(text: &str) -> bool {
    re_need_split_char().is_match(text)
}

pub fn resolve_wipe_rtl(text: &str, computed_direction: &str) -> bool {
    if re_rtl().is_match(text) {
        return true;
    }
    if re_bidi_check().is_match(text) {
        return false;
    }
    computed_direction == "rtl"
}

pub fn segment_graphemes(text: &str) -> Vec<String> {
    if text.is_empty() {
        return Vec::new();
    }
    let punct_re = re_trailing_punct();
    let mut merged: Vec<String> = Vec::new();
    for g in text.graphemes(true) {
        if !merged.is_empty() && punct_re.is_match(g) {
            if let Some(last) = merged.last_mut() {
                last.push_str(g);
            }
        } else {
            merged.push(g.to_string());
        }
    }
    merged
}

pub fn count_graphemes(text: &str) -> usize {
    if text.is_empty() {
        return 0;
    }
    text.graphemes(true).count()
}

pub fn is_need_split_only(text: &str) -> bool {
    !text.is_empty() && re_need_split_char().is_match(text) && re_need_split_only().is_match(text)
}

pub fn segment_need_split(text: &str) -> Vec<String> {
    let ws_re = re_whitespace_only();
    let mut out: Vec<String> = Vec::new();
    for g in text.graphemes(true) {
        if !out.is_empty() && ws_re.is_match(g) {
            if let Some(last) = out.last_mut() {
                last.push_str(g);
            }
        } else {
            out.push(g.to_string());
        }
    }
    out
}

pub fn get_font_size_px(font: &str) -> f64 {
    if let Some(caps) = re_font_size().captures(font)
        && let Some(m) = caps.get(1)
        && let Ok(v) = m.as_str().parse::<f64>()
    {
        return v;
    }
    16.0
}

pub fn parse_sweep_gradient_width_px(raw: &str, font_size_px: f64) -> f64 {
    let trimmed = raw.trim();
    if let Some(em_str) = trimmed.strip_suffix("em") {
        if let Ok(v) = em_str.trim().parse::<f64>()
            && v.is_finite()
            && v > 0.0
        {
            return v * font_size_px;
        }
    } else if let Some(px_str) = trimmed.strip_suffix("px") {
        if let Ok(v) = px_str.trim().parse::<f64>()
            && v.is_finite()
            && v > 0.0
        {
            return v;
        }
    } else if let Ok(v) = trimmed.parse::<f64>()
        && v.is_finite()
        && v > 0.0
    {
        return v * font_size_px;
    }
    0.88 * font_size_px
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RawSyllable {
    pub text: String,
    #[serde(default)]
    pub romanized_text: Option<String>,
    pub time: f64,
    pub duration: f64,
    #[serde(default)]
    pub is_background: bool,
    #[serde(default)]
    pub is_line_ending: Option<bool>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub parts: Option<Vec<RawSyllable>>,
}

pub fn merge_joining_syllables<F>(syllabus: &[RawSyllable], get_text: F) -> Vec<RawSyllable>
where
    F: Fn(&RawSyllable) -> &str,
{
    if syllabus.len() < 2 {
        return syllabus.to_vec();
    }
    let tail_re = re_join_tail();
    let head_re = re_join_head();

    let mut groups: Vec<Vec<&RawSyllable>> = Vec::new();
    let mut cur: Vec<&RawSyllable> = vec![&syllabus[0]];

    for i in 1..syllabus.len() {
        let prev = &syllabus[i - 1];
        let s = &syllabus[i];
        let pt = get_text(prev);
        let st = get_text(s);
        let joins = !pt.is_empty()
            && !st.is_empty()
            && prev.is_background == s.is_background
            && !prev.is_line_ending.unwrap_or(false)
            && prev.time.is_finite()
            && s.time.is_finite()
            && tail_re.is_match(pt)
            && head_re.is_match(st);
        if joins {
            cur.push(s);
        } else {
            groups.push(cur);
            cur = vec![s];
        }
    }
    groups.push(cur);

    if groups.len() == syllabus.len() {
        return syllabus.to_vec();
    }

    groups
        .into_iter()
        .map(|g| {
            if g.len() == 1 {
                return g[0].clone();
            }
            let first = g[0];
            let last = g[g.len() - 1];
            let mut end = first.time + first.duration;
            for p in &g {
                end = end.max(p.time + p.duration);
            }
            let has_roman = g
                .iter()
                .any(|p| p.romanized_text.as_deref().is_some_and(|r| !r.is_empty()));
            let joined_text: String = g.iter().map(|p| p.text.as_str()).collect();
            let joined_roman = if has_roman {
                Some(
                    g.iter()
                        .map(|p| {
                            p.romanized_text
                                .as_deref()
                                .filter(|r| !r.is_empty())
                                .unwrap_or(p.text.as_str())
                        })
                        .collect::<String>(),
                )
            } else {
                first.romanized_text.clone()
            };
            let mut merged = RawSyllable {
                text: joined_text,
                romanized_text: joined_roman,
                time: first.time,
                duration: (end - first.time).max(0.0),
                is_background: first.is_background,
                is_line_ending: first.is_line_ending,
                parts: Some(g.into_iter().cloned().collect()),
            };
            if last.is_line_ending.is_some() {
                merged.is_line_ending = last.is_line_ending;
            }
            merged
        })
        .collect()
}

pub fn split_need_split_syllable<F>(s: &RawSyllable, measure_width: F) -> Option<Vec<RawSyllable>>
where
    F: Fn(&str) -> f64,
{
    let text = s.text.as_str();
    if text.is_empty() || !is_need_split_only(text) {
        return None;
    }
    if !s.time.is_finite() || !s.duration.is_finite() {
        return None;
    }

    let mut parts = segment_need_split(text);
    if s.is_background {
        let open_re = re_open_paren_only();
        let close_re = re_close_paren_only();
        let mut merged: Vec<String> = Vec::new();
        let mut pending_open = String::new();
        for part in parts {
            if open_re.is_match(&part) {
                pending_open.push_str(&part);
                continue;
            }
            if close_re.is_match(&part) && !merged.is_empty() {
                if let Some(last) = merged.last_mut() {
                    last.push_str(&part);
                }
                continue;
            }
            let mut combined = String::with_capacity(pending_open.len() + part.len());
            combined.push_str(&pending_open);
            combined.push_str(&part);
            merged.push(combined);
            pending_open.clear();
        }
        if !pending_open.is_empty() {
            if let Some(last) = merged.last_mut() {
                last.push_str(&pending_open);
            } else {
                merged.push(pending_open);
            }
        }
        parts = merged;
    }

    let n = parts.len();
    if n < 2 {
        return None;
    }

    let mut widths: Vec<f64> = parts
        .iter()
        .map(|t| {
            let cleaned: String = t.chars().filter(|&c| c != '(' && c != ')').collect();
            measure_width(cleaned.trim()).max(0.0)
        })
        .collect();
    let mut total: f64 = widths.iter().sum();
    if !(total > 0.0) {
        widths = vec![1.0; n];
        total = n as f64;
    }

    let end = s.time + s.duration;
    let mut pieces = Vec::with_capacity(n);
    let mut cum = 0.0;
    for i in 0..n {
        let start = if i == 0 {
            s.time
        } else {
            (s.time + (s.duration * cum) / total).round()
        };
        cum += widths[i];
        let stop = if i == n - 1 {
            end
        } else {
            (s.time + (s.duration * cum) / total).round()
        };
        let is_line_ending = if s.is_line_ending.is_some() {
            Some(if i == n - 1 {
                s.is_line_ending.unwrap_or(false)
            } else {
                false
            })
        } else {
            None
        };
        pieces.push(RawSyllable {
            text: parts[i].clone(),
            romanized_text: None,
            time: start,
            duration: (stop - start).max(0.0),
            is_background: s.is_background,
            is_line_ending,
            parts: None,
        });
    }
    Some(pieces)
}

pub fn split_need_split_syllables<F>(syllabus: &[RawSyllable], measure_width: F) -> Vec<RawSyllable>
where
    F: Fn(&str) -> f64,
{
    if syllabus.is_empty() {
        return Vec::new();
    }
    let mut out = Vec::with_capacity(syllabus.len());
    for s in syllabus {
        if let Some(pieces) = split_need_split_syllable(s, &measure_width) {
            out.extend(pieces);
        } else {
            out.push(s.clone());
        }
    }
    out
}
