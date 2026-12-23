//! Fuzzy, typo-tolerant matching for searches over the user's local library.

use crate::lockup_list::LockupList;
use crate::models::{LockupItem, TrackItem};
use crate::song_list::SongList;
use nucleo_matcher::chars::{normalize, to_lower_case};
use nucleo_matcher::pattern::{AtomKind, CaseMatching, Normalization, Pattern};
use nucleo_matcher::{Config, Matcher, Utf32Str};

pub struct LibraryQuery {
    pattern: Pattern,
    words: Vec<String>,
    matcher: Matcher,
    indices: Vec<u32>,
}

// Cap fuzzy span so scattered letters in long titles do not outscore real matches.
const MAX_MATCH_SPREAD: usize = 2;

/// Results kept per kind; every one becomes a card or row on the search page.
pub const SEARCH_RESULT_LIMIT: usize = 200;

impl LibraryQuery {
    pub fn new(term: &str) -> Self {
        let pattern = Pattern::new(
            term,
            CaseMatching::Ignore,
            Normalization::Smart,
            AtomKind::Fuzzy,
        );
        let words = pattern
            .atoms
            .iter()
            .map(|atom| fold(atom.needle_text().chars()))
            .collect();
        Self {
            pattern,
            words,
            matcher: Matcher::new(Config::DEFAULT),
            indices: Vec::new(),
        }
    }

    pub fn is_empty(&self) -> bool {
        self.words.is_empty()
    }

    /// The `limit` songs matching best by title, artist and album, closest first.
    pub fn rank_songs(&mut self, songs: &SongList, limit: usize) -> Vec<TrackItem> {
        self.rank(songs.iter(), limit, |text, song| {
            for part in [
                song.title(),
                " ",
                song.artist_name(),
                " ",
                song.album_name(),
            ] {
                text.push_str(part);
            }
        })
        .map(|song| song.to_track())
        .collect()
    }

    /// The `limit` items matching best by title and subtitle, closest first.
    pub fn rank_items(&mut self, items: &[LockupItem], limit: usize) -> Vec<LockupItem> {
        self.rank(items.iter(), limit, |text, item| {
            for part in [&item.title, " ", &item.subtitle] {
                text.push_str(part);
            }
        })
        .cloned()
        .collect()
    }

    /// `rank_items` for the library's own albums and artists.
    pub fn rank_lockups(&mut self, items: &LockupList, limit: usize) -> Vec<LockupItem> {
        self.rank(items.iter(), limit, |text, item| {
            for part in [item.title(), " ", item.subtitle()] {
                text.push_str(part);
            }
        })
        .map(|item| item.to_item())
        .collect()
    }

    fn rank<T>(
        &mut self,
        items: impl Iterator<Item = T>,
        limit: usize,
        write_text: impl Fn(&mut String, &T),
    ) -> impl Iterator<Item = T> {
        let mut buf = Vec::new();
        let mut text = String::new();
        let mut scored: Vec<(u32, T)> = items
            .filter_map(|item| {
                text.clear();
                write_text(&mut text, &item);
                Some((self.score(&text, &mut buf)?, item))
            })
            .collect();
        scored.sort_by_key(|(score, _)| std::cmp::Reverse(*score));
        scored.into_iter().take(limit).map(|(_, item)| item)
    }

    fn score(&mut self, text: &str, buf: &mut Vec<char>) -> Option<u32> {
        let haystack = Utf32Str::new(text, buf);
        let mut folded: Option<String> = None;
        let mut total = 0;
        for (atom, word) in self.pattern.atoms.iter().zip(&self.words) {
            self.indices.clear();
            let fuzzy = atom.indices(haystack, &mut self.matcher, &mut self.indices);
            let max_span = MAX_MATCH_SPREAD * atom.needle_text().len();
            if let Some(score) = fuzzy.filter(|_| match_span(&self.indices) <= max_span) {
                total += u32::from(score);
                continue;
            }
            let folded = folded.get_or_insert_with(|| fold(text.chars()));
            let mut item_words = folded
                .split(|c: char| !c.is_alphanumeric())
                .filter(|w| !w.is_empty());
            if !item_words.any(|item_word| is_typo_of(word, item_word)) {
                return None;
            }
        }
        Some(total)
    }
}

fn match_span(indices: &[u32]) -> usize {
    match (indices.iter().min(), indices.iter().max()) {
        (Some(first), Some(last)) => (last - first + 1) as usize,
        _ => 0,
    }
}

fn fold(chars: impl Iterator<Item = char>) -> String {
    chars.map(|c| to_lower_case(normalize(c))).collect()
}

fn is_typo_of(query: &str, word: &str) -> bool {
    let len = query.chars().count();
    let max_edits = match len {
        0..=3 => return false,
        4..=7 => 1,
        _ => 2,
    };
    let word_len = word.chars().count();
    if word_len + max_edits < len {
        return false;
    }
    let prefix = word
        .char_indices()
        .nth(len)
        .map_or(word, |(end, _)| &word[..end]);
    strsim::osa_distance(query, prefix) <= max_edits
        || (word_len > len
            && word_len <= len + max_edits
            && strsim::osa_distance(query, word) <= max_edits)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn library_albums_match_by_title_or_artist_up_to_the_limit() {
        let album = |title: &str, artist: &str| LockupItem {
            title: title.into(),
            subtitle: artist.into(),
            ..Default::default()
        };
        let items = LockupList::from(
            [
                album("Discovery", "Daft Punk"),
                album("Blue", "Joni Mitchell"),
                album("Homework", "Daft Punk"),
            ]
            .as_slice(),
        );
        let titles = |term: &str, limit: usize| -> Vec<String> {
            LibraryQuery::new(term)
                .rank_lockups(&items, limit)
                .into_iter()
                .map(|item| item.title)
                .collect()
        };
        assert_eq!(titles("blue", 10), ["Blue"]);
        assert_eq!(titles("daft punk", 10), ["Discovery", "Homework"]);
        assert_eq!(titles("daft punk", 1).len(), 1);
    }
}
