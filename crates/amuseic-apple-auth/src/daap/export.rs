use super::{DaapContainer, DaapTrack};
use std::collections::{HashMap, HashSet};
use std::time::{Duration, SystemTime};

const HEADER: &str = r#"<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple Computer//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
"#;
const LIBRARY_PLAYLIST_ID: u32 = 1;

/// A `Track ID`, its track, and whether the track is only in a playlist.
type NumberedTrack<'a> = (u32, &'a DaapTrack, bool);

/// The whole cloud library, for writing to a file with [`DaapLibraryExport::to_xml`].
#[derive(Debug, Clone, Default)]
pub struct DaapLibraryExport {
    pub tracks: Vec<DaapTrack>,
    pub playlists: Vec<DaapContainer>,
}

impl DaapLibraryExport {
    /// Lays the library out like the `Library.xml` that Apple Music exports.
    pub fn to_xml(&self, app_version: &str, now_unix: i64) -> String {
        let (tracks, playlist_track_ids) = self.numbered_tracks();
        let mut xml = Xml::default();
        xml.out.push_str(HEADER);
        xml.open("dict");
        xml.integer("Major Version", 1);
        xml.integer("Minor Version", 1);
        xml.date("Date", now_unix);
        xml.string("Application Version", app_version);
        xml.flag("Show Content Ratings", true);

        xml.key("Tracks");
        xml.open("dict");
        for (id, track, outside_library) in &tracks {
            xml.key(&id.to_string());
            write_track(&mut xml, *id, track, *outside_library);
        }
        xml.close("dict");

        xml.key("Playlists");
        xml.open("array");
        let library_ids: Vec<u32> = tracks
            .iter()
            .filter(|(_, _, outside_library)| !outside_library)
            .map(|(id, _, _)| *id)
            .collect();
        xml.open("dict");
        xml.text("Name", "Library");
        xml.text("Description", "");
        xml.flag("Master", true);
        xml.integer("Playlist ID", LIBRARY_PLAYLIST_ID.into());
        xml.text(
            "Playlist Persistent ID",
            &persistent_id(LIBRARY_PLAYLIST_ID),
        );
        xml.line("<key>Visible</key><false/>");
        write_playlist_items(&mut xml, &library_ids);
        xml.close("dict");
        for (playlist, parent) in self.playlists_after_their_folder() {
            let ids = self.playlist_items(playlist, &playlist_track_ids);
            write_playlist(&mut xml, playlist, parent, &ids);
        }
        xml.close("array");
        xml.close("dict");
        xml.out.push_str("</plist>\n");
        xml.out
    }

    /// Gives each track its `Track ID`. Subscribed playlists hold songs with no cloud id. One
    /// that is also in the library is that track; the others are added at the end. A song that
    /// Apple sends no details for is left out.
    fn numbered_tracks(&self) -> (Vec<NumberedTrack<'_>>, HashMap<u32, Vec<u32>>) {
        let mut tracks: Vec<NumberedTrack> = self
            .tracks
            .iter()
            .filter(|t| t.daap_id > 0 && !t.title.is_empty())
            .map(|t| (t.daap_id, t, t.is_playlist_only))
            .collect();
        let used: HashSet<u32> = tracks.iter().map(|(id, _, _)| *id).collect();
        let mut by_catalog_id: HashMap<String, u32> = tracks
            .iter()
            .filter(|(_, track, _)| track.is_apple_music())
            .map(|(id, track, _)| (track.effective_catalog_id(), *id))
            .filter(|(catalog_id, _)| !catalog_id.is_empty())
            .collect();
        let playlist_ids = self.playlists.iter().map(|p| p.daap_id);
        let highest_id = playlist_ids.chain(used.iter().copied()).max().unwrap_or(0);
        let mut next_id = highest_id.max(LIBRARY_PLAYLIST_ID) + 1;
        let mut playlist_track_ids = HashMap::new();
        for playlist in &self.playlists {
            let mut ids = Vec::with_capacity(playlist.item_tracks.len());
            for track in &playlist.item_tracks {
                if used.contains(&track.daap_id) {
                    ids.push(track.daap_id);
                    continue;
                }
                let catalog_id = track.effective_catalog_id();
                if let Some(id) = by_catalog_id.get(&catalog_id) {
                    ids.push(*id);
                    continue;
                }
                if track.title.is_empty() {
                    continue;
                }
                if !catalog_id.is_empty() {
                    by_catalog_id.insert(catalog_id, next_id);
                }
                tracks.push((next_id, track, true));
                ids.push(next_id);
                next_id += 1;
            }
            playlist_track_ids.insert(playlist.daap_id, ids);
        }
        (tracks, playlist_track_ids)
    }

    fn children(&self, folder: &DaapContainer) -> impl Iterator<Item = &DaapContainer> {
        let folder_id = folder.daap_id;
        self.playlists
            .iter()
            .filter(move |p| p.parent_id == folder_id && p.daap_id != folder_id)
    }

    fn playlists_after_their_folder(&self) -> Vec<(&DaapContainer, Option<&DaapContainer>)> {
        let folders: HashMap<u32, &DaapContainer> = self
            .playlists
            .iter()
            .filter(|p| p.is_folder)
            .map(|p| (p.daap_id, p))
            .collect();
        let mut pending: Vec<(&DaapContainer, Option<&DaapContainer>)> = self
            .playlists
            .iter()
            .filter(|p| !folders.contains_key(&p.parent_id))
            .map(|p| (p, None))
            .collect();
        pending.reverse();
        let mut ordered = Vec::with_capacity(self.playlists.len());
        while let Some((playlist, parent)) = pending.pop() {
            ordered.push((playlist, parent));
            if playlist.is_folder {
                let children: Vec<_> = self.children(playlist).collect();
                pending.extend(children.into_iter().rev().map(|c| (c, Some(playlist))));
            }
        }
        ordered
    }

    /// Apple Music lists a folder with every track of the playlists inside it.
    fn playlist_items(
        &self,
        playlist: &DaapContainer,
        track_ids: &HashMap<u32, Vec<u32>>,
    ) -> Vec<u32> {
        if !playlist.is_folder {
            return track_ids
                .get(&playlist.daap_id)
                .cloned()
                .unwrap_or_default();
        }
        let mut seen = HashSet::new();
        self.children(playlist)
            .flat_map(|child| self.playlist_items(child, track_ids))
            .filter(|id| seen.insert(*id))
            .collect()
    }
}

/// The cloud does not send Apple Music's own persistent ids, so the cloud id stands in.
fn persistent_id(daap_id: u32) -> String {
    format!("{daap_id:016X}")
}

fn write_track(xml: &mut Xml, id: u32, track: &DaapTrack, outside_library: bool) {
    let no_tags = Default::default();
    let tags = track.tags.as_ref().unwrap_or(&no_tags);
    let is_apple_music = track.is_apple_music();
    let is_video = track.is_music_video();
    let kind = match track.file_format.as_str() {
        _ if is_video => "",
        _ if is_apple_music => "Apple Music AAC audio file",
        "mp3" => "MPEG audio file",
        "m4a" => "AAC audio file",
        "wav" => "WAV audio file",
        _ => "",
    };
    xml.open("dict");
    xml.integer("Track ID", id.into());
    xml.string("Name", &track.title);
    xml.string("Artist", &track.artist_name);
    xml.string("Album Artist", &track.album_artist);
    xml.string("Composer", &track.composer);
    xml.string("Album", &track.album_name);
    xml.string("Genre", &track.genre);
    xml.string("Kind", kind);
    xml.integer("Size", track.size_bytes);
    xml.integer("Total Time", track.duration_ms);
    xml.integer("Disc Number", track.disc_number.into());
    xml.integer("Disc Count", tags.disc_count.into());
    xml.integer("Track Number", track.track_number.into());
    xml.integer("Track Count", tags.track_count.into());
    xml.integer("Year", tags.year.into());
    xml.date("Date Modified", track.date_modified_unix as i64);
    xml.date("Date Added", track.date_added_unix as i64);
    xml.integer("Bit Rate", track.bit_rate.into());
    xml.integer("Sample Rate", track.sample_rate.into());
    xml.string("Comments", &tags.comment);
    xml.integer("Play Count", track.play_count.into());
    xml.date("Play Date UTC", track.last_played_unix as i64);
    xml.integer("Skip Count", track.skip_count.into());
    xml.date("Skip Date", track.last_skipped_unix as i64);
    xml.date("Release Date", track.release_date_unix);
    xml.integer("Rating", track.user_rating.into());
    xml.flag("Compilation", track.is_compilation);
    xml.flag("Loved", track.liked_state == 2);
    xml.flag("Favorited", track.liked_state == 2);
    xml.flag("Disliked", track.liked_state == 3);
    xml.text("Persistent ID", &persistent_id(id));
    xml.flag("Explicit", track.is_explicit);
    xml.string("Track Type", "Remote");
    xml.flag("Has Video", is_video);
    xml.flag("Music Video", is_video);
    xml.flag("Apple Music", is_apple_music);
    xml.flag("Playlist Only", outside_library);
    xml.close("dict");
}

fn write_playlist(
    xml: &mut Xml,
    playlist: &DaapContainer,
    parent: Option<&DaapContainer>,
    track_ids: &[u32],
) {
    xml.open("dict");
    xml.text("Name", &playlist.name);
    xml.text("Description", &playlist.description);
    xml.integer("Playlist ID", playlist.daap_id.into());
    xml.text("Playlist Persistent ID", &persistent_id(playlist.daap_id));
    if let Some(parent) = parent {
        xml.text("Parent Persistent ID", &persistent_id(parent.daap_id));
    }
    xml.flag("Folder", playlist.is_folder);
    write_playlist_items(xml, track_ids);
    xml.close("dict");
}

fn write_playlist_items(xml: &mut Xml, track_ids: &[u32]) {
    xml.flag("All Items", true);
    if track_ids.is_empty() {
        return;
    }
    xml.key("Playlist Items");
    xml.open("array");
    for id in track_ids {
        xml.open("dict");
        xml.integer("Track ID", (*id).into());
        xml.close("dict");
    }
    xml.close("array");
}

/// Writes one `<key>` and value per line, as Apple Music does. All but `text` leave out a
/// value that is not set.
#[derive(Default)]
struct Xml {
    out: String,
    depth: usize,
}

impl Xml {
    fn line(&mut self, line: &str) {
        self.out.extend(std::iter::repeat_n('\t', self.depth));
        self.out.push_str(line);
        self.out.push('\n');
    }

    fn open(&mut self, tag: &str) {
        self.line(&format!("<{tag}>"));
        self.depth += 1;
    }

    fn close(&mut self, tag: &str) {
        self.depth -= 1;
        self.line(&format!("</{tag}>"));
    }

    fn key(&mut self, key: &str) {
        self.line(&format!("<key>{key}</key>"));
    }

    fn text(&mut self, key: &str, value: &str) {
        let value = escape(value);
        self.line(&format!("<key>{key}</key><string>{value}</string>"));
    }

    fn string(&mut self, key: &str, value: &str) {
        if !value.is_empty() {
            self.text(key, value);
        }
    }

    fn integer(&mut self, key: &str, value: u64) {
        if value > 0 {
            self.line(&format!("<key>{key}</key><integer>{value}</integer>"));
        }
    }

    fn flag(&mut self, key: &str, value: bool) {
        if value {
            self.line(&format!("<key>{key}</key><true/>"));
        }
    }

    /// Whole seconds only: other plist readers refuse a fraction.
    fn date(&mut self, key: &str, unix_seconds: i64) {
        if unix_seconds == 0 {
            return;
        }
        let distance = Duration::from_secs(unix_seconds.unsigned_abs());
        let date = if unix_seconds > 0 {
            SystemTime::UNIX_EPOCH + distance
        } else {
            SystemTime::UNIX_EPOCH - distance
        };
        let date = plist::Date::from(date).to_xml_format();
        self.line(&format!("<key>{key}</key><date>{date}</date>"));
    }
}

/// XML 1.0 has no way to write most control characters, so they are dropped.
fn escape(value: &str) -> String {
    let mut out = String::with_capacity(value.len());
    for c in value.chars() {
        match c {
            '&' => out.push_str("&#38;"),
            '<' => out.push_str("&#60;"),
            '>' => out.push_str("&#62;"),
            '\r' => out.push_str("&#13;"),
            '\n' | '\t' => out.push(c),
            c if c.is_control() || matches!(c, '\u{fffe}' | '\u{ffff}') => {}
            c => out.push(c),
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::DaapSongTags;
    use plist::{Dictionary, Value};

    fn track(daap_id: u32, title: &str) -> DaapTrack {
        DaapTrack {
            daap_id,
            title: title.into(),
            ..Default::default()
        }
    }

    fn playlist(daap_id: u32, parent_id: u32, name: &str, tracks: &[DaapTrack]) -> DaapContainer {
        DaapContainer {
            daap_id,
            parent_id,
            name: name.into(),
            item_tracks: tracks.to_vec(),
            ..Default::default()
        }
    }

    fn parse(export: &DaapLibraryExport) -> Dictionary {
        let xml = export.to_xml("1.2.3", 1_798_287_993);
        Value::from_reader_xml(xml.as_bytes())
            .unwrap()
            .into_dictionary()
            .unwrap()
    }

    fn playlists(library: &Dictionary) -> Vec<&Dictionary> {
        let list = library["Playlists"].as_array().unwrap();
        list.iter().map(|p| p.as_dictionary().unwrap()).collect()
    }

    fn item_ids(playlist: &Dictionary) -> Vec<u64> {
        let Some(items) = playlist.get("Playlist Items") else {
            return Vec::new();
        };
        let items = items.as_array().unwrap().iter();
        items
            .map(|i| {
                i.as_dictionary().unwrap()["Track ID"]
                    .as_unsigned_integer()
                    .unwrap()
            })
            .collect()
    }

    #[test]
    fn writes_a_track_on_the_same_lines_as_apple_music() {
        let song = DaapTrack {
            artist_name: "Bain & <Wolfkind>".into(),
            cloud_match: 8,
            duration_ms: 182_200,
            track_number: 3,
            date_added_unix: 1_724_587_339,
            play_count: 2,
            last_played_unix: 1_724_587_286,
            liked_state: 2,
            release_date_unix: -157_737_600,
            tags: Some(DaapSongTags {
                year: 1995,
                ..Default::default()
            }),
            ..track(21672, "Laugh\u{1}able")
        };
        let export = DaapLibraryExport {
            tracks: vec![song],
            playlists: Vec::new(),
        };
        let xml = export.to_xml("1.2.3", 1);
        let expected = "\t\t<key>21672</key>
\t\t<dict>
\t\t\t<key>Track ID</key><integer>21672</integer>
\t\t\t<key>Name</key><string>Laughable</string>
\t\t\t<key>Artist</key><string>Bain &#38; &#60;Wolfkind&#62;</string>
\t\t\t<key>Kind</key><string>Apple Music AAC audio file</string>
\t\t\t<key>Total Time</key><integer>182200</integer>
\t\t\t<key>Track Number</key><integer>3</integer>
\t\t\t<key>Year</key><integer>1995</integer>
\t\t\t<key>Date Added</key><date>2024-08-25T12:02:19Z</date>
\t\t\t<key>Play Count</key><integer>2</integer>
\t\t\t<key>Play Date UTC</key><date>2024-08-25T12:01:26Z</date>
\t\t\t<key>Release Date</key><date>1965-01-01T08:00:00Z</date>
\t\t\t<key>Loved</key><true/>
\t\t\t<key>Favorited</key><true/>
\t\t\t<key>Persistent ID</key><string>00000000000054A8</string>
\t\t\t<key>Track Type</key><string>Remote</string>
\t\t\t<key>Apple Music</key><true/>
\t\t</dict>
";
        assert!(xml.contains(expected), "{xml}");
    }

    #[test]
    fn songs_outside_the_library_are_added_as_playlist_only() {
        let kept = DaapTrack {
            is_playlist_only: true,
            ..track(11, "Kept in a playlist")
        };
        let from_store = |id, title| DaapTrack {
            adam_id: id,
            cloud_match: 8,
            ..track(0, title)
        };
        let added = DaapTrack {
            subscription_adam_id: 600,
            cloud_match: 8,
            ..track(12, "Added")
        };
        let without_id = DaapTrack {
            cloud_match: 8,
            ..track(14, "No store id")
        };
        let library = parse(&DaapLibraryExport {
            tracks: vec![track(10, "Owned"), kept.clone(), added, without_id],
            playlists: vec![
                playlist(70, 0, "Mine", &[kept, track(10, ""), track(10, "")]),
                playlist(
                    71,
                    0,
                    "Theirs",
                    &[from_store(500, "New"), from_store(600, ""), track(13, "")],
                ),
                playlist(72, 0, "Also theirs", &[from_store(500, "New")]),
            ],
        });
        let lists = playlists(&library);
        assert_eq!(item_ids(lists[0]), [10, 12, 14]);
        assert_eq!(item_ids(lists[1]), [11, 10, 10]);
        assert_eq!(item_ids(lists[2]), [73, 12]);
        assert_eq!(item_ids(lists[3]), [73]);

        let tracks = library["Tracks"].as_dictionary().unwrap();
        assert_eq!(tracks.len(), 5);
        let outside = |id: &str| {
            let track = tracks[id].as_dictionary().unwrap();
            track.contains_key("Playlist Only")
        };
        assert!(!outside("10") && !outside("12"));
        assert!(outside("11") && outside("73"));
    }

    #[test]
    fn folders_come_before_their_playlists_and_list_every_track_once() {
        let songs = [track(10, "A"), track(11, "B")];
        let folder = DaapContainer {
            is_folder: true,
            ..playlist(80, 0, "Folder", &[])
        };
        let library = parse(&DaapLibraryExport {
            tracks: songs.to_vec(),
            playlists: vec![
                playlist(70, 80, "First", &songs[..1]),
                playlist(71, 80, "Second", &songs),
                folder,
            ],
        });
        let lists = playlists(&library);
        let names: Vec<_> = lists
            .iter()
            .map(|p| p["Name"].as_string().unwrap())
            .collect();
        assert_eq!(names, ["Library", "Folder", "First", "Second"]);
        assert_eq!(item_ids(lists[1]), [10, 11]);
        assert!(!lists[1].contains_key("Parent Persistent ID"));
        for child in &lists[2..] {
            assert_eq!(
                child["Parent Persistent ID"].as_string(),
                Some("0000000000000050")
            );
        }
    }
}
