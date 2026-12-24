//! Compact, read-only storage for the library's albums and artists.

use crate::models::LockupItem;
use crate::pool::{FileBacked, Pool, PoolBuilder};
use bytemuck::NoUninit;

/// A list of cards at a fraction of the memory of a `Vec<LockupItem>`: text is stored once however
/// many cards use it, and long lists sit in temporary files the system can page out.
/// To change it, take `to_vec()` and build a new one.
#[derive(Default)]
pub struct LockupList {
    texts: Pool<u8>,
    rows: FileBacked<Row>,
}

/// One card of a [`LockupList`]. Cheap to copy; `to_item` makes a standalone `LockupItem`.
#[derive(Clone, Copy)]
pub struct Lockup<'a> {
    list: &'a LockupList,
    row: &'a Row,
}

/// `u32` values are ids into `texts`; `children` is JSON, empty for a card without any.
#[derive(Clone, Copy, NoUninit)]
#[repr(C)]
struct Row {
    date_added_unix: u64,
    collaboration_invite_expiration: u64,
    id: u32,
    kind: u32,
    title: u32,
    subtitle: u32,
    eyebrow: u32,
    description: u32,
    artwork_url: u32,
    hero_artwork_url: u32,
    video_url: u32,
    video_url_mobile: u32,
    route_path: u32,
    aspect_ratio: u32,
    bg_color: u32,
    gradient_color: u32,
    text_color: u32,
    share_url: u32,
    catalog_id: u32,
    follow_state: u32,
    classical_url: u32,
    lyrics_snippet: u32,
    collaboration_invite_url: u32,
    collaboration_invite_type: u32,
    concert_start_iso: u32,
    concert_timezone: u32,
    children: u32,
    is_explicit: bool,
    hide_title: bool,
    show_legibility_gradient: bool,
    in_library: bool,
    is_favorited: bool,
    is_folder: bool,
    can_edit: bool,
    is_public: bool,
    has_collaboration: bool,
    is_collaborative_host: bool,
    is_favorite_songs: bool,
    is_verified: bool,
    is_compilation: bool,
    // `NoUninit` rejects implicit padding.
    _padding: [u8; 7],
}

impl LockupList {
    pub fn len(&self) -> usize {
        self.rows.len()
    }

    pub fn is_empty(&self) -> bool {
        self.rows.is_empty()
    }

    pub fn iter(&self) -> impl ExactSizeIterator<Item = Lockup<'_>> {
        self.rows.iter().map(|row| Lockup { list: self, row })
    }

    pub fn to_vec(&self) -> Vec<LockupItem> {
        self.iter().map(|lockup| lockup.to_item()).collect()
    }
}

impl<'a> Lockup<'a> {
    pub fn id(&self) -> &'a str {
        self.list.texts.text(self.row.id)
    }

    pub fn catalog_id(&self) -> &'a str {
        self.list.texts.text(self.row.catalog_id)
    }

    pub fn title(&self) -> &'a str {
        self.list.texts.text(self.row.title)
    }

    pub fn subtitle(&self) -> &'a str {
        self.list.texts.text(self.row.subtitle)
    }

    pub fn artwork_url(&self) -> &'a str {
        self.list.texts.text(self.row.artwork_url)
    }

    pub fn bg_color(&self) -> &'a str {
        self.list.texts.text(self.row.bg_color)
    }

    pub fn to_item(&self) -> LockupItem {
        let Self { list, row } = self;
        let text = |id| list.texts.text(id).to_owned();
        let children = list.texts.text(row.children);
        LockupItem {
            id: text(row.id),
            kind: text(row.kind),
            title: text(row.title),
            subtitle: text(row.subtitle),
            eyebrow: text(row.eyebrow),
            description: text(row.description),
            artwork_url: text(row.artwork_url),
            hero_artwork_url: text(row.hero_artwork_url),
            video_url: text(row.video_url),
            video_url_mobile: text(row.video_url_mobile),
            route_path: text(row.route_path),
            is_explicit: row.is_explicit,
            aspect_ratio: text(row.aspect_ratio),
            bg_color: text(row.bg_color),
            hide_title: row.hide_title,
            gradient_color: text(row.gradient_color),
            text_color: text(row.text_color),
            show_legibility_gradient: row.show_legibility_gradient,
            share_url: text(row.share_url),
            catalog_id: text(row.catalog_id),
            in_library: row.in_library,
            is_favorited: row.is_favorited,
            is_folder: row.is_folder,
            can_edit: row.can_edit,
            is_public: row.is_public,
            has_collaboration: row.has_collaboration,
            is_collaborative_host: row.is_collaborative_host,
            collaboration_invite_url: text(row.collaboration_invite_url),
            collaboration_invite_type: row.collaboration_invite_type,
            collaboration_invite_expiration: row.collaboration_invite_expiration,
            is_favorite_songs: row.is_favorite_songs,
            follow_state: text(row.follow_state),
            is_verified: row.is_verified,
            is_compilation: row.is_compilation,
            classical_url: text(row.classical_url),
            lyrics_snippet: text(row.lyrics_snippet),
            date_added_unix: row.date_added_unix,
            concert_start_iso: text(row.concert_start_iso),
            concert_timezone: text(row.concert_timezone),
            children: if children.is_empty() {
                Vec::new()
            } else {
                serde_json::from_str(children).expect("children were written by this module")
            },
        }
    }
}

impl std::fmt::Debug for LockupList {
    fn fmt(&self, f: &mut std::fmt::Formatter<'_>) -> std::fmt::Result {
        f.debug_struct("LockupList")
            .field("len", &self.len())
            .finish_non_exhaustive()
    }
}

impl From<&[LockupItem]> for LockupList {
    fn from(items: &[LockupItem]) -> Self {
        let mut texts = PoolBuilder::<u8>::default();
        let rows = items
            .iter()
            .map(|item| {
                // Destructured in full so a new `LockupItem` field cannot be forgotten here.
                let LockupItem {
                    id,
                    kind,
                    title,
                    subtitle,
                    eyebrow,
                    description,
                    artwork_url,
                    hero_artwork_url,
                    video_url,
                    video_url_mobile,
                    route_path,
                    is_explicit,
                    aspect_ratio,
                    bg_color,
                    hide_title,
                    gradient_color,
                    text_color,
                    show_legibility_gradient,
                    share_url,
                    catalog_id,
                    in_library,
                    is_favorited,
                    is_folder,
                    can_edit,
                    is_public,
                    has_collaboration,
                    is_collaborative_host,
                    collaboration_invite_url,
                    collaboration_invite_type,
                    collaboration_invite_expiration,
                    is_favorite_songs,
                    follow_state,
                    is_verified,
                    is_compilation,
                    classical_url,
                    lyrics_snippet,
                    date_added_unix,
                    concert_start_iso,
                    concert_timezone,
                    children,
                } = item;
                let mut text = |text: &str| texts.add(text.as_bytes());
                Row {
                    date_added_unix: *date_added_unix,
                    collaboration_invite_expiration: *collaboration_invite_expiration,
                    id: text(id),
                    kind: text(kind),
                    title: text(title),
                    subtitle: text(subtitle),
                    eyebrow: text(eyebrow),
                    description: text(description),
                    artwork_url: text(artwork_url),
                    hero_artwork_url: text(hero_artwork_url),
                    video_url: text(video_url),
                    video_url_mobile: text(video_url_mobile),
                    route_path: text(route_path),
                    aspect_ratio: text(aspect_ratio),
                    bg_color: text(bg_color),
                    gradient_color: text(gradient_color),
                    text_color: text(text_color),
                    share_url: text(share_url),
                    catalog_id: text(catalog_id),
                    follow_state: text(follow_state),
                    classical_url: text(classical_url),
                    lyrics_snippet: text(lyrics_snippet),
                    collaboration_invite_url: text(collaboration_invite_url),
                    collaboration_invite_type: *collaboration_invite_type,
                    concert_start_iso: text(concert_start_iso),
                    concert_timezone: text(concert_timezone),
                    children: if children.is_empty() {
                        text("")
                    } else {
                        text(&serde_json::to_string(children).expect("cards serialize to JSON"))
                    },
                    is_explicit: *is_explicit,
                    hide_title: *hide_title,
                    show_legibility_gradient: *show_legibility_gradient,
                    in_library: *in_library,
                    is_favorited: *is_favorited,
                    is_folder: *is_folder,
                    can_edit: *can_edit,
                    is_public: *is_public,
                    has_collaboration: *has_collaboration,
                    is_collaborative_host: *is_collaborative_host,
                    is_favorite_songs: *is_favorite_songs,
                    is_verified: *is_verified,
                    is_compilation: *is_compilation,
                    _padding: [0; 7],
                }
            })
            .collect();
        Self {
            texts: texts.finish(),
            rows: FileBacked::new(rows),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Every field set, so a field dropped or swapped on the way through shows up.
    fn full_item(n: usize) -> LockupItem {
        let text = |field: &str| format!("{field}-{n}-ż東");
        LockupItem {
            id: text("id"),
            kind: text("kind"),
            title: text("title"),
            subtitle: text("subtitle"),
            eyebrow: text("eyebrow"),
            description: text("description"),
            artwork_url: text("artwork_url"),
            hero_artwork_url: text("hero_artwork_url"),
            video_url: text("video_url"),
            video_url_mobile: text("video_url_mobile"),
            route_path: text("route_path"),
            is_explicit: n.is_multiple_of(2),
            aspect_ratio: text("aspect_ratio"),
            bg_color: text("bg_color"),
            hide_title: n.is_multiple_of(3),
            gradient_color: text("gradient_color"),
            text_color: text("text_color"),
            show_legibility_gradient: n.is_multiple_of(4),
            share_url: text("share_url"),
            catalog_id: text("catalog_id"),
            in_library: n.is_multiple_of(5),
            is_favorited: n.is_multiple_of(6),
            is_folder: n.is_multiple_of(7),
            can_edit: n.is_multiple_of(8),
            is_public: n.is_multiple_of(9),
            has_collaboration: n.is_multiple_of(10),
            is_collaborative_host: n.is_multiple_of(14),
            collaboration_invite_url: text("collaboration_invite_url"),
            collaboration_invite_type: n as u32 + 1,
            collaboration_invite_expiration: n as u64 + 5,
            is_favorite_songs: n.is_multiple_of(11),
            follow_state: text("follow_state"),
            is_verified: n.is_multiple_of(12),
            is_compilation: n.is_multiple_of(13),
            classical_url: text("classical_url"),
            lyrics_snippet: text("lyrics_snippet"),
            date_added_unix: n as u64 + 3,
            concert_start_iso: text("concert_start_iso"),
            concert_timezone: text("concert_timezone"),
            children: vec![LockupItem {
                id: text("child"),
                ..Default::default()
            }],
        }
    }

    #[test]
    fn keeps_every_field_of_every_card_in_order() {
        let mut items: Vec<LockupItem> = (0..2000).map(full_item).collect();
        items.insert(3, LockupItem::default());
        let list = LockupList::from(items.as_slice());
        assert_eq!(list.len(), items.len());
        assert_eq!(list.to_vec(), items);
        for (lockup, item) in list.iter().zip(&items) {
            assert_eq!(lockup.id(), item.id);
            assert_eq!(lockup.catalog_id(), item.catalog_id);
            assert_eq!(lockup.title(), item.title);
            assert_eq!(lockup.subtitle(), item.subtitle);
            assert_eq!(lockup.artwork_url(), item.artwork_url);
            assert_eq!(lockup.bg_color(), item.bg_color);
        }
    }
}
