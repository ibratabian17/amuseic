//! Completes a tag being typed with the names already used in the library.

use crate::song_list::SongList;
use std::collections::HashMap;
use unicode_normalization::UnicodeNormalization;
use unicode_normalization::char::is_combining_mark;

const MAX_SUGGESTIONS: usize = 6;

/// Names of the tag `field` that have a word starting with `typed`, ignoring case and
/// accents. Names that start with it come first, then those on more songs. Empty for a
/// field without suggestions.
pub fn suggest<'a>(songs: &'a SongList, field: &str, typed: &str) -> Vec<&'a str> {
    let wanted = fold(typed.trim());
    if wanted.is_empty() {
        return Vec::new();
    }
    let mut counts: HashMap<&str, usize> = HashMap::new();
    for song in songs.iter() {
        match field {
            "artist" | "album_artist" => *counts.entry(song.artist_name()).or_default() += 1,
            "album" => *counts.entry(song.album_name()).or_default() += 1,
            "composer" => *counts.entry(song.composer_name()).or_default() += 1,
            "genre" => {
                for genre in song.genre_names() {
                    *counts.entry(genre).or_default() += 1;
                }
            }
            _ => return Vec::new(),
        }
    }
    let mut found: Vec<(bool, usize, &str)> = counts
        .into_iter()
        .filter(|(name, _)| *name != typed)
        .filter_map(|(name, count)| {
            let folded = fold(name);
            let at_start = folded.starts_with(&wanted);
            let fits = at_start
                || folded.match_indices(&wanted).any(|(at, _)| {
                    !folded[..at]
                        .chars()
                        .next_back()
                        .is_some_and(char::is_alphanumeric)
                });
            fits.then_some((!at_start, count, name))
        })
        .collect();
    found.sort_unstable_by(|a, b| (a.0, b.1, a.2).cmp(&(b.0, a.1, b.2)));
    found.truncate(MAX_SUGGESTIONS);
    found.into_iter().map(|(_, _, name)| name).collect()
}

fn fold(text: &str) -> String {
    text.nfkd()
        .filter(|c| !is_combining_mark(*c))
        .flat_map(char::to_lowercase)
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::models::TrackItem;

    fn library() -> SongList {
        [
            ("i.1", "Beyoncé", "Halo", "Pop"),
            ("i.2", "The Beatles", "Help!", "Rock"),
            ("i.3", "The Beatles", "Help!", "Rock"),
            ("i.4", "Bee Gees", "Main Course", "Disco"),
            ("i.5", "Lambert", "Sweet", "Pop"),
        ]
        .map(|(id, artist, album, genre)| TrackItem {
            id: id.into(),
            artist_name: artist.into(),
            album_name: album.into(),
            genre_names: vec![genre.into()],
            ..Default::default()
        })
        .into_iter()
        .collect()
    }

    #[test]
    fn suggests_names_by_word_start() {
        let songs = library();
        assert_eq!(
            suggest(&songs, "artist", "be"),
            ["Bee Gees", "Beyoncé", "The Beatles"]
        );
        assert_eq!(suggest(&songs, "album_artist", "BEYONCE"), ["Beyoncé"]);
        assert_eq!(suggest(&songs, "album", "h"), ["Help!", "Halo"]);
        assert_eq!(suggest(&songs, "genre", "ro"), ["Rock"]);
    }

    #[test]
    fn suggests_nothing_for_a_finished_name_or_other_fields() {
        let songs = library();
        assert!(suggest(&songs, "artist", "Lambert").is_empty());
        assert!(suggest(&songs, "artist", " ").is_empty());
        assert!(suggest(&songs, "title", "a").is_empty());
    }
}
