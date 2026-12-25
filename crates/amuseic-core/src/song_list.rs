//! Compact, read-only storage for the whole song library.

use crate::models::{ArtistCredit, TrackItem};
use crate::pool::{FileBacked, Pool, PoolBuilder};
use bytemuck::NoUninit;
use serde::de::{SeqAccess, Visitor};
use serde::ser::SerializeSeq;
use serde::{Deserialize, Deserializer, Serialize, Serializer};
use std::collections::HashSet;

/// Every song in the library, at roughly a quarter of the memory of a `Vec<TrackItem>`.
///
/// Songs share their text: a title, artist or artwork URL is stored once however many songs use
/// it, and all of it sits in temporary files the system can page out. No two songs share an id: the first one added wins. Build one with [`SongListBuilder`] or `collect()`; to change it, collect a new one.
/// Reads and writes the same JSON as `Vec<TrackItem>`.
#[derive(Default)]
pub struct SongList {
    texts: Pool<u8>,
    lists: Pool<u32>,
    rows: FileBacked<Row>,
}

/// One song of a [`SongList`]. Cheap to copy; `to_track` makes a standalone `TrackItem`.
#[derive(Clone, Copy)]
pub struct Song<'a> {
    list: &'a SongList,
    row: &'a Row,
}

#[derive(Default)]
pub struct SongListBuilder {
    texts: PoolBuilder<u8>,
    lists: PoolBuilder<u32>,
    rows: Vec<Row>,
    seen_ids: HashSet<u32>,
}

/// Values are ids into `texts`, or into `lists` for the list fields.
#[derive(Clone, Copy, NoUninit)]
#[repr(C)]
struct Row {
    duration_ms: u64,
    date_added_unix: u64,
    id: u32,
    title: u32,
    artist_name: u32,
    album_name: u32,
    artwork_url: u32,
    preview_url: u32,
    kind: u32,
    catalog_id: u32,
    artist_id: u32,
    album_id: u32,
    share_url: u32,
    contributor_id: u32,
    contributor_name: u32,
    contributor_handle: u32,
    contributor_artwork_url: u32,
    artwork_colors: u32,
    artists: u32,
    reactions: u32,
    composer_name: u32,
    genre_names: u32,
    work_name: u32,
    movement_name: u32,
    classical_url: u32,
    lyrics_snippet: u32,
    movement_number: u32,
    track_number: u32,
    disc_number: u32,
    rating: i8,
    is_explicit: bool,
    in_library: bool,
    is_favorited: bool,
    is_popular: bool,
    is_unavailable: bool,
    is_compilation: bool,
    _padding: [u8; 5],
}

impl SongListBuilder {
    pub fn len(&self) -> usize {
        self.rows.len()
    }

    pub fn is_empty(&self) -> bool {
        self.rows.is_empty()
    }

    pub fn push(&mut self, track: &TrackItem) {
        // Destructured in full so a new `TrackItem` field cannot be forgotten here.
        let TrackItem {
            id,
            track_number,
            disc_number,
            title,
            artist_name,
            album_name,
            duration_ms,
            artwork_url,
            artwork_colors,
            is_explicit,
            preview_url,
            kind,
            catalog_id,
            artist_id,
            artists,
            album_id,
            share_url,
            in_library,
            is_favorited,
            rating,
            is_popular,
            is_unavailable,
            contributor_id,
            contributor_name,
            contributor_handle,
            contributor_artwork_url,
            reactions,
            composer_name,
            genre_names,
            work_name,
            movement_name,
            movement_number,
            classical_url,
            lyrics_snippet,
            date_added_unix,
            is_compilation,
        } = track;
        let id_text = self.text(id);
        if !id.is_empty() && !self.seen_ids.insert(id_text) {
            return;
        }
        let row = Row {
            id: id_text,
            title: self.text(title),
            artist_name: self.text(artist_name),
            album_name: self.text(album_name),
            artwork_url: self.text(artwork_url),
            preview_url: self.text(preview_url),
            kind: self.text(kind),
            catalog_id: self.text(catalog_id),
            artist_id: self.text(artist_id),
            album_id: self.text(album_id),
            share_url: self.text(share_url),
            contributor_id: self.text(contributor_id),
            contributor_name: self.text(contributor_name),
            contributor_handle: self.text(contributor_handle),
            contributor_artwork_url: self.text(contributor_artwork_url),
            artwork_colors: self.text_list(artwork_colors.iter().map(String::as_str)),
            artists: self.text_list(
                artists
                    .iter()
                    .flat_map(|ArtistCredit { id, name }| [id.as_str(), name.as_str()]),
            ),
            reactions: self.text_list(reactions.iter().map(String::as_str)),
            composer_name: self.text(composer_name),
            genre_names: self.text_list(genre_names.iter().map(String::as_str)),
            work_name: self.text(work_name),
            movement_name: self.text(movement_name),
            classical_url: self.text(classical_url),
            lyrics_snippet: self.text(lyrics_snippet),
            movement_number: *movement_number,
            track_number: *track_number,
            disc_number: *disc_number,
            duration_ms: *duration_ms,
            date_added_unix: *date_added_unix,
            rating: *rating,
            is_explicit: *is_explicit,
            in_library: *in_library,
            is_favorited: *is_favorited,
            is_popular: *is_popular,
            is_unavailable: *is_unavailable,
            is_compilation: *is_compilation,
            _padding: [0; 5],
        };
        self.rows.push(row);
    }

    pub fn finish(self) -> SongList {
        SongList {
            texts: self.texts.finish(),
            lists: self.lists.finish(),
            rows: FileBacked::new(self.rows),
        }
    }

    fn text(&mut self, text: &str) -> u32 {
        self.texts.add(text.as_bytes())
    }

    fn text_list<'t>(&mut self, texts: impl Iterator<Item = &'t str>) -> u32 {
        let ids: Vec<u32> = texts.map(|text| self.text(text)).collect();
        self.lists.add(&ids)
    }
}

impl SongList {
    pub fn len(&self) -> usize {
        self.rows.len()
    }

    pub fn is_empty(&self) -> bool {
        self.rows.is_empty()
    }

    pub fn get(&self, index: usize) -> Option<Song<'_>> {
        self.rows.get(index).map(|row| Song { list: self, row })
    }

    pub fn iter(&self) -> impl ExactSizeIterator<Item = Song<'_>> {
        self.rows.iter().map(|row| Song { list: self, row })
    }

    fn text(&self, id: u32) -> &str {
        self.texts.text(id)
    }

    fn text_list(&self, id: u32) -> impl Iterator<Item = &str> {
        self.lists.get(id).iter().map(|&id| self.text(id))
    }
}

impl<'a> Song<'a> {
    pub fn id(&self) -> &'a str {
        self.list.text(self.row.id)
    }

    pub fn catalog_id(&self) -> &'a str {
        self.list.text(self.row.catalog_id)
    }

    pub fn album_id(&self) -> &'a str {
        self.list.text(self.row.album_id)
    }

    pub fn title(&self) -> &'a str {
        self.list.text(self.row.title)
    }

    pub fn artist_name(&self) -> &'a str {
        self.list.text(self.row.artist_name)
    }

    pub fn album_name(&self) -> &'a str {
        self.list.text(self.row.album_name)
    }

    pub fn artwork_url(&self) -> &'a str {
        self.list.text(self.row.artwork_url)
    }

    pub fn artwork_colors(&self) -> impl Iterator<Item = &'a str> {
        self.list.text_list(self.row.artwork_colors)
    }

    pub fn composer_name(&self) -> &'a str {
        self.list.text(self.row.composer_name)
    }

    pub fn genre_names(&self) -> impl Iterator<Item = &'a str> {
        self.list.text_list(self.row.genre_names)
    }

    /// Disc and track number, for sorting an album.
    pub fn position(&self) -> (u32, u32) {
        (self.row.disc_number, self.row.track_number)
    }

    pub fn artist_id(&self) -> &'a str {
        self.list.text(self.row.artist_id)
    }

    /// Whether `id` is this song in the library or in the catalog.
    pub fn has_id(&self, id: &str) -> bool {
        !id.is_empty() && (self.id() == id || self.catalog_id() == id)
    }

    pub fn is_explicit(&self) -> bool {
        self.row.is_explicit
    }

    pub fn is_favorited(&self) -> bool {
        self.row.is_favorited
    }

    pub fn is_compilation(&self) -> bool {
        self.row.is_compilation
    }

    pub fn is_unavailable(&self) -> bool {
        self.row.is_unavailable
    }

    pub fn date_added_unix(&self) -> u64 {
        self.row.date_added_unix
    }

    pub fn to_track(&self) -> TrackItem {
        let Self { list, row } = self;
        let text = |id| list.text(id).to_owned();
        let texts = |id| list.text_list(id).map(str::to_owned).collect();
        let credits: Vec<&str> = list.text_list(row.artists).collect();
        TrackItem {
            id: text(row.id),
            track_number: row.track_number,
            disc_number: row.disc_number,
            title: text(row.title),
            artist_name: text(row.artist_name),
            album_name: text(row.album_name),
            duration_ms: row.duration_ms,
            artwork_url: text(row.artwork_url),
            artwork_colors: texts(row.artwork_colors),
            is_explicit: row.is_explicit,
            preview_url: text(row.preview_url),
            kind: text(row.kind),
            catalog_id: text(row.catalog_id),
            artist_id: text(row.artist_id),
            artists: credits
                .as_chunks()
                .0
                .iter()
                .map(|[id, name]| ArtistCredit {
                    id: (*id).to_owned(),
                    name: (*name).to_owned(),
                })
                .collect(),
            album_id: text(row.album_id),
            share_url: text(row.share_url),
            in_library: row.in_library,
            is_favorited: row.is_favorited,
            rating: row.rating,
            is_popular: row.is_popular,
            is_unavailable: row.is_unavailable,
            contributor_id: text(row.contributor_id),
            contributor_name: text(row.contributor_name),
            contributor_handle: text(row.contributor_handle),
            contributor_artwork_url: text(row.contributor_artwork_url),
            reactions: texts(row.reactions),
            composer_name: text(row.composer_name),
            genre_names: texts(row.genre_names),
            work_name: text(row.work_name),
            movement_name: text(row.movement_name),
            movement_number: row.movement_number,
            classical_url: text(row.classical_url),
            lyrics_snippet: text(row.lyrics_snippet),
            date_added_unix: row.date_added_unix,
            is_compilation: row.is_compilation,
        }
    }
}

impl std::fmt::Debug for SongList {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("SongList")
            .field("len", &self.len())
            .finish_non_exhaustive()
    }
}

impl FromIterator<TrackItem> for SongList {
    fn from_iter<I: IntoIterator<Item = TrackItem>>(tracks: I) -> Self {
        let mut builder = SongListBuilder::default();
        for track in tracks {
            builder.push(&track);
        }
        builder.finish()
    }
}

impl Serialize for SongList {
    fn serialize<S: Serializer>(&self, serializer: S) -> Result<S::Ok, S::Error> {
        let mut seq = serializer.serialize_seq(Some(self.len()))?;
        for song in self.iter() {
            seq.serialize_element(&song.to_track())?;
        }
        seq.end()
    }
}

impl<'de> Deserialize<'de> for SongList {
    fn deserialize<D: Deserializer<'de>>(deserializer: D) -> Result<Self, D::Error> {
        struct Tracks;

        impl<'de> Visitor<'de> for Tracks {
            type Value = SongList;

            fn expecting(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
                f.write_str("a list of songs")
            }

            fn visit_seq<A: SeqAccess<'de>>(self, mut seq: A) -> Result<SongList, A::Error> {
                let mut builder = SongListBuilder::default();
                while let Some(track) = seq.next_element::<TrackItem>()? {
                    builder.push(&track);
                }
                Ok(builder.finish())
            }
        }

        deserializer.deserialize_seq(Tracks)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Every field set, so a field dropped or swapped on the way through shows up.
    fn full_track(n: u32) -> TrackItem {
        let text = |field: &str| format!("{field}-{n}-ż東");
        TrackItem {
            id: text("id"),
            track_number: n,
            disc_number: n + 1,
            title: text("title"),
            artist_name: text("artist"),
            album_name: text("album"),
            duration_ms: u64::from(u32::MAX) + u64::from(n),
            artwork_url: text("artwork"),
            artwork_colors: vec![text("color-a"), text("color-b")],
            is_explicit: n.is_multiple_of(2),
            preview_url: text("preview"),
            kind: text("kind"),
            catalog_id: text("catalog"),
            artist_id: text("artist-id"),
            artists: vec![
                ArtistCredit {
                    id: text("credit-1"),
                    name: text("name-1"),
                },
                ArtistCredit {
                    id: String::new(),
                    name: text("name-2"),
                },
            ],
            album_id: text("album-id"),
            share_url: text("share"),
            in_library: n.is_multiple_of(3),
            is_favorited: n.is_multiple_of(5),
            rating: if n.is_multiple_of(2) { 1 } else { -1 },
            is_popular: n.is_multiple_of(7),
            is_unavailable: n.is_multiple_of(11),
            contributor_id: text("contributor"),
            contributor_name: text("contributor-name"),
            contributor_handle: text("contributor-handle"),
            contributor_artwork_url: text("contributor-artwork"),
            reactions: vec![text("reaction")],
            composer_name: text("composer"),
            genre_names: vec![text("genre-a"), text("genre-b")],
            work_name: text("work"),
            movement_name: text("movement"),
            movement_number: n + 2,
            classical_url: text("classical"),
            lyrics_snippet: text("lyrics"),
            date_added_unix: u64::from(n) + 3,
            is_compilation: n.is_multiple_of(13),
        }
    }

    fn mixed_tracks() -> Vec<TrackItem> {
        let mut tracks: Vec<TrackItem> = (0..40).map(full_track).collect();
        tracks.insert(3, TrackItem::default());
        tracks.push(TrackItem {
            id: "last".into(),
            ..full_track(7)
        });
        tracks
    }

    fn to_vec(songs: &SongList) -> Vec<TrackItem> {
        songs.iter().map(|song| song.to_track()).collect()
    }

    #[test]
    fn keeps_every_field_of_every_song_in_order() {
        let tracks = mixed_tracks();
        let songs: SongList = tracks.iter().cloned().collect();
        assert_eq!(songs.len(), tracks.len());
        assert_eq!(to_vec(&songs), tracks);
    }

    #[test]
    fn borrowed_fields_match_the_track() {
        let songs: SongList = mixed_tracks().into_iter().collect();
        for song in songs.iter() {
            let track = song.to_track();
            assert_eq!(song.id(), track.id);
            assert_eq!(song.catalog_id(), track.catalog_id);
            assert_eq!(song.album_id(), track.album_id);
            assert_eq!(song.title(), track.title);
            assert_eq!(song.artist_name(), track.artist_name);
            assert_eq!(song.album_name(), track.album_name);
            assert_eq!(song.artwork_url(), track.artwork_url);
            assert_eq!(song.composer_name(), track.composer_name);
            assert!(song.genre_names().eq(track.genre_names.iter()));
            assert_eq!(song.artist_id(), track.artist_id);
            assert_eq!(song.is_explicit(), track.is_explicit);
            assert_eq!(song.is_favorited(), track.is_favorited);
            assert_eq!(song.is_compilation(), track.is_compilation);
            assert_eq!(song.is_unavailable(), track.is_unavailable);
            assert_eq!(song.date_added_unix(), track.date_added_unix);
        }
    }

    #[test]
    fn reads_and_writes_the_same_json_as_a_track_list() {
        let tracks = mixed_tracks();
        let json = serde_json::to_string(&tracks).unwrap();
        let songs: SongList = serde_json::from_str(&json).unwrap();
        assert_eq!(to_vec(&songs), tracks);
        assert_eq!(serde_json::to_string(&songs).unwrap(), json);
    }

    #[test]
    fn a_damaged_song_fails_the_whole_read() {
        assert!(serde_json::from_str::<SongList>(r#"[{"id":"i.1"}]"#).is_err());
    }

    #[test]
    fn repeated_text_is_stored_once() {
        let track = TrackItem {
            id: String::new(),
            ..full_track(1)
        };
        let one: SongList = [track.clone()].into_iter().collect();
        let many: SongList = std::iter::repeat_n(track, 50).collect();
        assert_eq!(many.len(), 50);
        assert_eq!(many.texts.len(), one.texts.len());
        assert_eq!(many.lists.len(), one.lists.len());
    }

    #[test]
    fn the_first_song_with_an_id_wins() {
        let repeat = TrackItem {
            id: full_track(1).id,
            ..full_track(2)
        };
        let songs: SongList = [full_track(1), repeat, full_track(3)].into_iter().collect();
        assert_eq!(to_vec(&songs), [full_track(1), full_track(3)]);
    }

    #[test]
    fn empty_list_and_out_of_range_reads() {
        let songs = SongList::default();
        assert!(songs.is_empty());
        assert!(songs.get(0).is_none());
        assert_eq!(serde_json::to_string(&songs).unwrap(), "[]");
        assert!(serde_json::from_str::<SongList>("[]").unwrap().is_empty());
    }
}
