use super::dmap;
use super::mutations::{
    build_item_edit_dmap, open_session_and_db, parse_mutation_response, unix_timestamp_u32,
};
use crate::client::AppleStoreError;
use crate::ffi::{aauth_client, aauth_store_session};
use serde::{Deserialize, Serialize};

const SONG_TAGS_META: &str = "dmap.itemid,dmap.itemname,daap.songartist,daap.songalbum,daap.songalbumartist,daap.songgenre,daap.songcomposer,daap.songcomment,daap.songyear,daap.songtracknumber,daap.songtrackcount,daap.songdiscnumber,daap.songdisccount,daap.songcompilation";

/// The tags of one library song that the user can edit. Numbers use 0 for "not set".
/// JSON may leave out the tags that a synced library does not keep.
#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct DaapSongTags {
    pub title: String,
    pub artist: String,
    pub album: String,
    #[serde(default)]
    pub album_artist: String,
    pub genre: String,
    pub composer: String,
    #[serde(default)]
    pub comment: String,
    #[serde(default)]
    pub year: u16,
    pub track_number: u16,
    #[serde(default)]
    pub track_count: u16,
    pub disc_number: u16,
    #[serde(default)]
    pub disc_count: u16,
    pub compilation: bool,
}

/// One song's tags as loaded and as they should become.
#[derive(Debug, Clone)]
pub struct DaapSongTagsEdit {
    pub daap_id: u32,
    pub original: DaapSongTags,
    pub edited: DaapSongTags,
}

impl DaapSongTags {
    fn atoms(&self) -> [([u8; 4], Vec<u8>); 13] {
        let text = |value: &str| value.as_bytes().to_vec();
        let number = |value: u16| value.to_be_bytes().to_vec();
        [
            (*b"minm", text(&self.title)),
            (*b"asar", text(&self.artist)),
            (*b"asal", text(&self.album)),
            (*b"asaa", text(&self.album_artist)),
            (*b"asgn", text(&self.genre)),
            (*b"ascp", text(&self.composer)),
            (*b"ascm", text(&self.comment)),
            (*b"asyr", number(self.year)),
            (*b"astn", number(self.track_number)),
            (*b"astc", number(self.track_count)),
            (*b"asdn", number(self.disc_number)),
            (*b"asdc", number(self.disc_count)),
            (*b"asco", vec![u8::from(self.compilation)]),
        ]
    }

    /// Apple leaves out tags that were never set, so an absent tag reads as empty.
    pub(super) fn from_item(item: &[u8]) -> Result<Self, AppleStoreError> {
        let field = |tag: [u8; 4]| {
            dmap::iter_atoms(item)
                .find(|(found, _)| *found == tag)
                .map(|(_, value)| value)
        };
        let invalid = |tag: [u8; 4]| {
            AppleStoreError::Store(format!(
                "DAAP song tags response has an invalid '{}'",
                String::from_utf8_lossy(&tag)
            ))
        };
        let text = |tag: [u8; 4]| {
            String::from_utf8(field(tag).unwrap_or_default().to_vec()).map_err(|_| invalid(tag))
        };
        let number = |tag: [u8; 4]| match field(tag) {
            None => Ok(0),
            Some(value) => dmap::decode_uint(value)
                .and_then(|value| u16::try_from(value).ok())
                .ok_or_else(|| invalid(tag)),
        };
        if field(*b"minm").is_none() {
            return Err(invalid(*b"minm"));
        }
        Ok(Self {
            title: text(*b"minm")?,
            artist: text(*b"asar")?,
            album: text(*b"asal")?,
            album_artist: text(*b"asaa")?,
            genre: text(*b"asgn")?,
            composer: text(*b"ascp")?,
            comment: text(*b"ascm")?,
            year: number(*b"asyr")?,
            track_number: number(*b"astn")?,
            track_count: number(*b"astc")?,
            disc_number: number(*b"asdn")?,
            disc_count: number(*b"asdc")?,
            compilation: number(*b"asco")? != 0,
        })
    }
}

fn find_item(data: &[u8], daap_id: u32) -> Option<&[u8]> {
    dmap::iter_atoms(data).find_map(|(tag, payload)| {
        if &tag == b"mlit" {
            let id = dmap::parse_u32_recursive(payload, *b"miid");
            return (id == Some(daap_id)).then_some(payload);
        }
        dmap::is_container(tag)
            .then(|| find_item(payload, daap_id))
            .flatten()
    })
}

fn parse_song_tags(body: &[u8], daap_id: u32) -> Result<DaapSongTags, AppleStoreError> {
    let item = find_item(body, daap_id).ok_or_else(|| {
        AppleStoreError::Store(format!("DAAP song {daap_id} not found in cloud library"))
    })?;
    DaapSongTags::from_item(item)
}

fn build_song_tags_url(base_url: &str, db_id: u32, session_id: u32, daap_id: u32) -> String {
    format!(
        "{base_url}/databases/{db_id}/items?session-id={session_id}&meta={SONG_TAGS_META}&query=%27dmap.itemid:{daap_id}%27"
    )
}

/// The song's `miid` and changed tags. `None` when nothing changed. Omitted tags keep their
/// value on Apple's side.
fn build_song_edit(edit: &DaapSongTagsEdit) -> Option<Vec<u8>> {
    let mut mlit = Vec::new();
    dmap::push_atom(&mut mlit, b"miid", &edit.daap_id.to_be_bytes());
    let id_only = mlit.len();
    for ((tag, before), (_, after)) in edit.original.atoms().iter().zip(edit.edited.atoms()) {
        if *before != after {
            dmap::push_atom(&mut mlit, tag, &after);
        }
    }
    (mlit.len() > id_only).then_some(mlit)
}

/// Whether the reply to an edit request says that this song was saved.
fn is_saved(reply: &[u8], daap_id: u32) -> bool {
    find_item(reply, daap_id).and_then(|item| dmap::parse_u32_recursive(item, *b"mstt"))
        == Some(200)
}

/// Reads the tags of each song, in the order of `daap_ids`. Calls `on_song` after each
/// one and stops with an error when it returns false.
pub(crate) fn fetch_song_tags(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    daap_ids: &[u32],
    on_song: &mut dyn FnMut(u32, &DaapSongTags) -> bool,
) -> Result<Vec<DaapSongTags>, AppleStoreError> {
    let (daap, db_id, _) = open_session_and_db(client, session)?;
    daap_ids
        .iter()
        .map(|&id| {
            // Apple answers only the first ID of a query that names several.
            let url = build_song_tags_url(daap.base_url(), db_id, daap.session_id(), id);
            let tags = parse_song_tags(&daap.get(&url, "DAAP song tags")?, id)?;
            if !on_song(id, &tags) {
                return Err(AppleStoreError::Store("cancelled".into()));
            }
            Ok(tags)
        })
        .collect()
}

/// Saves the edits that change something, all in one request. Calls `on_saved` with the
/// DAAP ID of each saved song, also when Apple rejects others.
pub(crate) fn edit_song_tags(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    edits: &[DaapSongTagsEdit],
    on_saved: &mut dyn FnMut(u32),
) -> Result<(), AppleStoreError> {
    let (changed, items): (Vec<_>, Vec<_>) = edits
        .iter()
        .filter_map(|edit| Some((edit, build_song_edit(edit)?)))
        .unzip();
    if items.is_empty() {
        return Ok(());
    }
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let url = format!(
        "{}/databases/{db_id}/items/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_item_edit_dmap(2, revision, unix_timestamp_u32(), &items);
    let (status, reply) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &reply, "DAAP song tags edit")?;
    let mut rejected = Vec::new();
    for edit in changed {
        if is_saved(&reply, edit.daap_id) {
            on_saved(edit.daap_id);
        } else {
            rejected.push(edit.original.title.as_str());
        }
    }
    if rejected.is_empty() {
        return Ok(());
    }
    Err(AppleStoreError::Store(format!(
        "Apple did not save: {}",
        rejected.join(", ")
    )))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn atom(tag: &[u8; 4], payload: &[u8]) -> Vec<u8> {
        let mut out = Vec::new();
        dmap::push_atom(&mut out, tag, payload);
        out
    }

    fn response(skip: Option<&[u8; 4]>) -> Vec<u8> {
        let fields: [(&[u8; 4], &[u8]); 14] = [
            (b"miid", &[0, 0, 0, 77]),
            (b"minm", "Café ".as_bytes()),
            (b"asar", b"Air"),
            (b"asal", b"Moon Safari"),
            (b"asaa", b""),
            (b"asgn", b"Electronic"),
            (b"ascp", b""),
            (b"ascm", b"line 1\nline 2"),
            (b"asyr", &[0x07, 0xCE]),
            (b"astn", &[0, 3]),
            (b"astc", &[0, 10]),
            (b"asdn", &[0, 1]),
            (b"asdc", &[0, 0]),
            (b"asco", &[1]),
        ];
        let item: Vec<u8> = fields
            .iter()
            .filter(|(tag, _)| Some(*tag) != skip)
            .flat_map(|(tag, value)| atom(tag, value))
            .collect();
        atom(b"adbs", &atom(b"mlcl", &atom(b"mlit", &item)))
    }

    #[test]
    fn reads_every_tag_of_the_requested_song() {
        let tags = parse_song_tags(&response(None), 77).unwrap();
        assert_eq!(
            tags,
            DaapSongTags {
                title: "Café ".into(),
                artist: "Air".into(),
                album: "Moon Safari".into(),
                genre: "Electronic".into(),
                comment: "line 1\nline 2".into(),
                year: 1998,
                track_number: 3,
                track_count: 10,
                disc_number: 1,
                compilation: true,
                ..Default::default()
            }
        );
    }

    #[test]
    fn an_absent_tag_reads_as_empty_but_a_title_is_required() {
        let tags = parse_song_tags(&response(Some(b"ascm")), 77).unwrap();
        assert_eq!(tags.comment, "");
        assert_eq!(tags.year, 1998);
        let untitled = parse_song_tags(&response(Some(b"minm")), 77).unwrap_err();
        assert!(untitled.to_string().contains("minm"), "{untitled}");
        assert!(parse_song_tags(&response(None), 78).is_err());
    }

    #[test]
    fn sends_only_changed_tags_and_clears_emptied_ones() {
        let original = parse_song_tags(&response(None), 77).unwrap();
        let edited = DaapSongTags {
            title: "Sexy Boy".into(),
            comment: String::new(),
            year: 0,
            compilation: false,
            ..original.clone()
        };
        let edit = |edited: &DaapSongTags| DaapSongTagsEdit {
            daap_id: 77,
            original: original.clone(),
            edited: edited.clone(),
        };
        let mlit = [
            atom(b"miid", &[0, 0, 0, 77]),
            atom(b"minm", b"Sexy Boy"),
            atom(b"ascm", b""),
            atom(b"asyr", &[0, 0]),
            atom(b"asco", &[0]),
        ]
        .concat();
        assert_eq!(build_song_edit(&edit(&edited)), Some(mlit));
        assert_eq!(build_song_edit(&edit(&original)), None);
    }

    #[test]
    fn a_rejected_song_does_not_hide_the_saved_ones() {
        let song = |id: u8, status: u32| {
            let item = [
                atom(b"miid", &[0, 0, 0, id]),
                atom(b"mstt", &status.to_be_bytes()),
            ];
            atom(b"mlit", &item.concat())
        };
        let songs = [song(1, 200), song(2, 500), song(3, 200)].concat();
        let reply = [atom(b"mstt", &200_u32.to_be_bytes()), atom(b"mlcl", &songs)].concat();
        let reply = atom(b"mebp", &reply);
        assert_eq!(
            [1, 2, 3, 4].map(|id| is_saved(&reply, id)),
            [true, false, true, false]
        );
    }
}
