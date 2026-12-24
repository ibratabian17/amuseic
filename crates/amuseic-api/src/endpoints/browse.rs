use super::catalog::fetch_station_next_tracks;
use super::mapping::{
    artwork_from_value, attr_str, bg_color_and_dark, detail_static_artwork,
    editorial_artwork_from_value, editorial_video_from_value, editorial_video_with_preview,
    format_bg_hex, hero_card_artwork_from_value, i18n_for_lang, local_timezone_offset,
    lockup_artwork_from_value, lockup_from_value, track_with_catalog_fallback,
};
use crate::client::{AmpClient, ApiError};
use crate::query::AmpQuery;
use amuseic_core::artwork::{ArtworkFormat, format_artwork_url};
use amuseic_core::models::{LockupItem, PageData, ShelfSection, TrackItem};
use amuseic_core::resource_map::{ResourceMapper, extract_data_identifiers};
use serde_json::Value;

pub async fn fetch_new_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
) -> Result<PageData, ApiError> {
    let body = fetch_grouping(client, sf, lang, "music").await?;
    let shelves = parse_grouping_shelves(&body);
    let i18n = i18n_for_lang(lang);
    Ok(PageData {
        title: i18n.t("ASE.Web.Music.New.Pageheader", &[]),
        shelves,
        ..Default::default()
    })
}

pub async fn fetch_radio_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
) -> Result<PageData, ApiError> {
    let body = fetch_grouping(client, sf, lang, "radio").await?;
    let mut shelves = parse_grouping_shelves(&body);
    if client.has_user_token().await
        && let Ok(recent_body) =
            crate::extended_endpoints::fetch_recent_radio_stations(client, lang).await
    {
        let mapper = ResourceMapper::from_response(&recent_body);
        let items: Vec<LockupItem> = extract_data_identifiers(&recent_body)
            .into_iter()
            .filter_map(|ident| {
                let res = mapper.resource(&ident.id, &ident.resource_type)?;
                Some(lockup_from_value(res))
            })
            .collect();
        if !items.is_empty() {
            shelves.insert(
                0,
                ShelfSection {
                    id: "radio-recently-played".into(),
                    title: "Recently Played".into(),
                    kind: "lockup".into(),
                    items,
                    tracks: Vec::new(),
                    ..Default::default()
                },
            );
        }
    }
    let i18n = i18n_for_lang(lang);
    Ok(PageData {
        title: i18n.t("ASE.Web.Music.Radio.Pageheader", &[]),
        shelves,
        ..Default::default()
    })
}

pub async fn fetch_grouping_by_id(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    id: &str,
) -> Result<PageData, ApiError> {
    let tabs = if client.has_user_token().await {
        "subscriber"
    } else {
        "nonsubscriber"
    };
    let q = AmpQuery::new(lang)
        .param("omit[resource:artists]", "autos")
        .param("include[groupings]", "curator")
        .param("include[editorial-elements]", "children,contents,room")
        .param("include[songs]", "artists,albums")
        .param("include[music-videos]", "artists")
        .param("include[albums]", "artists")
        .param("fields[artists]", "name,url,artwork,editorialArtwork,genreNames,plainEditorialNotes")
        .param("fields[albums]", "name,url,artwork,editorialArtwork,genreNames,artistName,trackCount,contentRating,plainEditorialNotes")
        .param("tabs", tabs)
        .set_art_url(&["c", "f"])
        .add_to_set("extend", &["editorialArtwork", "artistUrl", "plainEditorialNotes"]);

    let body = client
        .get_edge_json(&format!("/v1/editorial/{sf}/groupings/{id}"), &q)
        .await?;
    let mapper = ResourceMapper::from_response(&body);
    let title = mapper
        .resources_for_type("groupings")
        .into_iter()
        .next()
        .map(|g| attr_str(g, "name"))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "Browse".into());
    let shelves = parse_grouping_shelves(&body);
    Ok(PageData {
        title,
        shelves,
        ..Default::default()
    })
}

pub async fn fetch_curator(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    id: &str,
) -> Result<PageData, ApiError> {
    let q = AmpQuery::new(lang)
        .param("ids[curators]", id)
        .param("ids[apple-curators]", id)
        .param("include", "grouping,playlists")
        .param("extend[apple-curators]", "playlistCount")
        .param("extend[curators]", "playlistCount")
        .param(
            "fields[albums]",
            "artistName,artistUrl,artwork,contentRating,editorialArtwork,name,playParams,releaseDate,url",
        )
        .add_to_set("extend", &["editorialArtwork"]);

    let body = client.get_json(&format!("/v1/catalog/{sf}"), &q).await?;
    let mapper = ResourceMapper::from_response(&body);
    let curator = super::mapping::primary_resource_with_types(
        &body,
        &mapper,
        &["apple-curators", "curators"],
    );

    let title = curator
        .map(|c| {
            let kind = attr_str(c, "kind");
            if kind == "Show" {
                attr_str(c, "name")
            } else {
                let short = attr_str(c, "shortName");
                if !short.is_empty() {
                    short
                } else {
                    attr_str(c, "name")
                }
            }
        })
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "Curator".into());

    let mut shelves = parse_grouping_shelves(&body);

    if shelves.is_empty()
        && let Some(gid) = curator
            .and_then(|c| c.pointer("/relationships/grouping/data/0/id"))
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
        && let Ok(gp) = fetch_grouping_by_id(client, sf, lang, gid).await
    {
        shelves = gp.shelves;
    }

    if shelves.is_empty()
        && let Some(c) = curator
    {
        let playlists: Vec<LockupItem> = mapper
            .related(c, "playlists")
            .into_iter()
            .map(lockup_from_value)
            .filter(|l| !l.title.is_empty())
            .collect();
        if !playlists.is_empty() {
            let i18n = i18n_for_lang(lang);
            shelves.push(ShelfSection {
                id: format!("curator-playlists-{id}"),
                title: i18n.t("ASE.Web.Music.Library.Playlists", &[]),
                kind: "lockup".into(),
                items: playlists,
                ..Default::default()
            });
        }
    }

    let artwork_url = curator
        .map(|c| lockup_artwork_from_value(c, "curators"))
        .unwrap_or_default();
    let editorial_notes = curator
        .and_then(|c| {
            c.pointer("/attributes/editorialNotes/standard")
                .or_else(|| c.pointer("/attributes/editorialNotes/short"))
                .and_then(Value::as_str)
        })
        .unwrap_or("")
        .to_owned();
    let share_url = curator.map(|c| attr_str(c, "url")).unwrap_or_default();
    let subtitle = curator
        .map(|c| attr_str(c, "kind"))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "Curator".into());

    Ok(PageData {
        title,
        subtitle,
        artwork_url,
        editorial_notes,
        resource_id: id.to_owned(),
        resource_kind: "curators".into(),
        share_url,
        shelves,
        ..Default::default()
    })
}

pub async fn fetch_station_detail(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    id: &str,
) -> Result<PageData, ApiError> {
    let q = AmpQuery::new(lang)
        .param("include", "radio-show,events,curator")
        .param("meta[stations]", "inflectionPoints")
        .param("extend[stations]", "airTime,supportsAirTimeUpdates")
        .set_art_url(&["c", "f"])
        .add_to_set("extend", &["editorialArtwork", "editorialVideo"]);
    let body = client
        .get_json(&format!("/v1/catalog/{sf}/stations/{id}"), &q)
        .await?;
    let mapper = ResourceMapper::from_response(&body);
    let station = super::mapping::primary_resource(
        &body,
        &mapper,
        format!("/v1/catalog/{sf}/stations/{id}"),
    )?;

    let (bg_color, is_dark_ambient) = bg_color_and_dark(station);
    let video_url =
        editorial_video_from_value(station, &["motionDetailSquare"]).unwrap_or_default();
    let video_url_mobile =
        editorial_video_from_value(station, &["motionDetailTall", "motionDetailSquare"])
            .unwrap_or_default();
    let is_live = station
        .pointer("/attributes/isLive")
        .and_then(Value::as_bool)
        .unwrap_or(false);

    let mut shelves = Vec::new();
    let event_items: Vec<LockupItem> = mapper
        .related(station, "events")
        .into_iter()
        .filter_map(|ev| {
            let l = lockup_from_value(ev);
            if l.title.is_empty() { None } else { Some(l) }
        })
        .collect();
    if !event_items.is_empty() {
        shelves.push(ShelfSection {
            id: format!("station-events-{id}"),
            title: "Schedule & Episodes".into(),
            kind: "lockup".into(),
            items: event_items,
            tracks: Vec::new(),
            ..Default::default()
        });
    }
    let show_items: Vec<LockupItem> = mapper
        .related(station, "radio-show")
        .into_iter()
        .filter_map(|sh| {
            let l = lockup_from_value(sh);
            if l.title.is_empty() { None } else { Some(l) }
        })
        .collect();
    if !show_items.is_empty() {
        shelves.push(ShelfSection {
            id: format!("station-shows-{id}"),
            title: "Radio Shows".into(),
            kind: "lockup".into(),
            items: show_items,
            tracks: Vec::new(),
            ..Default::default()
        });
    }

    let tracks = if shelves.is_empty() && !is_live && client.has_user_token().await {
        fetch_station_next_tracks(client, lang, id)
            .await
            .unwrap_or_default()
    } else {
        Vec::new()
    };

    Ok(PageData {
        title: attr_str(station, "name"),
        subtitle: station
            .pointer("/attributes/editorialNotes/tagline")
            .and_then(Value::as_str)
            .unwrap_or("Apple Music Radio")
            .to_owned(),
        artwork_url: detail_static_artwork(station, 600),
        video_url,
        video_url_mobile,
        bg_color,
        is_dark_ambient,
        editorial_notes: station
            .pointer("/attributes/editorialNotes/standard")
            .or_else(|| station.pointer("/attributes/editorialNotes/short"))
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned(),
        genre: if is_live {
            "Live Radio".into()
        } else {
            "Apple Music Station".into()
        },
        resource_id: id.to_owned(),
        resource_kind: "stations".into(),
        share_url: attr_str(station, "url"),
        shelves,
        tracks,
        ..Default::default()
    })
}

pub(super) async fn fetch_grouping(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    name: &str,
) -> Result<Value, ApiError> {
    let tabs = if client.has_user_token().await {
        "subscriber"
    } else {
        "nonsubscriber"
    };
    let q = AmpQuery::new(lang)
        .param("name", name)
        .param("omit[resource:artists]", "autos")
        .param("relate[songs]", "albums")
        .param("include[albums]", "artists")
        .param("include[songs]", "artists")
        .param("include[music-videos]", "artists")
        .param("include[uploaded-videos]", "artists")
        .param("include[uploaded-audios]", "artists")
        .param("include[stations]", "events,radio-show")
        .param("include[editorial-elements]", "children,contents,room")
        .param("extend[stations]", "airTime,supportsAirTimeUpdates")
        .param("meta[stations]", "inflectionPoints")
        .param("extend[station-events]", "editorialVideo")
        .param("fields[artists]", "name,url,artwork,editorialArtwork,genreNames,plainEditorialNotes")
        .param("fields[albums]", "artistName,artistUrl,artwork,contentRating,editorialArtwork,plainEditorialNotes,name,playParams,releaseDate,url,trackCount")
        .param("tabs", tabs)
        .set_art_url(&["c", "f"])
        .add_to_set("extend", &["editorialArtwork", "artistUrl", "plainEditorialNotes"]);

    client
        .get_edge_json(&format!("/v1/editorial/{sf}/groupings"), &q)
        .await
}

fn shelf_see_all_route(el: &Value) -> String {
    if let Some(room) = el.pointer("/relationships/room/data/0") {
        let rid = room.get("id").and_then(Value::as_str).unwrap_or("").trim();
        let rtype = room
            .get("type")
            .and_then(Value::as_str)
            .unwrap_or("rooms")
            .trim();
        if !rid.is_empty() {
            return match rtype {
                "multirooms" | "multiroom" => format!("/multi-room/{rid}"),
                "groupings" | "grouping" => format!("/grouping/{rid}"),
                "curators" | "apple-curators" => format!("/curator/{rid}"),
                _ => format!("/room/{rid}"),
            };
        }
    }
    let candidates = [
        el.pointer("/attributes/link/url").and_then(Value::as_str),
        el.pointer("/attributes/links/0/url")
            .and_then(Value::as_str),
        el.pointer("/attributes/url").and_then(Value::as_str),
    ];
    for raw in candidates.into_iter().flatten() {
        let trimmed = raw.trim();
        let path = trimmed
            .strip_prefix("https://music.apple.com")
            .or_else(|| trimmed.strip_prefix("https://beta.music.apple.com"))
            .unwrap_or(if trimmed.starts_with('/') {
                trimmed
            } else {
                ""
            });
        if !path.is_empty() && path.starts_with('/') {
            return path.to_owned();
        }
    }
    String::new()
}

fn enrich_station_lockup(mapper: &ResourceMapper, res: &Value, lockup: &mut LockupItem) {
    if lockup.kind != "stations" {
        return;
    }
    if lockup.subtitle.is_empty()
        && let Some(show) = mapper.related(res, "radio-show").into_iter().next()
    {
        let name = attr_str(show, "name");
        if !name.is_empty() && name != lockup.title {
            lockup.subtitle = name;
        }
    }
    if lockup.subtitle.is_empty()
        && let Some(ev) = mapper.related(res, "events").into_iter().next()
    {
        let name = attr_str(ev, "name");
        if !name.is_empty() && name != lockup.title {
            lockup.subtitle = name;
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
enum GroupingShelfKind<'a> {
    Hero,
    Brick,
    SongGrid,
    EditorialLockup,
    OnAirLockup,
    CuratedLockup,
    LinkList,
    LiveRadio,
    Other(&'a str),
}

impl<'a> GroupingShelfKind<'a> {
    fn from_code(code: &'a str) -> Self {
        match code {
            "316" => Self::Hero,
            "385" => Self::Brick,
            "327" => Self::SongGrid,
            "326" => Self::EditorialLockup,
            "394" => Self::OnAirLockup,
            "317" => Self::CuratedLockup,
            "391" => Self::LinkList,
            "488" => Self::LiveRadio,
            other => Self::Other(other),
        }
    }
}

const IGNORED_EDITORIAL_KINDS: &[&str] = &["322", "332", "382"];

fn collect_shelf_lockups(
    mapper: &ResourceMapper,
    shelf_el: &Value,
    mark_videos_wide: bool,
) -> Vec<LockupItem> {
    let mut items: Vec<LockupItem> = mapper
        .related(shelf_el, "contents")
        .into_iter()
        .map(|v| {
            let mut item = lockup_from_value(v);
            enrich_station_lockup(mapper, v, &mut item);
            if mark_videos_wide && (item.kind == "music-videos" || item.kind == "uploaded-videos") {
                item.aspect_ratio = "wide".into();
            }
            item
        })
        .filter(|l| !l.title.is_empty() || !l.artwork_url.is_empty())
        .collect();
    if items.is_empty() {
        for child_el in mapper.related(shelf_el, "children") {
            let target = mapper
                .related(child_el, "contents")
                .into_iter()
                .next()
                .unwrap_or(child_el);
            let mut item = lockup_from_value(target);
            enrich_station_lockup(mapper, target, &mut item);
            if item.title.is_empty() {
                item.title = attr_str(child_el, "name");
            }
            if item.artwork_url.is_empty() {
                item.artwork_url = artwork_from_value(child_el, 632);
            }
            if mark_videos_wide && (item.kind == "music-videos" || item.kind == "uploaded-videos") {
                item.aspect_ratio = "wide".into();
            }
            if !item.title.is_empty() || !item.artwork_url.is_empty() {
                items.push(item);
            }
        }
    }
    items
}

fn parse_hero_grouping_shelf(
    mapper: &ResourceMapper,
    shelf_el: &Value,
    shelf_id: String,
    shelf_title: String,
) -> Option<ShelfSection> {
    let mut items = Vec::new();
    for child_el in mapper.related(shelf_el, "children") {
        let eyebrow = attr_str(child_el, "designBadge");
        let target = mapper
            .related(child_el, "contents")
            .into_iter()
            .next()
            .unwrap_or(child_el);
        let mut lockup = lockup_from_value(target);
        enrich_station_lockup(mapper, target, &mut lockup);
        if lockup.title.is_empty() {
            lockup.title = attr_str(child_el, "name");
        }
        if !eyebrow.is_empty() {
            lockup.eyebrow = eyebrow;
        }
        let mut is_22_9 = false;
        if lockup.hero_artwork_url.is_empty() {
            if let Some((art_url, wide_22_9)) = hero_card_artwork_from_value(target, 960, 540)
                .or_else(|| hero_card_artwork_from_value(child_el, 960, 540))
            {
                lockup.hero_artwork_url = art_url;
                is_22_9 = wide_22_9;
            } else {
                let child_art = artwork_from_value(child_el, 960);
                lockup.hero_artwork_url = if !lockup.artwork_url.is_empty() {
                    lockup.artwork_url.clone()
                } else {
                    child_art
                };
            }
        }
        if lockup.artwork_url.is_empty() {
            lockup.artwork_url = lockup.hero_artwork_url.clone();
        }
        if lockup.video_url.is_empty() {
            let v_keys: &[&str] = if is_22_9 {
                &["motionWideVideo21x9", "motionMediumVideo16x9"]
            } else {
                &["motionMediumVideo16x9"]
            };
            let (v_url, p_art) = editorial_video_with_preview(target, v_keys, 960, 540);
            let (v_url, p_art) = if v_url.is_empty() {
                editorial_video_with_preview(child_el, v_keys, 960, 540)
            } else {
                (v_url, p_art)
            };
            lockup.video_url = v_url;
            lockup.video_url_mobile = editorial_video_from_value(
                target,
                &["motionTallVideo3x4", "motionMediumVideo16x9"],
            )
            .or_else(|| {
                editorial_video_from_value(
                    child_el,
                    &["motionTallVideo3x4", "motionMediumVideo16x9"],
                )
            })
            .unwrap_or_default();
            if lockup.hero_artwork_url.is_empty() && !p_art.is_empty() {
                lockup.hero_artwork_url = p_art;
            }
        }
        lockup.aspect_ratio = if is_22_9 {
            "super_hero_wide".into()
        } else {
            "wide".into()
        };
        items.push(lockup);
    }
    (!items.is_empty()).then_some(ShelfSection {
        id: shelf_id,
        title: shelf_title,
        kind: "hero".into(),
        items,
        tracks: Vec::new(),
        ..Default::default()
    })
}

fn parse_brick_grouping_shelf(
    mapper: &ResourceMapper,
    shelf_el: &Value,
    shelf_id: String,
    shelf_title: String,
) -> Option<ShelfSection> {
    let mut items = Vec::new();
    for child_el in mapper.related(shelf_el, "children") {
        let eyebrow = attr_str(child_el, "designTag");
        let target = mapper
            .related(child_el, "contents")
            .into_iter()
            .next()
            .unwrap_or(child_el);
        let mut lockup = lockup_from_value(target);
        enrich_station_lockup(mapper, target, &mut lockup);
        if lockup.title.is_empty() {
            lockup.title = attr_str(child_el, "name");
        }
        if !eyebrow.is_empty() {
            lockup.eyebrow = eyebrow;
        }
        let promo_art = artwork_from_value(child_el, 640);
        let ed_art = editorial_artwork_from_value(child_el, 640, 360)
            .or_else(|| editorial_artwork_from_value(target, 640, 360))
            .unwrap_or_default();
        let best_wide = if !promo_art.is_empty() {
            promo_art
        } else {
            ed_art
        };
        if !best_wide.is_empty() {
            lockup.hero_artwork_url = best_wide.clone();
            lockup.artwork_url = best_wide;
        }
        lockup.aspect_ratio = "wide".into();
        if !lockup.title.is_empty() || !lockup.artwork_url.is_empty() {
            items.push(lockup);
        }
    }
    (!items.is_empty()).then_some(ShelfSection {
        id: shelf_id,
        title: shelf_title,
        kind: "brick".into(),
        items,
        tracks: Vec::new(),
        ..Default::default()
    })
}

fn parse_song_grid_grouping_shelf(
    mapper: &ResourceMapper,
    shelf_el: &Value,
    shelf_id: String,
    shelf_title: String,
    see_all_route: String,
) -> Option<ShelfSection> {
    let tracks: Vec<TrackItem> = mapper
        .related(shelf_el, "contents")
        .into_iter()
        .enumerate()
        .map(|(i, v)| track_with_catalog_fallback(mapper, v, (i + 1) as u32))
        .collect();
    (!tracks.is_empty()).then_some(ShelfSection {
        id: shelf_id,
        title: shelf_title,
        kind: "song_grid".into(),
        items: Vec::new(),
        tracks,
        hide_chevron: see_all_route.is_empty(),
        see_all_route,
        ..Default::default()
    })
}

fn parse_editorial_lockup_grouping_shelf(
    mapper: &ResourceMapper,
    shelf_el: &Value,
    shelf_id: String,
    shelf_title: String,
    see_all_route: String,
) -> Option<ShelfSection> {
    let items = collect_shelf_lockups(mapper, shelf_el, true);
    if items.is_empty() {
        return None;
    }
    let is_two_row = matches!(
        shelf_title.as_str(),
        "New Radio Episodes"
            | "Artists Take Over"
            | "Latest Radio Episodes"
            | "Listen to Interviews"
            | "More To Hear"
    );
    Some(ShelfSection {
        id: shelf_id,
        title: shelf_title,
        kind: if is_two_row {
            "two_row_lockup".into()
        } else {
            "lockup".into()
        },
        items,
        tracks: Vec::new(),
        hide_chevron: see_all_route.is_empty(),
        see_all_route,
        ..Default::default()
    })
}

fn parse_on_air_or_curated_grouping_shelf(
    mapper: &ResourceMapper,
    shelf_el: &Value,
    shelf_id: String,
    shelf_title: String,
    see_all_route: String,
    is_on_air: bool,
) -> Option<ShelfSection> {
    let items = collect_shelf_lockups(mapper, shelf_el, false);
    (!items.is_empty()).then_some(ShelfSection {
        id: shelf_id,
        title: if shelf_title.is_empty() && is_on_air {
            "On Air Now".into()
        } else {
            shelf_title
        },
        kind: "lockup".into(),
        items,
        tracks: Vec::new(),
        hide_chevron: see_all_route.is_empty(),
        see_all_route,
        ..Default::default()
    })
}

fn parse_link_list_grouping_shelf(
    shelf_el: &Value,
    shelf_id: String,
    shelf_title: String,
) -> Option<ShelfSection> {
    let mut items = Vec::new();
    if let Some(links) = shelf_el
        .pointer("/attributes/links")
        .and_then(Value::as_array)
    {
        for (idx, link) in links.iter().enumerate() {
            let label = link
                .get("label")
                .and_then(Value::as_str)
                .unwrap_or("")
                .to_owned();
            let url = link.get("url").and_then(Value::as_str).unwrap_or("");
            let route_path = url
                .strip_prefix("https://music.apple.com")
                .unwrap_or("")
                .to_owned();
            if !label.is_empty() {
                items.push(LockupItem {
                    id: format!("link-{idx}"),
                    kind: "link".into(),
                    title: label,
                    route_path,
                    ..Default::default()
                });
            }
        }
    }
    (!items.is_empty()).then_some(ShelfSection {
        id: shelf_id,
        title: shelf_title,
        kind: "link_list".into(),
        items,
        tracks: Vec::new(),
        ..Default::default()
    })
}

fn parse_live_radio_grouping_shelf(
    mapper: &ResourceMapper,
    shelf_el: &Value,
    shelf_id: String,
    shelf_title: String,
) -> Option<ShelfSection> {
    let mut items = Vec::new();
    for child_el in mapper.related(shelf_el, "children") {
        let target = mapper
            .related(child_el, "contents")
            .into_iter()
            .next()
            .unwrap_or(child_el);
        let mut lockup = lockup_from_value(target);
        enrich_station_lockup(mapper, target, &mut lockup);
        if lockup.title.is_empty() {
            lockup.title = attr_str(child_el, "name");
        }
        if lockup.eyebrow.is_empty() {
            lockup.eyebrow = attr_str(child_el, "designBadge");
        }
        if lockup.hero_artwork_url.is_empty() {
            lockup.hero_artwork_url = editorial_artwork_from_value(target, 960, 540)
                .or_else(|| editorial_artwork_from_value(child_el, 960, 540))
                .unwrap_or_else(|| lockup.artwork_url.clone());
        }
        if lockup.artwork_url.is_empty() {
            let child_art = artwork_from_value(child_el, 632);
            lockup.artwork_url = if !lockup.hero_artwork_url.is_empty() {
                lockup.hero_artwork_url.clone()
            } else {
                child_art
            };
        }
        if !lockup.title.is_empty() || !lockup.artwork_url.is_empty() {
            items.push(lockup);
        }
    }
    if items.is_empty() {
        for res in mapper.related(shelf_el, "contents") {
            let mut lockup = lockup_from_value(res);
            enrich_station_lockup(mapper, res, &mut lockup);
            if !lockup.title.is_empty() || !lockup.artwork_url.is_empty() {
                items.push(lockup);
            }
        }
    }
    (!items.is_empty()).then_some(ShelfSection {
        id: shelf_id,
        title: if shelf_title.is_empty() {
            "Live Radio".into()
        } else {
            shelf_title
        },
        kind: "lockup".into(),
        items,
        tracks: Vec::new(),
        ..Default::default()
    })
}

fn parse_fallback_grouping_shelf(
    mapper: &ResourceMapper,
    shelf_el: &Value,
    shelf_id: String,
    shelf_title: String,
    kind_code: &str,
) -> Option<ShelfSection> {
    let items = collect_shelf_lockups(mapper, shelf_el, false);
    if !items.is_empty() {
        return Some(ShelfSection {
            id: shelf_id,
            title: shelf_title,
            kind: "lockup".into(),
            items,
            tracks: Vec::new(),
            ..Default::default()
        });
    }
    if !kind_code.is_empty() && !IGNORED_EDITORIAL_KINDS.contains(&kind_code) {
        eprintln!(
            "[amuseic-api] unhandled editorialElementKind={kind_code:?} name={shelf_title:?}"
        );
    }
    None
}

fn parse_grouping_shelves(body: &Value) -> Vec<ShelfSection> {
    let mapper = ResourceMapper::from_response(body);
    let mut shelves = Vec::new();

    let def_tab = mapper
        .resource("default", "editorial-elements")
        .or_else(|| {
            let grouping = mapper.resources_for_type("groupings").into_iter().next()?;
            let tabs = mapper.related(grouping, "tabs");
            tabs.iter()
                .copied()
                .find(|t| attr_str(t, "name") == "Subscriber")
                .or_else(|| tabs.first().copied())
        });
    let Some(def_tab) = def_tab else {
        return shelves;
    };

    for shelf_el in mapper.related(def_tab, "children") {
        let shelf_id = shelf_el
            .get("id")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned();
        let kind_code = shelf_el
            .pointer("/attributes/editorialElementKind")
            .and_then(Value::as_str)
            .unwrap_or("");
        let shelf_title = attr_str(shelf_el, "name");
        let see_all_route = shelf_see_all_route(shelf_el);

        let parsed = match GroupingShelfKind::from_code(kind_code) {
            GroupingShelfKind::Hero => {
                parse_hero_grouping_shelf(&mapper, shelf_el, shelf_id, shelf_title)
            }
            GroupingShelfKind::Brick => {
                parse_brick_grouping_shelf(&mapper, shelf_el, shelf_id, shelf_title)
            }
            GroupingShelfKind::SongGrid => parse_song_grid_grouping_shelf(
                &mapper,
                shelf_el,
                shelf_id,
                shelf_title,
                see_all_route,
            ),
            GroupingShelfKind::EditorialLockup => parse_editorial_lockup_grouping_shelf(
                &mapper,
                shelf_el,
                shelf_id,
                shelf_title,
                see_all_route,
            ),
            GroupingShelfKind::OnAirLockup => parse_on_air_or_curated_grouping_shelf(
                &mapper,
                shelf_el,
                shelf_id,
                shelf_title,
                see_all_route,
                true,
            ),
            GroupingShelfKind::CuratedLockup => parse_on_air_or_curated_grouping_shelf(
                &mapper,
                shelf_el,
                shelf_id,
                shelf_title,
                see_all_route,
                false,
            ),
            GroupingShelfKind::LinkList => {
                parse_link_list_grouping_shelf(shelf_el, shelf_id, shelf_title)
            }
            GroupingShelfKind::LiveRadio => {
                parse_live_radio_grouping_shelf(&mapper, shelf_el, shelf_id, shelf_title)
            }
            GroupingShelfKind::Other(other) => {
                parse_fallback_grouping_shelf(&mapper, shelf_el, shelf_id, shelf_title, other)
            }
        };
        if let Some(shelf) = parsed {
            shelves.push(shelf);
        }
    }

    shelves
}

pub async fn fetch_home_recommendations(
    client: &AmpClient,
    lang: &str,
) -> Result<PageData, ApiError> {
    let tz = local_timezone_offset();
    let q = AmpQuery::new(lang)
        .param("name", "listen-now")
        .param("platform", "web")
        .param("timezone", tz)
        .param("extend[playlists]", "artistNames")
        .param("include[albums]", "artists")
        .param("include[library-playlists]", "catalog")
        .param("include[stations]", "radio-show")
        .param("include[personal-recommendation]", "primary-content")
        .param("fields[artists]", "name,artwork,url")
        .param("omit[resource]", "autos")
        .param("extend[stations]", "airTime,supportsAirTimeUpdates")
        .param("meta[stations]", "inflectionPoints")
        .add_to_set(
            "extend",
            &[
                "editorialArtwork",
                "editorialVideo",
                "plainEditorialCard",
                "plainEditorialNotes",
            ],
        )
        .add_to_set(
            "displayFilter[kind]",
            &[
                "MusicCircleCoverShelf",
                "MusicConcertsEmptyShelf",
                "MusicCoverGrid",
                "MusicCoverShelf",
                "MusicNotesHeroShelf",
                "MusicSocialCardShelf",
                "MusicSuperHeroShelf",
            ],
        )
        .add_to_set("sparse", &["library-albums", "library-playlists"])
        .add_to_set(
            "types",
            &[
                "activities",
                "albums",
                "apple-curators",
                "artists",
                "concerts",
                "curators",
                "editorial-items",
                "library-albums",
                "library-playlists",
                "music-movies",
                "music-videos",
                "playlists",
                "social-profiles",
                "social-upsells",
                "songs",
                "stations",
                "tv-episodes",
                "tv-shows",
                "uploaded-audios",
                "uploaded-videos",
            ],
        )
        .add_to_set("with", &["library", "social", "friendsMix"]);

    let body = client.get_json("/v1/me/recommendations", &q).await?;
    let i18n = i18n_for_lang(lang);
    if body.pointer("/meta/account").and_then(Value::as_str) == Some("OnboardingRequired") {
        return Ok(PageData {
            title: i18n.t("ASE.Web.Music.Home.Pageheader", &[]),
            subtitle: "Personalize Apple Music to get started.".into(),
            ..Default::default()
        });
    }
    let mut page = parse_recommendations_page(&body);
    page.title = i18n.t("ASE.Web.Music.Home.Pageheader", &[]);
    Ok(page)
}

fn playlist_artist_names(v: &Value) -> String {
    if let Some(arr) = v
        .pointer("/attributes/artistNames")
        .and_then(Value::as_array)
    {
        let names: Vec<&str> = arr.iter().filter_map(Value::as_str).collect();
        if !names.is_empty() {
            return names.join(", ");
        }
    }
    v.pointer("/attributes/artistNames")
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned()
}

fn recommendation_contents_with_meta<'a>(
    mapper: &'a ResourceMapper,
    rec: &'a Value,
) -> Vec<(&'a Value, Option<&'a Value>)> {
    let rel_key = if rec.pointer("/relationships/contents/data").is_some() {
        "contents"
    } else {
        "primary-content"
    };
    let mut out = Vec::new();
    let Some(data) = rec
        .pointer(&format!("/relationships/{rel_key}/data"))
        .and_then(Value::as_array)
    else {
        return out;
    };

    let is_group = rec
        .pointer("/attributes/isGroupRecommendation")
        .and_then(Value::as_bool)
        .unwrap_or(false);

    for entry in data {
        let Some(id) = entry.get("id").and_then(Value::as_str) else {
            continue;
        };
        let Some(kind) = entry.get("type").and_then(Value::as_str) else {
            continue;
        };
        let Some(res) = mapper.resource(id, kind) else {
            continue;
        };
        if is_group && kind == "personal-recommendation" {
            out.extend(recommendation_contents_with_meta(mapper, res));
        } else {
            out.push((res, entry.get("meta")));
        }
    }
    out
}

pub fn parse_recommendations_page(body: &Value) -> PageData {
    let mapper = ResourceMapper::from_response(body);
    let idents = extract_data_identifiers(body);
    let mut shelves = Vec::new();

    for ident in idents {
        let Some(rec) = mapper.resource(&ident.id, &ident.resource_type) else {
            continue;
        };
        let title = rec
            .pointer("/attributes/title/stringForDisplay")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned();
        let display_kind = rec
            .pointer("/attributes/display/kind")
            .and_then(Value::as_str)
            .unwrap_or("");
        let has_explanation = rec
            .pointer("/attributes/display/decorations")
            .and_then(Value::as_array)
            .is_some_and(|arr| arr.iter().any(|v| v.as_str() == Some("explanation")));

        let contents = recommendation_contents_with_meta(&mapper, rec);
        if contents.is_empty() {
            continue;
        }

        let rec_reason = rec
            .pointer("/attributes/reason/stringForDisplay")
            .and_then(Value::as_str)
            .unwrap_or("");

        let is_super_hero = display_kind == "MusicSuperHeroShelf";
        let is_powerswoosh =
            display_kind == "MusicNotesHeroShelf" || display_kind == "MusicCardShelf";
        let is_circle =
            display_kind == "MusicCircleCoverShelf" || display_kind == "MusicCircleCoverGrid";
        let is_horizontal_grid = display_kind == "MusicHorizontalLockupGrid";

        let items: Vec<LockupItem> = contents
            .into_iter()
            .filter_map(|(item, meta)| {
                let mut l = lockup_from_value(item);
                let cat = mapper.related(item, "catalog").into_iter().next();

                if l.artwork_url.is_empty() {
                    if let Some(c) = cat {
                        l.artwork_url = if is_powerswoosh {
                            artwork_from_value(c, 600)
                        } else {
                            lockup_artwork_from_value(c, &l.kind)
                        };
                    }
                } else if is_powerswoosh {
                    let hi = artwork_from_value(item, 500);
                    if !hi.is_empty() {
                        l.artwork_url = hi;
                    }
                }

                if l.bg_color.is_empty() {
                    l.bg_color = format_bg_hex(item);
                }
                if l.bg_color.is_empty()
                    && let Some(c) = cat
                {
                    l.bg_color = format_bg_hex(c);
                }

                if l.subtitle.is_empty() {
                    let artists_str = playlist_artist_names(item);
                    if !artists_str.is_empty() {
                        l.subtitle = artists_str;
                    } else if let Some(sub) = meta
                        .and_then(|m| m.pointer("/subtitle/stringForDisplay"))
                        .and_then(Value::as_str)
                        .filter(|s| !s.is_empty())
                    {
                        l.subtitle = sub.to_owned();
                    } else if let Some(c) = cat {
                        let cat_cur = attr_str(c, "curatorName");
                        l.subtitle = if !cat_cur.is_empty() {
                            cat_cur
                        } else {
                            playlist_artist_names(c)
                        };
                    }
                }

                if l.kind == "social-upsells" {
                    if l.title.is_empty() {
                        l.title = "Find Friends".into();
                    }
                    if l.subtitle.is_empty() {
                        l.subtitle = "See what your friends are listening to".into();
                    }
                    l.route_path = "/profile/me".into();
                }

                if l.kind == "concerts" {
                    if l.title.is_empty() {
                        l.title = "Upcoming Concert".into();
                    }
                    l.route_path = if !l.id.is_empty() {
                        format!("/concerts/{}", l.id)
                    } else {
                        "/concerts".into()
                    };
                }

                if is_super_hero {
                    let (hero_url, is_22_9) = hero_card_artwork_from_value(item, 960, 540)
                        .or_else(|| cat.and_then(|c| hero_card_artwork_from_value(c, 960, 540)))
                        .unwrap_or_else(|| (l.artwork_url.clone(), false));
                    l.hero_artwork_url = hero_url;
                    if l.description.is_empty()
                        && let Some(c) = cat
                    {
                        l.description = lockup_from_value(c).description;
                    }
                    let v_keys: &[&str] = if is_22_9 {
                        &["motionWideVideo21x9", "motionMediumVideo16x9"]
                    } else {
                        &["motionMediumVideo16x9"]
                    };
                    l.video_url = editorial_video_from_value(item, v_keys)
                        .or_else(|| cat.and_then(|c| editorial_video_from_value(c, v_keys)))
                        .unwrap_or_default();
                    l.video_url_mobile = editorial_video_from_value(
                        item,
                        &["motionTallVideo3x4", "motionMediumVideo16x9"],
                    )
                    .or_else(|| {
                        cat.and_then(|c| {
                            editorial_video_from_value(
                                c,
                                &["motionTallVideo3x4", "motionMediumVideo16x9"],
                            )
                        })
                    })
                    .unwrap_or_default();
                    l.aspect_ratio = if is_22_9 {
                        "super_hero_wide".into()
                    } else {
                        "wide".into()
                    };
                } else if is_powerswoosh {
                    let item_reason = meta
                        .and_then(|m| m.pointer("/reason/stringForDisplay"))
                        .and_then(Value::as_str)
                        .unwrap_or("");
                    if !item_reason.is_empty() {
                        l.eyebrow = item_reason.to_owned();
                    } else if has_explanation && !rec_reason.is_empty() {
                        l.eyebrow = rec_reason.to_owned();
                    }

                    let card_key = meta
                        .and_then(|m| m.get("editorialCard"))
                        .and_then(Value::as_str);
                    let editorial_card = card_key.and_then(|k| {
                        item.pointer(&format!("/attributes/plainEditorialCard/{k}"))
                            .or_else(|| {
                                cat.and_then(|c| {
                                    c.pointer(&format!("/attributes/plainEditorialCard/{k}"))
                                })
                            })
                    });

                    let tall_motion_obj = editorial_card
                        .and_then(|ec| ec.pointer("/editorialVideo/motionTallVideo3x4"))
                        .or_else(|| item.pointer("/attributes/editorialVideo/motionTallVideo3x4"))
                        .or_else(|| {
                            cat.and_then(|c| {
                                c.pointer("/attributes/editorialVideo/motionTallVideo3x4")
                            })
                        });

                    let tall_static_obj = editorial_card
                        .and_then(|ec| ec.pointer("/editorialArtwork/superHeroTall"))
                        .or_else(|| item.pointer("/attributes/editorialArtwork/superHeroTall"))
                        .or_else(|| {
                            cat.and_then(|c| {
                                c.pointer("/attributes/editorialArtwork/superHeroTall")
                            })
                        });

                    let is_portrait_frame = |frame: &Value| -> bool {
                        let w = frame.get("width").and_then(Value::as_u64).unwrap_or(0);
                        let h = frame.get("height").and_then(Value::as_u64).unwrap_or(0);
                        if w > 0 && h > 0 {
                            h * 10 > w * 11
                        } else {
                            true
                        }
                    };
                    let tall_motion_obj = tall_motion_obj
                        .filter(|o| o.get("previewFrame").map(is_portrait_frame).unwrap_or(true));
                    let tall_static_obj = tall_static_obj.filter(|o| is_portrait_frame(o));

                    let tall_motion_url = tall_motion_obj
                        .and_then(|o| o.pointer("/previewFrame/url"))
                        .and_then(Value::as_str);
                    let tall_static_url = tall_static_obj
                        .and_then(|o| o.get("url"))
                        .and_then(Value::as_str);

                    let tall_video = tall_motion_obj
                        .and_then(|o| o.get("video"))
                        .and_then(Value::as_str)
                        .filter(|s| !s.is_empty())
                        .map(str::to_owned);

                    let square_video_obj = item
                        .pointer("/attributes/editorialVideo/motionSquareVideo1x1")
                        .or_else(|| {
                            cat.and_then(|c| {
                                c.pointer("/attributes/editorialVideo/motionSquareVideo1x1")
                            })
                        });

                    let square_video = square_video_obj
                        .and_then(|o| o.get("video"))
                        .and_then(Value::as_str)
                        .filter(|s| !s.is_empty())
                        .map(str::to_owned);

                    // ONLY omit title on charts, personal-mix, or replay playlists
                    // (whose cover art already contains the baked-in title typography).
                    if l.kind == "playlists" || l.kind == "library-playlists" {
                        let is_chart = item
                            .pointer("/attributes/isChart")
                            .or_else(|| cat.and_then(|c| c.pointer("/attributes/isChart")))
                            .and_then(Value::as_bool)
                            .unwrap_or(false);
                        let pl_type = item
                            .pointer("/attributes/playlistType")
                            .or_else(|| cat.and_then(|c| c.pointer("/attributes/playlistType")))
                            .and_then(Value::as_str)
                            .unwrap_or("");
                        if is_chart || pl_type == "personal-mix" || pl_type == "replay" {
                            l.hide_title = true;
                        }
                    }

                    let norm_hex = |raw: &str| -> String {
                        let t = raw.trim();
                        if t.is_empty() {
                            String::new()
                        } else if t.starts_with('#') {
                            t.to_owned()
                        } else {
                            format!("#{t}")
                        }
                    };

                    if tall_static_url.is_some() || tall_motion_url.is_some() {
                        if let Some(tall) = tall_static_url.or(tall_motion_url) {
                            let crop = if tall.contains("{c}") {
                                Some("sr")
                            } else {
                                None
                            };
                            l.hero_artwork_url = format_artwork_url(
                                tall,
                                450,
                                600,
                                crop,
                                None,
                                ArtworkFormat::Jpeg,
                                2.0,
                            );
                        }
                        l.aspect_ratio = "tall".into();
                        l.video_url = tall_video.unwrap_or_default();

                        let text_hex = tall_motion_obj
                            .and_then(|o| o.pointer("/previewFrame/textGradient/0"))
                            .or_else(|| tall_static_obj.and_then(|o| o.pointer("/textGradient/0")))
                            .and_then(Value::as_str)
                            .unwrap_or("");
                        l.text_color = norm_hex(text_hex);

                        let grad_hex = tall_motion_obj
                            .and_then(|o| {
                                o.pointer("/previewFrame/gradient/color")
                                    .or_else(|| o.pointer("/previewFrame/bgColor"))
                            })
                            .or_else(|| {
                                tall_static_obj.and_then(|o| {
                                    o.pointer("/gradient/color").or_else(|| o.get("bgColor"))
                                })
                            })
                            .and_then(Value::as_str)
                            .unwrap_or("");
                        l.gradient_color = if !grad_hex.is_empty() {
                            norm_hex(grad_hex)
                        } else {
                            l.bg_color.clone()
                        };

                        l.show_legibility_gradient = if let Some(ec) = editorial_card {
                            ec.pointer("/display/decorations")
                                .and_then(Value::as_array)
                                .map(|arr| arr.iter().any(|v| v.as_str() == Some("gradient")))
                                .unwrap_or(true)
                        } else {
                            true
                        };
                    } else {
                        l.aspect_ratio = "chin".into();
                        l.video_url = square_video.unwrap_or_default();
                        if l.bg_color.is_empty()
                            && let Some(bg) = square_video_obj
                                .and_then(|o| o.pointer("/previewFrame/bgColor"))
                                .and_then(Value::as_str)
                        {
                            l.bg_color = norm_hex(bg);
                        }
                        l.show_legibility_gradient = true;
                    }
                }

                if l.title.is_empty() && l.artwork_url.is_empty() {
                    None
                } else {
                    Some(l)
                }
            })
            .collect();

        if items.is_empty() {
            continue;
        }

        let shelf_kind = if is_super_hero {
            "hero"
        } else if is_powerswoosh {
            "powerswoosh"
        } else if is_circle {
            "circle_lockup"
        } else if is_horizontal_grid {
            "two_row_lockup"
        } else {
            "lockup"
        };

        let primary_ref = rec.pointer("/relationships/primary-content/data/0");
        let primary_res = primary_ref.and_then(|p| {
            let pid = p.get("id").and_then(Value::as_str)?;
            let pkind = p.get("type").and_then(Value::as_str)?;
            mapper.resource(pid, pkind)
        });
        let (header_eyebrow, final_title, header_artwork_url, header_artwork_kind) =
            if let Some(pres) = primary_res {
                let pname = attr_str(pres, "name");
                let pkind = primary_ref
                    .and_then(|p| p.get("type").and_then(Value::as_str))
                    .unwrap_or("")
                    .to_owned();
                let part = artwork_from_value(pres, 120);
                if let Some(rest) = title
                    .strip_prefix("More from ")
                    .or_else(|| title.strip_prefix("More From "))
                {
                    (
                        "More From".to_owned(),
                        if !pname.is_empty() {
                            pname
                        } else {
                            rest.to_owned()
                        },
                        part,
                        pkind,
                    )
                } else if let Some(rest) = title.strip_prefix("More Like ") {
                    (
                        "More Like".to_owned(),
                        if !pname.is_empty() {
                            pname
                        } else {
                            rest.to_owned()
                        },
                        part,
                        pkind,
                    )
                } else {
                    (String::new(), title.clone(), part, pkind)
                }
            } else {
                (String::new(), title.clone(), String::new(), String::new())
            };

        let rec_kind = attr_str(rec, "kind");
        let has_api_see_all = rec
            .pointer("/relationships/see-all/data/0/href")
            .and_then(Value::as_str)
            .is_some_and(|s| !s.is_empty())
            || rec
                .pointer("/relationships/contents/next")
                .and_then(Value::as_str)
                .is_some_and(|s| !s.is_empty());

        let mut see_all_route = shelf_see_all_route(rec);
        if see_all_route.is_empty()
            && let Some(pres) = primary_res
        {
            let p_route = lockup_from_value(pres).route_path;
            if !p_route.is_empty() {
                see_all_route = p_route;
            }
        }
        if see_all_route.is_empty()
            && !ident.id.is_empty()
            && (has_api_see_all || rec_kind == "recently-played")
        {
            see_all_route = format!("/recommendations/{}/see-all", ident.id);
        }

        let show_chevron = if is_powerswoosh {
            false
        } else {
            !see_all_route.is_empty() || final_title.starts_with("New Releases")
        };

        shelves.push(ShelfSection {
            id: ident.id,
            title: final_title,
            kind: shelf_kind.into(),
            items,
            tracks: Vec::new(),
            header_eyebrow,
            header_artwork_url,
            header_artwork_kind,
            hide_chevron: !show_chevron,
            see_all_route,
        });
    }

    PageData {
        title: "Home".into(),
        shelves,
        ..Default::default()
    }
}

pub async fn fetch_home_upsell(
    client: &AmpClient,
    sf: &str,
    lang: &str,
) -> Result<PageData, ApiError> {
    let q = AmpQuery::new(lang)
        .param("serviceType", "music")
        .param("placement", "ListenNow")
        .param("limit", "2");

    let upsell_res = client
        .get_json(&format!("/v1/engagement/{sf}/upsell/marketing-items"), &q)
        .await;

    let i18n = i18n_for_lang(lang);
    let mut page = PageData {
        title: i18n.t("ASE.Web.Music.Home.Pageheader", &[]),
        subtitle: "Listen anywhere with Apple Music.".into(),
        ..Default::default()
    };

    if let Ok(body) = upsell_res {
        let mapper = ResourceMapper::from_response(&body);
        for item in mapper.resources_for_type("marketing-items") {
            if let Some(title) = item
                .pointer("/attributes/title")
                .or_else(|| item.pointer("/attributes/headline"))
                .and_then(Value::as_str)
                && !title.is_empty()
            {
                page.editorial_notes = title.to_owned();
            }
            if let Some(sub) = item
                .pointer("/attributes/subtitle")
                .or_else(|| item.pointer("/attributes/body"))
                .and_then(Value::as_str)
                && !sub.is_empty()
            {
                page.subtitle = sub.to_owned();
            }
            let art = artwork_from_value(item, 600);
            if !art.is_empty() && page.hero_artwork_url.is_empty() {
                page.hero_artwork_url = art;
            }
        }
    }

    if let Ok(new_page) = fetch_new_page(client, sf, lang).await {
        page.shelves = new_page.shelves.into_iter().take(4).collect();
    }

    Ok(page)
}

pub async fn fetch_room_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    id: &str,
) -> Result<PageData, ApiError> {
    let body = crate::extended_endpoints::fetch_room(client, sf, lang, id).await?;
    let mapper = ResourceMapper::from_response(&body);
    let room = extract_data_identifiers(&body)
        .first()
        .and_then(|d| mapper.resource(&d.id, &d.resource_type))
        .or_else(|| body.pointer("/data/0"));
    let title = room
        .map(|r| attr_str(r, "name"))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "Room".into());
    let items: Vec<LockupItem> = room
        .map(|r| {
            mapper
                .related(r, "contents")
                .into_iter()
                .map(lockup_from_value)
                .filter(|l| !l.title.is_empty())
                .collect()
        })
        .unwrap_or_default();
    let mut items = items;
    let mut next_href = room
        .and_then(|r| r.pointer("/relationships/contents/next"))
        .or_else(|| body.get("next"))
        .and_then(Value::as_str)
        .map(ToOwned::to_owned);
    let mut seen: std::collections::HashSet<(String, String)> = items
        .iter()
        .map(|it| (it.kind.clone(), it.id.clone()))
        .collect();
    for _ in 0..3 {
        let Some(href) = next_href.take().filter(|s| !s.is_empty()) else {
            break;
        };
        let Ok(page_body) = crate::extended_endpoints::fetch_next_cursor(
            client,
            crate::client::AmpHost::Edge,
            &href,
            lang,
        )
        .await
        else {
            break;
        };
        let page_mapper = ResourceMapper::from_response(&page_body);
        for d in extract_data_identifiers(&page_body) {
            if let Some(res) = page_mapper.resource(&d.id, &d.resource_type) {
                let it = lockup_from_value(res);
                if !it.title.is_empty() && seen.insert((it.kind.clone(), it.id.clone())) {
                    items.push(it);
                }
            }
        }
        next_href = page_body
            .get("next")
            .and_then(Value::as_str)
            .map(ToOwned::to_owned);
    }
    let shelves = if items.is_empty() {
        parse_grouping_shelves(&body)
    } else {
        vec![ShelfSection {
            id: format!("room-{id}"),
            title: title.clone(),
            kind: "grid".into(),
            items,
            hide_chevron: true,
            ..Default::default()
        }]
    };
    Ok(PageData {
        title,
        shelves,
        ..Default::default()
    })
}

pub async fn fetch_recommendations_see_all_page(
    client: &AmpClient,
    lang: &str,
    recommendation_id: &str,
) -> Result<PageData, ApiError> {
    let tz = local_timezone_offset();
    let body = crate::extended_endpoints::fetch_recommendations_see_all(
        client,
        lang,
        recommendation_id,
        &tz,
    )
    .await?;
    let mapper = ResourceMapper::from_response(&body);
    let rec = extract_data_identifiers(&body)
        .first()
        .and_then(|d| mapper.resource(&d.id, &d.resource_type))
        .or_else(|| mapper.resource(recommendation_id, "personal-recommendation"))
        .or_else(|| body.pointer("/data/0"));

    let title = rec
        .and_then(|r| {
            r.pointer("/attributes/title/stringForDisplay")
                .or_else(|| r.pointer("/attributes/reason/stringForDisplay"))
                .or_else(|| r.pointer("/attributes/name"))
                .and_then(Value::as_str)
        })
        .filter(|s| !s.is_empty())
        .unwrap_or("See All")
        .to_owned();

    let mut items: Vec<LockupItem> = Vec::new();
    let mut seen: std::collections::HashSet<(String, String)> = std::collections::HashSet::new();

    if let Some(r) = rec {
        for child in mapper.related(r, "contents") {
            let it = lockup_from_value(child);
            if !it.title.is_empty() && seen.insert((it.kind.clone(), it.id.clone())) {
                items.push(it);
            }
        }
    }
    if items.is_empty() {
        for d in extract_data_identifiers(&body) {
            if d.resource_type == "personal-recommendation" {
                continue;
            }
            if let Some(res) = mapper.resource(&d.id, &d.resource_type) {
                let it = lockup_from_value(res);
                if !it.title.is_empty() && seen.insert((it.kind.clone(), it.id.clone())) {
                    items.push(it);
                }
            }
        }
    }

    let mut next_href = rec
        .and_then(|r| r.pointer("/relationships/contents/next"))
        .or_else(|| body.get("next"))
        .and_then(Value::as_str)
        .map(ToOwned::to_owned);

    for _ in 0..4 {
        let Some(href) = next_href.take().filter(|s| !s.is_empty()) else {
            break;
        };
        let Ok(page_body) = crate::extended_endpoints::fetch_next_cursor(
            client,
            crate::client::AmpHost::Default,
            &href,
            lang,
        )
        .await
        else {
            break;
        };
        let page_mapper = ResourceMapper::from_response(&page_body);
        for d in extract_data_identifiers(&page_body) {
            if let Some(res) = page_mapper.resource(&d.id, &d.resource_type) {
                let it = lockup_from_value(res);
                if !it.title.is_empty() && seen.insert((it.kind.clone(), it.id.clone())) {
                    items.push(it);
                }
            }
        }
        next_href = page_body
            .get("next")
            .and_then(Value::as_str)
            .map(ToOwned::to_owned);
    }

    Ok(PageData {
        title: title.clone(),
        shelves: vec![ShelfSection {
            id: format!("rec-see-all-{recommendation_id}"),
            title,
            kind: "grid".into(),
            items,
            hide_chevron: true,
            ..Default::default()
        }],
        ..Default::default()
    })
}

pub async fn fetch_artist_see_all_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    artist_id: &str,
    section_id: &str,
) -> Result<PageData, ApiError> {
    let body = crate::extended_endpoints::fetch_artist_view(
        client, sf, lang, artist_id, section_id, 0, 100,
    )
    .await?;

    let i18n = i18n_for_lang(lang);
    let default_title = match section_id {
        "top-songs" => i18n.t("Amuseic.Detail.TopSongs", &[]),
        "full-albums" => i18n.t("ASE.Web.Music.SideBar.Album", &[]),
        "singles" => "Singles & EPs".to_owned(),
        "live-albums" => "Live Albums".to_owned(),
        "compilation-albums" => i18n.t("Amuseic.Library.Compilations", &[]),
        "appears-on-albums" => "Appears On".to_owned(),
        "music-videos" => i18n.t("ASE.Web.Music.SideBar.MusicVideos", &[]),
        "playlists" => "Artist Playlists".to_owned(),
        "similar-artists" => "Similar Artists".to_owned(),
        _ => "See All".to_owned(),
    };
    let title = body
        .pointer("/attributes/title")
        .and_then(Value::as_str)
        .filter(|s| !s.is_empty())
        .map(ToOwned::to_owned)
        .unwrap_or(default_title);

    let mut pages = vec![body];
    for _ in 0..4 {
        let next_href = pages
            .last()
            .and_then(|b| b.get("next"))
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
            .map(ToOwned::to_owned);
        let Some(href) = next_href else {
            break;
        };
        let Ok(next_body) = crate::extended_endpoints::fetch_next_cursor(
            client,
            crate::client::AmpHost::Default,
            &href,
            lang,
        )
        .await
        else {
            break;
        };
        pages.push(next_body);
    }

    if section_id == "top-songs" {
        let mut tracks: Vec<TrackItem> = Vec::new();
        let mut seen: std::collections::HashSet<String> = std::collections::HashSet::new();
        for page in &pages {
            let mapper = ResourceMapper::from_response(page);
            for d in extract_data_identifiers(page) {
                let res = mapper.resource(&d.id, &d.resource_type).or_else(|| {
                    page.get("data").and_then(Value::as_array).and_then(|arr| {
                        arr.iter()
                            .find(|v| v.get("id").and_then(Value::as_str) == Some(d.id.as_str()))
                    })
                });
                if let Some(v) = res {
                    let tr = track_with_catalog_fallback(&mapper, v, (tracks.len() + 1) as u32);
                    if !tr.id.is_empty() && seen.insert(tr.id.clone()) {
                        tracks.push(tr);
                    }
                }
            }
        }
        return Ok(PageData {
            title,
            tracks,
            resource_id: artist_id.to_owned(),
            resource_kind: "artists".into(),
            ..Default::default()
        });
    }

    let wide = section_id == "music-videos";
    let mut items: Vec<LockupItem> = Vec::new();
    let mut seen: std::collections::HashSet<(String, String)> = std::collections::HashSet::new();
    for page in &pages {
        let mapper = ResourceMapper::from_response(page);
        for d in extract_data_identifiers(page) {
            let res = mapper.resource(&d.id, &d.resource_type).or_else(|| {
                page.get("data").and_then(Value::as_array).and_then(|arr| {
                    arr.iter()
                        .find(|v| v.get("id").and_then(Value::as_str) == Some(d.id.as_str()))
                })
            });
            if let Some(v) = res {
                let mut it = lockup_from_value(v);
                if wide {
                    it.aspect_ratio = "wide".into();
                }
                if !it.title.is_empty() && seen.insert((it.kind.clone(), it.id.clone())) {
                    items.push(it);
                }
            }
        }
    }

    Ok(PageData {
        title: title.clone(),
        shelves: vec![ShelfSection {
            id: format!("artist-see-all-{artist_id}-{section_id}"),
            title,
            kind: "grid".into(),
            items,
            hide_chevron: true,
            ..Default::default()
        }],
        resource_id: artist_id.to_owned(),
        resource_kind: "artists".into(),
        ..Default::default()
    })
}

pub async fn fetch_multiroom_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    id: &str,
) -> Result<PageData, ApiError> {
    let body = crate::extended_endpoints::fetch_multiroom(client, sf, lang, id).await?;
    let mapper = ResourceMapper::from_response(&body);
    let mr = extract_data_identifiers(&body)
        .first()
        .and_then(|d| mapper.resource(&d.id, &d.resource_type))
        .or_else(|| body.pointer("/data/0"));
    let title = mr
        .map(|r| attr_str(r, "name"))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "Browse".into());
    let mut shelves = parse_grouping_shelves(&body);
    if shelves.is_empty()
        && let Some(root) = mr
    {
        for child in mapper.related(root, "tabs") {
            let items: Vec<LockupItem> = mapper
                .related(child, "contents")
                .into_iter()
                .map(lockup_from_value)
                .filter(|l| !l.title.is_empty())
                .collect();
            if !items.is_empty() {
                shelves.push(ShelfSection {
                    id: child
                        .get("id")
                        .and_then(Value::as_str)
                        .unwrap_or("")
                        .to_owned(),
                    title: attr_str(child, "name"),
                    kind: "lockup".into(),
                    items,
                    ..Default::default()
                });
            }
        }
    }
    Ok(PageData {
        title,
        shelves,
        ..Default::default()
    })
}

pub async fn fetch_charts_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    kind: Option<&str>,
    genre: Option<&str>,
) -> Result<PageData, ApiError> {
    let body = crate::extended_endpoints::fetch_charts(client, sf, lang, genre).await?;
    let mapper = ResourceMapper::from_response(&body);
    let mut shelves = Vec::new();
    let kind_filter = kind
        .map(str::trim)
        .filter(|s| !s.is_empty() && *s != "all")
        .map(|k| match k {
            "top-songs" | "songs" => "songs",
            "top-albums" | "albums" => "albums",
            "top-playlists" | "playlists" => "playlists",
            "top-music-videos" | "music-videos" => "music-videos",
            "city-charts" | "cityCharts" => "cityCharts",
            "daily-top-100" | "dailyGlobalTopCharts" => "dailyGlobalTopCharts",
            other => other,
        });

    if let Some(results) = body.get("results").and_then(Value::as_object) {
        let preferred_order = [
            "songs",
            "albums",
            "playlists",
            "music-videos",
            "dailyGlobalTopCharts",
            "cityCharts",
        ];
        let mut keys: Vec<&String> = Vec::new();
        for pref in preferred_order {
            if let Some((k, _)) = results.get_key_value(pref) {
                keys.push(k);
            }
        }
        for k in results.keys() {
            if !keys.contains(&k) {
                keys.push(k);
            }
        }

        for group_key in keys {
            if let Some(want) = kind_filter
                && group_key != want
            {
                continue;
            }
            let Some(arr) = results.get(group_key).and_then(Value::as_array) else {
                continue;
            };
            for chart in arr {
                let chart_title = chart
                    .get("name")
                    .and_then(Value::as_str)
                    .unwrap_or(group_key)
                    .to_owned();
                let Some(entries) = chart.get("data").and_then(Value::as_array) else {
                    continue;
                };
                if group_key == "songs" {
                    let tracks: Vec<TrackItem> = entries
                        .iter()
                        .enumerate()
                        .map(|(idx, entry)| {
                            let resolved = entry
                                .get("id")
                                .and_then(Value::as_str)
                                .zip(entry.get("type").and_then(Value::as_str))
                                .and_then(|(id, t)| mapper.resource(id, t))
                                .unwrap_or(entry);
                            track_with_catalog_fallback(&mapper, resolved, (idx + 1) as u32)
                        })
                        .filter(|t| !t.title.is_empty())
                        .collect();
                    if !tracks.is_empty() {
                        shelves.push(ShelfSection {
                            id: format!("chart-{group_key}-{}", shelves.len()),
                            title: chart_title,
                            kind: "song_grid".into(),
                            items: Vec::new(),
                            tracks,
                            hide_chevron: true,
                            ..Default::default()
                        });
                    }
                } else {
                    let is_wide = group_key == "music-videos";
                    let mut items = Vec::new();
                    for entry in entries {
                        let resolved = entry
                            .get("id")
                            .and_then(Value::as_str)
                            .zip(entry.get("type").and_then(Value::as_str))
                            .and_then(|(id, t)| mapper.resource(id, t))
                            .unwrap_or(entry);
                        let mut l = lockup_from_value(resolved);
                        if is_wide {
                            l.aspect_ratio = "wide".into();
                        }
                        if !l.title.is_empty() {
                            items.push(l);
                        }
                    }
                    if !items.is_empty() {
                        shelves.push(ShelfSection {
                            id: format!("chart-{group_key}-{}", shelves.len()),
                            title: chart_title,
                            kind: "lockup".into(),
                            items,
                            hide_chevron: true,
                            ..Default::default()
                        });
                    }
                }
            }
        }
    }
    let i18n = i18n_for_lang(lang);
    Ok(PageData {
        title: i18n.t("FUSE.TopCharts.SectionTitle", &[]),
        genre: genre.unwrap_or("").to_owned(),
        shelves,
        ..Default::default()
    })
}

pub async fn fetch_replay_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
) -> Result<PageData, ApiError> {
    let mut shelves = Vec::new();
    let mut replay_summary_json = String::new();
    let has_user = client.has_user_token().await;
    if has_user {
        let sum_q = AmpQuery::new(lang)
            .param("filter[period]", "year")
            .param("views", "top-artists,top-albums,top-songs")
            .param("include", "artists,albums,songs");
        if let Ok(sum_body) = client
            .get_json("/v1/me/music-summaries/search", &sum_q)
            .await
        {
            let sum_mapper = ResourceMapper::from_response(&sum_body);
            if let Some(summary) = extract_data_identifiers(&sum_body)
                .first()
                .and_then(|d| sum_mapper.resource(&d.id, &d.resource_type))
                .or_else(|| sum_body.pointer("/data/0"))
            {
                let year = summary
                    .pointer("/attributes/year")
                    .and_then(Value::as_u64)
                    .unwrap_or(0);
                let listen_time_sec = summary
                    .pointer("/attributes/listenTimeInSeconds")
                    .or_else(|| summary.pointer("/attributes/totalListenTimeInSeconds"))
                    .and_then(Value::as_u64)
                    .unwrap_or(0);
                let minutes_listened = summary
                    .pointer("/attributes/listenTimeInMinutes")
                    .and_then(Value::as_u64)
                    .unwrap_or(listen_time_sec / 60);
                let total_artists = summary
                    .pointer("/attributes/totalArtists")
                    .or_else(|| summary.pointer("/attributes/artistCount"))
                    .and_then(Value::as_u64)
                    .unwrap_or(0);
                let total_songs = summary
                    .pointer("/attributes/totalSongs")
                    .or_else(|| summary.pointer("/attributes/songCount"))
                    .and_then(Value::as_u64)
                    .unwrap_or(0);
                let top_artist = summary
                    .pointer("/views/top-artists/data/0")
                    .and_then(|r| {
                        let id = r.get("id").and_then(Value::as_str)?;
                        let ty = r.get("type").and_then(Value::as_str).unwrap_or("artists");
                        sum_mapper.resource(id, ty).or(Some(r))
                    })
                    .map(|v| attr_str(v, "name"))
                    .unwrap_or_default();
                let top_album = summary
                    .pointer("/views/top-albums/data/0")
                    .and_then(|r| {
                        let id = r.get("id").and_then(Value::as_str)?;
                        let ty = r.get("type").and_then(Value::as_str).unwrap_or("albums");
                        sum_mapper.resource(id, ty).or(Some(r))
                    })
                    .map(|v| attr_str(v, "name"))
                    .unwrap_or_default();
                let top_song = summary
                    .pointer("/views/top-songs/data/0")
                    .and_then(|r| {
                        let id = r.get("id").and_then(Value::as_str)?;
                        let ty = r.get("type").and_then(Value::as_str).unwrap_or("songs");
                        sum_mapper.resource(id, ty).or(Some(r))
                    })
                    .map(|v| attr_str(v, "name"))
                    .unwrap_or_default();
                let summary_obj = serde_json::json!({
                    "year": year,
                    "minutesListened": minutes_listened,
                    "totalArtists": total_artists,
                    "totalSongs": total_songs,
                    "topArtist": top_artist,
                    "topAlbum": top_album,
                    "topSong": top_song,
                });
                if let Ok(s) = serde_json::to_string(&summary_obj) {
                    replay_summary_json = s;
                }
            }
        }

        let q = AmpQuery::new(lang)
            .param("limit", "100")
            .param("include", "catalog");
        if let Ok(body) = client.get_json("/v1/me/library/playlists", &q).await {
            let mapper = ResourceMapper::from_response(&body);
            let mut replay_items: Vec<LockupItem> = Vec::new();
            for ident in extract_data_identifiers(&body) {
                let Some(res) = mapper.resource(&ident.id, &ident.resource_type) else {
                    continue;
                };
                let cat = mapper.related(res, "catalog").into_iter().next();
                let pl_type = res
                    .pointer("/attributes/playlistType")
                    .or_else(|| cat.and_then(|c| c.pointer("/attributes/playlistType")))
                    .and_then(Value::as_str)
                    .unwrap_or("");
                let name = attr_str(res, "name");
                let is_replay = pl_type == "replay"
                    || name.starts_with("Replay ")
                    || name.starts_with("Replay:")
                    || name.eq_ignore_ascii_case("Replay");
                if !is_replay {
                    continue;
                }
                let mut l = lockup_from_value(res);
                if let Some(c) = cat {
                    if l.artwork_url.is_empty() {
                        l.artwork_url = artwork_from_value(c, 300);
                    }
                    if l.catalog_id.is_empty() {
                        l.catalog_id = c.get("id").and_then(Value::as_str).unwrap_or("").to_owned();
                    }
                }
                replay_items.push(l);
            }
            replay_items.sort_by(|a, b| b.title.cmp(&a.title));
            if !replay_items.is_empty() {
                shelves.push(ShelfSection {
                    id: "replay-playlists".into(),
                    title: "Your Replay Mixes".into(),
                    kind: "lockup".into(),
                    items: replay_items,
                    hide_chevron: true,
                    ..Default::default()
                });
            }
        }

        let hr_q = AmpQuery::new(lang).param("limit", "20");
        if let Ok(hr_body) = client
            .get_json("/v1/me/history/heavy-rotation", &hr_q)
            .await
        {
            let hr_mapper = ResourceMapper::from_response(&hr_body);
            let hr_items: Vec<LockupItem> = extract_data_identifiers(&hr_body)
                .into_iter()
                .filter_map(|ident| hr_mapper.resource(&ident.id, &ident.resource_type))
                .map(lockup_from_value)
                .filter(|l| !l.title.is_empty())
                .collect();
            if !hr_items.is_empty() {
                shelves.push(ShelfSection {
                    id: "replay-heavy-rotation".into(),
                    title: "Heavy Rotation".into(),
                    kind: "lockup".into(),
                    items: hr_items,
                    hide_chevron: true,
                    ..Default::default()
                });
            }
        }
    }

    Ok(PageData {
        title: "Replay".into(),
        subtitle: if has_user {
            "Your top songs, albums, and artists across every year.".into()
        } else {
            "Sign in to see your Apple Music Replay mixes and listening insights.".into()
        },
        share_url: format!("https://replay.music.apple.com/{sf}"),
        replay_summary_json,
        shelves,
        ..Default::default()
    })
}

pub async fn fetch_home_recommendations_voice(
    client: &AmpClient,
    lang: &str,
) -> Result<PageData, ApiError> {
    let tz = local_timezone_offset();
    let q = AmpQuery::new(lang)
        .with_timezone(tz)
        .param("name", "listen-now")
        .param("meta", "vacToken")
        .add_to_set(
            "displayFilter[kind]",
            &["MusicCardShelf", "MusicHorizontalLockupGrid"],
        )
        .add_to_set("types", &["albums", "playlists", "stations"])
        .add_to_set("with", &["marketingItems", "voice"])
        .add_to_set("extend", &["plainEditorialNotes"]);
    let body = client.get_json("/v1/me/recommendations", &q).await?;
    Ok(parse_recommendations_page(&body))
}
