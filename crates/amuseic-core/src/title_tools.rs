//! Bulk edits of song titles and track numbers. The rules match the `music-tags` command
//! of music-catchifier, whose expected results are in `title_tools.golden.json`.

use regex::Regex;
use serde::{Deserialize, Serialize};
use std::sync::LazyLock;
use unicode_normalization::UnicodeNormalization;

/// The parts of a song that the tools read and change.
#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct SongTitle {
    pub title: String,
    pub track_number: u16,
}

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
#[serde(tag = "tool", rename_all = "snake_case")]
pub enum TitleTool {
    /// `01. Song` becomes `Song` with track number 1.
    NumberFromTitle,
    TitleCase,
    /// Drops a number of eight or more digits from the end.
    RemoveDownloadId,
    FindReplace {
        find: String,
        replace: String,
    },
    /// Removes a word or phrase, but not where it is part of a longer word.
    RemoveWord {
        word: String,
    },
    AddToEnd {
        text: String,
    },
    TracklistNumbers {
        tracklist: String,
    },
    TracklistTitles {
        tracklist: String,
    },
}

/// The songs after a tool ran, in the same order.
#[derive(Debug, PartialEq, Eq, Serialize)]
pub struct ToolResult {
    pub songs: Vec<SongTitle>,
    /// Tracklist titles that fit no song, or more than one.
    pub unmatched: Vec<String>,
}

/// A tracklist line that is neither a title nor a number.
#[derive(Debug, PartialEq, Eq, thiserror::Error)]
#[error("unexpected line in tracklist: {0}")]
pub struct TracklistError(pub String);

#[derive(Debug, Clone, PartialEq, Eq, Deserialize)]
struct Entry {
    number: u16,
    title: String,
}

/// The highest number the form accepts.
const MAX_TRACK_NUMBER: u16 = 9999;

const SMALL_WORDS: &[&str] = &[
    "a", "an", "the", "and", "but", "or", "nor", "for", "so", "yet", "as", "at", "by", "etc", "in",
    "n", "of", "off", "on", "out", "per", "to", "up", "via",
];

macro_rules! pattern {
    ($name:ident, $pattern:literal) => {
        static $name: LazyLock<Regex> =
            LazyLock::new(|| Regex::new($pattern).expect("valid pattern"));
    };
}
pattern!(SPACES, r" {2,}");
pattern!(PREFIX, r"(?s)^\s*([0-9]+)(?:\s*[.)\-–—]\s*|\s+)(\S.*)$");
pattern!(TRAILING_ID, r"\s+\p{Nd}{8,}$");
pattern!(NUMBER_ONLY, r"^\s*([0-9]{1,3})\s*[.)]?\s*$");
pattern!(NUMBERED, r"^\s*([0-9]{1,3})\s*(?:[.)]|[-–—])\s+(.+?)\s*$");
pattern!(
    DURATION,
    r"\s*[(\[]?\p{Nd}{1,3}:\p{Nd}{2}(?::\p{Nd}{2})?[)\]]?\s*$"
);
pattern!(BRACKETS, r"\[[^\]]*\]");
pattern!(WORD, r"[\p{L}\p{N}]+(?:['’][\p{L}\p{N}]+)*");
pattern!(LETTERS, r"[\p{L}\p{N}]+");

/// Runs `tool` on every song. Fails only on a tracklist it cannot read.
pub fn apply(tool: &TitleTool, songs: &[SongTitle]) -> Result<ToolResult, TracklistError> {
    let retitle = |edit: &dyn Fn(&str) -> String| ToolResult {
        songs: songs
            .iter()
            .map(|song| SongTitle {
                title: edit(&song.title),
                ..song.clone()
            })
            .collect(),
        unmatched: Vec::new(),
    };
    Ok(match tool {
        TitleTool::NumberFromTitle => ToolResult {
            songs: songs
                .iter()
                .map(|song| match split_number(&song.title) {
                    Some((track_number, title)) => SongTitle {
                        title,
                        track_number,
                    },
                    None => song.clone(),
                })
                .collect(),
            unmatched: Vec::new(),
        },
        TitleTool::TitleCase => retitle(&title_case),
        TitleTool::RemoveDownloadId => retitle(&remove_download_id),
        TitleTool::FindReplace { find, replace } => {
            retitle(&|title| find_replace(title, find, replace))
        }
        TitleTool::RemoveWord { word } => retitle(&|title| remove_word(title, word)),
        TitleTool::AddToEnd { text } => retitle(&|title| clean_spaces(&format!("{title} {text}"))),
        TitleTool::TracklistNumbers { tracklist } => {
            from_tracklist(tracklist, songs, |song, entry| {
                song.track_number = entry.number;
            })?
        }
        TitleTool::TracklistTitles { tracklist } => {
            from_tracklist(tracklist, songs, |song, entry| {
                song.title = clean_spaces(&entry.title);
            })?
        }
    })
}

fn clean_spaces(text: &str) -> String {
    SPACES.replace_all(text, " ").trim().to_owned()
}

fn case_fold(text: &str) -> String {
    text.to_uppercase().to_lowercase()
}

fn split_number(title: &str) -> Option<(u16, String)> {
    let found = PREFIX.captures(title)?;
    let number = found[1].parse().ok().filter(|n| *n <= MAX_TRACK_NUMBER)?;
    Some((number, clean_spaces(&found[2])))
}

fn remove_download_id(title: &str) -> String {
    clean_spaces(&TRAILING_ID.replace(title, ""))
}

/// Matches `text` literally, ignoring case.
fn literal(text: &str) -> Option<Regex> {
    if text.is_empty() {
        return None;
    }
    Regex::new(&format!("(?i){}", regex::escape(text))).ok()
}

fn find_replace(title: &str, find: &str, replace: &str) -> String {
    match literal(find) {
        Some(pattern) => pattern
            .replace_all(title, regex::NoExpand(replace))
            .into_owned(),
        None => title.to_owned(),
    }
}

fn remove_word(title: &str, word: &str) -> String {
    let Some(pattern) = literal(word) else {
        return title.to_owned();
    };
    let in_word = |c: Option<char>| c.is_some_and(|c| c == '_' || c.is_alphanumeric());
    // Punctuation at the edge of the phrase already ends a word, as in "Grimes -".
    let (starts_word, ends_word) = (in_word(word.chars().next()), in_word(word.chars().last()));
    let mut kept = String::new();
    let mut from = 0;
    while let Some(found) = pattern.find_at(title, from) {
        let cut_start = starts_word && in_word(title[..found.start()].chars().last());
        let cut_end = ends_word && in_word(title[found.end()..].chars().next());
        if cut_start || cut_end {
            let first = title[found.start()..].chars().next();
            let next = found.start() + first.map_or(1, char::len_utf8);
            kept.push_str(&title[from..next]);
            from = next;
        } else {
            kept.push_str(&title[from..found.start()]);
            from = found.end();
        }
    }
    kept.push_str(&title[from..]);
    clean_spaces(&kept)
}

fn title_case(title: &str) -> String {
    let words: Vec<_> = WORD.find_iter(title).collect();
    let mut out = String::new();
    let mut from = 0;
    for (index, word) in words.iter().enumerate() {
        let before = title[..word.start()].trim_end();
        let starts_phrase = index == 0
            || index == words.len() - 1
            || before.ends_with([':', ';', '?', '!', '—', '–']);
        out.push_str(&title[from..word.start()]);
        out.push_str(&title_case_word(word.as_str(), starts_phrase));
        from = word.end();
    }
    out.push_str(&title[from..]);
    clean_spaces(&out)
}

fn title_case_word(word: &str, starts_phrase: bool) -> String {
    let small = SMALL_WORDS.contains(&case_fold(word).as_str());
    if small && !starts_phrase {
        return word.to_lowercase();
    }
    if !small && is_deliberate_case(word) {
        return word.to_owned();
    }
    let lower: Vec<char> = word.to_lowercase().chars().collect();
    match lower.as_slice() {
        [first, ..] if !first.is_alphabetic() => lower.iter().collect(),
        [
            first @ ('d' | 'l' | 'o'),
            mark @ ('\'' | '’'),
            next,
            rest @ ..,
        ] => first
            .to_uppercase()
            .chain([*mark])
            .chain(next.to_uppercase())
            .chain(rest.iter().copied())
            .collect(),
        [first, rest @ ..] => first.to_uppercase().chain(rest.iter().copied()).collect(),
        [] => String::new(),
    }
}

/// True for short acronyms such as `DJ` and mixed case such as `iPhone`.
fn is_deliberate_case(word: &str) -> bool {
    let letters: Vec<char> = word.chars().filter(|c| c.is_alphabetic()).collect();
    if letters.len() < 2 {
        return false;
    }
    if letters.iter().all(|c| c.is_uppercase()) {
        return letters.len() <= 4;
    }
    letters[1..].iter().any(|c| c.is_uppercase())
}

fn strip_duration(title: &str) -> String {
    clean_spaces(&DURATION.replace(title, ""))
}

/// Reads `1. Title` lines, numbers and titles on alternating lines, or plain titles.
fn parse_tracklist(text: &str) -> Result<Vec<Entry>, TracklistError> {
    let lines: Vec<&str> = text
        .split(['\n', '\r', '\x0b', '\x0c', '\u{2028}', '\u{2029}'])
        .filter(|line| !line.trim().is_empty())
        .collect();
    let numbered = |line: &&str| NUMBER_ONLY.is_match(line) || NUMBERED.is_match(line);
    if !lines.iter().any(numbered) {
        return Ok((1..)
            .zip(lines)
            .map(|(number, line)| Entry {
                number,
                title: strip_duration(line),
            })
            .collect());
    }
    let fail = |line: &str| TracklistError(line.trim().to_owned());
    let mut entries = Vec::new();
    let mut pending: Option<(u16, &str)> = None;
    for line in lines {
        let (number, title) = if let Some(found) = NUMBER_ONLY.captures(line) {
            let number = found[1].parse().map_err(|_| fail(line))?;
            if let Some((_, lonely)) = pending.replace((number, line)) {
                return Err(fail(lonely));
            }
            continue;
        } else if let Some(found) = NUMBERED.captures(line) {
            if let Some((_, lonely)) = pending {
                return Err(fail(lonely));
            }
            (
                found[1].parse().map_err(|_| fail(line))?,
                strip_duration(&found[2]),
            )
        } else {
            let (number, _) = pending.take().ok_or_else(|| fail(line))?;
            (number, strip_duration(line))
        };
        entries.push(Entry { number, title });
    }
    match pending {
        Some((_, lonely)) => Err(fail(lonely)),
        None => Ok(entries),
    }
}

/// The letters and digits of a title without accents or `[tags]`, for comparing.
fn title_words(title: &str) -> Vec<String> {
    folded_words(&BRACKETS.replace_all(title, " "))
}

fn folded_words(text: &str) -> Vec<String> {
    let folded = case_fold(&text.nfkd().collect::<String>());
    LETTERS
        .find_iter(&folded)
        .map(|word| word.as_str().to_owned())
        .collect()
}

fn from_tracklist(
    tracklist: &str,
    songs: &[SongTitle],
    edit: impl Fn(&mut SongTitle, &Entry),
) -> Result<ToolResult, TracklistError> {
    let entries = parse_tracklist(tracklist)?;
    let titles: Vec<&str> = songs.iter().map(|song| song.title.as_str()).collect();
    let mut songs = songs.to_vec();
    let mut unmatched = Vec::new();
    for (entry, song) in entries.iter().zip(match_entries(&titles, &entries)) {
        match song {
            Some(index) => edit(&mut songs[index], entry),
            None => unmatched.push(entry.title.clone()),
        }
    }
    Ok(ToolResult { songs, unmatched })
}

/// Finds the one title for each entry: an equal one, else one that starts with it.
/// A `[tag]` in the entry decides between several.
fn match_entries(titles: &[&str], entries: &[Entry]) -> Vec<Option<usize>> {
    let songs: Vec<(String, String)> = titles
        .iter()
        .map(|title| {
            let words = title_words(title);
            (words.join(" "), words.concat())
        })
        .collect();
    let mut used = vec![false; songs.len()];
    entries
        .iter()
        .map(|entry| {
            let words = title_words(&entry.title);
            if words.is_empty() {
                return None;
            }
            let (spaced, joined) = (words.join(" "), words.concat());
            let free = |fits: &dyn Fn(&(String, String)) -> bool| -> Vec<usize> {
                (0..songs.len())
                    .filter(|&i| !used[i] && fits(&songs[i]))
                    .collect()
            };
            let mut found = free(&|song| song.1 == joined);
            if found.is_empty() {
                found = free(&|song| song.0.starts_with(&spaced));
            }
            let tag: String = BRACKETS
                .find_iter(&entry.title)
                .flat_map(|tag| folded_words(tag.as_str()))
                .collect();
            if found.len() > 1 && !tag.is_empty() {
                let tagged: Vec<usize> = found
                    .iter()
                    .copied()
                    .filter(|&i| songs[i].1.contains(&tag))
                    .collect();
                if !tagged.is_empty() {
                    found = tagged;
                }
            }
            let [only] = found[..] else { return None };
            used[only] = true;
            Some(only)
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::Value;

    fn golden(name: &str) -> Vec<(Vec<Value>, Value, Value)> {
        let all: Value = serde_json::from_str(include_str!("title_tools.golden.json")).unwrap();
        let cases = all[name].as_array().unwrap();
        assert!(!cases.is_empty());
        cases
            .iter()
            .map(|case| {
                let args = case["args"].as_array().unwrap().clone();
                (args, case["kwargs"].clone(), case["out"].clone())
            })
            .collect()
    }

    fn check_titles(name: &str, edit: impl Fn(&[&str]) -> String) {
        for (args, _, out) in golden(name) {
            let args: Vec<&str> = args.iter().map(|arg| arg.as_str().unwrap()).collect();
            assert_eq!(edit(&args), out.as_str().unwrap(), "{name} {args:?}");
        }
    }

    fn songs(tracks: &Value) -> Vec<SongTitle> {
        tracks
            .as_array()
            .unwrap()
            .iter()
            .map(|track| SongTitle {
                title: track["name"].as_str().unwrap().into(),
                track_number: serde_json::from_value(track["track_number"].clone()).unwrap(),
            })
            .collect()
    }

    #[test]
    fn title_edits_match_music_tags() {
        check_titles("remove_whole_word", |args| remove_word(args[0], args[1]));
        check_titles("find_replace", |args| {
            find_replace(args[0], args[1], args[2])
        });
        check_titles("strip_trailing_download_id", |args| {
            remove_download_id(args[0])
        });
        check_titles("title_case", |args| title_case(args[0]));
        check_titles("strip_duration", |args| strip_duration(args[0]));
        check_titles("append_text", |args| {
            clean_spaces(&format!("{} {}", args[0], args[1]))
        });
    }

    #[test]
    fn leading_numbers_match_music_tags() {
        for (args, _, out) in golden("parse_prefix") {
            let title = args[0].as_str().unwrap();
            // Longer numbers cannot be track numbers here, so those titles stay whole.
            let expected = out.as_array().and_then(|pair| {
                let number = u16::try_from(pair[0].as_u64().unwrap()).ok()?;
                Some((number, pair[1].as_str().unwrap().to_owned()))
            });
            assert_eq!(split_number(title), expected, "{title}");
        }
    }

    #[test]
    fn a_leading_number_too_long_for_a_track_stays_in_the_title() {
        assert_eq!(split_number("20240101 Song"), None);
    }

    #[test]
    fn tracklists_parse_like_music_tags() {
        for (args, _, out) in golden("parse_tracklist") {
            let expected: Vec<Entry> = serde_json::from_value(out).unwrap();
            assert_eq!(parse_tracklist(args[0].as_str().unwrap()), Ok(expected));
        }
    }

    #[test]
    fn an_unreadable_tracklist_names_the_line() {
        let error = |text| parse_tracklist(text).unwrap_err().0;
        assert_eq!(error("1. Alpha\nBonus tracks"), "Bonus tracks");
        assert_eq!(error("1.\n2.\nBeta"), "1.");
        assert_eq!(error("1. Alpha\n2."), "2.");
    }

    #[test]
    fn tracklists_find_the_same_songs_as_music_tags() {
        for (args, _, out) in golden("match_tracklist") {
            let songs = songs(&args[0]);
            let titles: Vec<&str> = songs.iter().map(|song| song.title.as_str()).collect();
            let entries: Vec<Entry> = serde_json::from_value(args[1].clone()).unwrap();
            let found: Vec<(Entry, usize)> = entries
                .iter()
                .cloned()
                .zip(match_entries(&titles, &entries))
                .filter_map(|(entry, song)| Some((entry, song?)))
                .collect();
            let ids: Vec<&Value> = args[0]
                .as_array()
                .unwrap()
                .iter()
                .map(|track| &track["persistent_id"])
                .collect();
            let expected: Vec<(Entry, usize)> = out[0]
                .as_array()
                .unwrap()
                .iter()
                .map(|pair| {
                    let id = &pair[1]["persistent_id"];
                    let index = ids.iter().position(|other| *other == id).unwrap();
                    (serde_json::from_value(pair[0].clone()).unwrap(), index)
                })
                .collect();
            assert_eq!(found, expected, "{titles:?} {entries:?}");
        }
    }

    #[test]
    fn tracklist_tools_change_only_their_own_part() {
        let songs = [
            SongTitle {
                title: "beta (live)".into(),
                track_number: 0,
            },
            SongTitle {
                title: "Alpha".into(),
                track_number: 7,
            },
        ];
        let tracklist = String::from("1. Alpha 3:45\n2. Beta\n3. Gamma");
        let titles = |result: &ToolResult| -> Vec<(String, u16)> {
            result
                .songs
                .iter()
                .map(|song| (song.title.clone(), song.track_number))
                .collect()
        };
        let numbers = apply(
            &TitleTool::TracklistNumbers {
                tracklist: tracklist.clone(),
            },
            &songs,
        )
        .unwrap();
        assert_eq!(
            titles(&numbers),
            [("beta (live)".into(), 2), ("Alpha".into(), 1)]
        );
        assert_eq!(numbers.unmatched, ["Gamma"]);
        let renamed = apply(&TitleTool::TracklistTitles { tracklist }, &songs).unwrap();
        assert_eq!(titles(&renamed), [("Beta".into(), 0), ("Alpha".into(), 7)]);
    }

    #[test]
    fn tools_read_the_form_request() {
        let tool: TitleTool =
            serde_json::from_str(r#"{"tool":"find_replace","find":"a","replace":""}"#).unwrap();
        let expected = TitleTool::FindReplace {
            find: "a".into(),
            replace: String::new(),
        };
        assert_eq!(tool, expected);
    }
}
