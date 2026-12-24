use super::mapping::{
    artwork_from_value, attr_str, editorial_artwork_from_value, extract_resource_artists,
    i18n_for_lang, lockup_from_value, resolve_or_inline, track_with_catalog_fallback,
};
use crate::client::{AmpClient, ApiError};
use crate::query::AmpQuery;
use amuseic_core::artwork::{ArtworkFormat, format_artwork_url};
use amuseic_core::models::{ArtistCredit, LockupItem, PageData, ShelfSection, TrackItem};
use amuseic_core::resource_map::{ResourceMapper, extract_data_identifiers};
use serde_json::Value;

pub async fn fetch_search_landing(
    client: &AmpClient,
    sf: &str,
    lang: &str,
) -> Result<PageData, ApiError> {
    let q = AmpQuery::new(lang)
        .param("name", "search-landing")
        .param("omit[resource]", "autos")
        .set_art_url(&["c", "f"])
        .add_to_set("extend", &["editorialArtwork"])
        .add_to_set(
            "types",
            &["activities", "apple-curators", "editorial-items"],
        );

    let body = client
        .get_edge_json(&format!("/v1/recommendations/{sf}"), &q)
        .await?;

    let mapper = ResourceMapper::from_response(&body);
    let mut shelves = Vec::new();

    let build_category_lockup = |v: &Value| -> Option<LockupItem> {
        let mut l = lockup_from_value(v);
        if l.title.is_empty() {
            l.title = attr_str(v, "shortName");
        }
        if l.title.is_empty() {
            l.title = v
                .pointer("/attributes/editorialNotes/name")
                .and_then(Value::as_str)
                .unwrap_or("")
                .to_owned();
        }
        if let Some(sub_hero) = v
            .pointer("/attributes/editorialArtwork/subscriptionHero/url")
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
        {
            l.artwork_url = format_artwork_url(
                sub_hero,
                480,
                270,
                Some("sr"),
                None,
                ArtworkFormat::Jpeg,
                2.0,
            );
        } else if let Some(hero) = editorial_artwork_from_value(v, 480, 270) {
            l.artwork_url = hero;
        }
        let raw_url = attr_str(v, "url");
        if let Some(stripped) = raw_url.strip_prefix("https://music.apple.com") {
            let parts: Vec<&str> = stripped.trim_start_matches('/').split('/').collect();
            if parts.len() >= 2 && parts[0].len() == 2 {
                l.route_path = format!("/{}", parts[1..].join("/"));
            } else if !stripped.is_empty() {
                l.route_path = stripped.to_owned();
            }
        }
        if l.route_path.is_empty() && !l.id.is_empty() {
            l.route_path = match l.kind.as_str() {
                "apple-curators" | "curators" => format!("/curator/{}", l.id),
                "activities" => format!("/grouping/{}", l.id),
                "editorial-items" => format!("/room/{}", l.id),
                _ => format!(
                    "/search?term={}",
                    url::form_urlencoded::byte_serialize(
                        l.title.replace("Apple Music ", "").as_bytes()
                    )
                    .collect::<String>()
                ),
            };
        }
        l.aspect_ratio = "wide".into();
        if !l.artwork_url.is_empty() && !l.title.is_empty() {
            Some(l)
        } else {
            None
        }
    };

    let mut seen_ids = std::collections::HashSet::new();
    let mut merged_items = Vec::new();
    let mut merged_title: Option<String> = None;
    for rec in extract_data_identifiers(&body)
        .into_iter()
        .filter_map(|ident| mapper.resource(&ident.id, &ident.resource_type))
    {
        if merged_title.is_none()
            && let Some(t) = rec
                .pointer("/attributes/title/stringForDisplay")
                .and_then(Value::as_str)
                .filter(|s| !s.is_empty())
        {
            merged_title = Some(t.to_owned());
        }
        for res in mapper.related(rec, "contents") {
            if let Some(l) = build_category_lockup(res)
                && seen_ids.insert(l.id.clone())
            {
                merged_items.push(l);
            }
        }
    }
    let i18n = i18n_for_lang(lang);
    let browse_categories_label = i18n.t("Amuseic.Search.BrowseCategories", &[]);
    if !merged_items.is_empty() {
        shelves.push(ShelfSection {
            id: "search-landing-categories".into(),
            title: merged_title.unwrap_or_else(|| browse_categories_label.clone()),
            kind: "category_grid".into(),
            items: merged_items,
            tracks: Vec::new(),
            ..Default::default()
        });
    }

    if shelves.is_empty() {
        let mut items = Vec::new();
        for rtype in ["activities", "apple-curators", "editorial-items"] {
            for v in mapper.resources_for_type(rtype) {
                if let Some(l) = build_category_lockup(v)
                    && seen_ids.insert(l.id.clone())
                {
                    items.push(l);
                }
            }
        }
        if !items.is_empty() {
            shelves.push(ShelfSection {
                id: "search-landing-categories".into(),
                title: browse_categories_label,
                kind: "category_grid".into(),
                items,
                tracks: Vec::new(),
                ..Default::default()
            });
        }
    }

    Ok(PageData {
        title: i18n.t("ASE.Web.Music.Search.Pageheader", &[]),
        shelves,
        ..Default::default()
    })
}

#[derive(Debug, Clone, serde::Serialize, serde::Deserialize)]
pub struct SearchSuggestionItem {
    pub kind: String,
    pub id: String,
    pub title: String,
    pub subtitle: String,
    pub artwork_url: String,
    pub route: String,
    pub search_term: String,
}

pub async fn fetch_search_suggestion_items(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    term: &str,
) -> Result<Vec<SearchSuggestionItem>, ApiError> {
    let q = AmpQuery::new(lang)
        .param("term", term)
        .param("kinds", "terms,topResults")
        .param(
            "fields[albums]",
            "artistName,artwork,contentRating,name,playParams,url",
        )
        .param("fields[artists]", "url,name,artwork")
        .add_to_set("with", &["naturalLanguage"])
        .add_to_set(
            "types",
            &[
                "activities",
                "albums",
                "artists",
                "editorial-items",
                "music-movies",
                "music-videos",
                "playlists",
                "record-labels",
                "songs",
                "stations",
                "tv-episodes",
            ],
        )
        .param("limit[results:terms]", "5")
        .param("limit[results:topResults]", "10")
        .param("omit[resource]", "autos")
        .set_art_url(&["c", "f"]);

    let body = client
        .get_edge_json(&format!("/v1/catalog/{sf}/search/suggestions"), &q)
        .await?;

    Ok(parse_search_suggestion_items_for_lang(&body, lang))
}

pub fn parse_search_suggestion_items(body: &Value) -> Vec<SearchSuggestionItem> {
    parse_search_suggestion_items_for_lang(body, "en-GB")
}

pub fn parse_search_suggestion_items_for_lang(
    body: &Value,
    lang: &str,
) -> Vec<SearchSuggestionItem> {
    let mapper = ResourceMapper::from_response(body);
    let i18n = i18n_for_lang(lang);
    let mut items = Vec::new();
    let mut seen_terms = std::collections::HashSet::new();
    let mut seen_ids = std::collections::HashSet::new();

    if let Some(arr) = body
        .pointer("/results/suggestions")
        .and_then(Value::as_array)
    {
        for s in arr {
            let kind = s.get("kind").and_then(Value::as_str).unwrap_or("");
            if kind == "topResults" || s.get("content").is_some() {
                if let Some(content) = s.get("content") {
                    let res = resolve_or_inline(&mapper, content);
                    let id = res
                        .get("id")
                        .and_then(Value::as_str)
                        .or_else(|| content.get("id").and_then(Value::as_str))
                        .unwrap_or("")
                        .to_owned();
                    let rtype = res
                        .get("type")
                        .and_then(Value::as_str)
                        .or_else(|| content.get("type").and_then(Value::as_str))
                        .unwrap_or("")
                        .to_owned();
                    let title = attr_str(res, "name");
                    if id.is_empty() || title.is_empty() {
                        continue;
                    }
                    if !seen_ids.insert((rtype.clone(), id.clone())) {
                        continue;
                    }
                    let artist = attr_str(res, "artistName");
                    let curator = attr_str(res, "curatorName");
                    let type_label = match rtype.as_str() {
                        "songs" => i18n.t("ASE.Web.Music.SongsListHeaders.song", &[]),
                        "albums" => i18n.t("ASE.Web.Music.SongsListHeaders.album", &[]),
                        "artists" => i18n.t("ASE.Web.Music.SongsListHeaders.artist", &[]),
                        "playlists" => i18n.t("ASE.Web.Music.IXDisplayableKind.playlist.one", &[]),
                        "music-videos" => i18n.t("Amuseic.Search.Kind.MusicVideo", &[]),
                        "stations" => i18n.t("Amuseic.Search.Kind.Station", &[]),
                        _ => String::new(),
                    };
                    let subtitle = if !artist.is_empty() && !type_label.is_empty() {
                        format!("{type_label} \u{00B7} {artist}")
                    } else if !curator.is_empty() && !type_label.is_empty() {
                        format!("{type_label} \u{00B7} {curator}")
                    } else if !artist.is_empty() {
                        artist
                    } else {
                        type_label
                    };
                    let route = match rtype.as_str() {
                        "albums" => format!("/album/{id}"),
                        "artists" => format!("/artist/{id}"),
                        "playlists" => format!("/playlist/{id}"),
                        "songs" => format!("/song/{id}"),
                        "music-videos" => format!("/music-video/{id}"),
                        "stations" => format!("/radio/{id}"),
                        "curators" | "apple-curators" => format!("/curator/{id}"),
                        _ => format!("/search?term={title}"),
                    };
                    let artwork_url = artwork_from_value(res, 80);
                    items.push(SearchSuggestionItem {
                        kind: rtype,
                        id,
                        title: title.clone(),
                        subtitle,
                        artwork_url,
                        route,
                        search_term: title,
                    });
                }
            } else {
                let disp = s
                    .get("displayTerm")
                    .or_else(|| s.get("searchTerm"))
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .trim()
                    .to_owned();
                let sterm = s
                    .get("searchTerm")
                    .or_else(|| s.get("displayTerm"))
                    .and_then(Value::as_str)
                    .unwrap_or("")
                    .trim()
                    .to_owned();
                if !disp.is_empty() && seen_terms.insert(disp.to_lowercase()) {
                    items.push(SearchSuggestionItem {
                        kind: "term".into(),
                        id: String::new(),
                        title: disp,
                        subtitle: String::new(),
                        artwork_url: String::new(),
                        route: String::new(),
                        search_term: sterm,
                    });
                }
            }
        }
    }
    items
}

pub async fn fetch_track_artists_and_relations(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    track_id: &str,
    track_kind: &str,
) -> (String, String, Vec<ArtistCredit>) {
    let tid_trim = track_id.trim();
    if tid_trim.is_empty()
        || tid_trim.starts_with("ra.")
        || tid_trim.starts_with("st.")
        || track_kind == "stations"
        || track_kind == "radio-stations"
    {
        return (String::new(), String::new(), Vec::new());
    }
    let is_lib = track_id.starts_with("i.") || track_kind.starts_with("library-");
    let (path, q) = if is_lib {
        (
            format!("/v1/me/library/songs/{track_id}"),
            AmpQuery::new(lang)
                .param("include", "catalog,artists,albums")
                .param("include[songs]", "artists,albums")
                .param("fields[artists]", "name,url"),
        )
    } else {
        (
            format!("/v1/catalog/{sf}/songs/{track_id}"),
            AmpQuery::new(lang)
                .param("include", "artists,albums")
                .param("fields[artists]", "name,url"),
        )
    };
    let Ok(body) = client.get_json(&path, &q).await else {
        return (String::new(), String::new(), Vec::new());
    };
    let mapper = ResourceMapper::from_response(&body);
    let Some(song) = super::mapping::primary_resource_opt(&body, &mapper) else {
        return (String::new(), String::new(), Vec::new());
    };

    let mut artists = extract_resource_artists(song, &mapper);
    let mut artist_id = song
        .pointer("/relationships/artists/data/0/id")
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();
    let mut album_id = song
        .pointer("/relationships/albums/data/0/id")
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();

    if let Some(cat_id) = song
        .pointer("/relationships/catalog/data/0/id")
        .and_then(Value::as_str)
        .filter(|s| !s.is_empty())
    {
        let needs_catalog_artists = artists.is_empty()
            || artists
                .iter()
                .any(|a| a.id.starts_with("r.") || a.name.is_empty());
        if artist_id.is_empty()
            || album_id.is_empty()
            || artist_id.starts_with("r.")
            || album_id.starts_with("l.")
            || needs_catalog_artists
        {
            let cq = AmpQuery::new(lang)
                .param("include", "artists,albums")
                .param("fields[artists]", "name,url");
            if let Ok(cbody) = client
                .get_json(&format!("/v1/catalog/{sf}/songs/{cat_id}"), &cq)
                .await
            {
                let cmapper = ResourceMapper::from_response(&cbody);
                if let Some(cs) = super::mapping::primary_resource_opt(&cbody, &cmapper) {
                    let cat_artists = extract_resource_artists(cs, &cmapper);
                    if !cat_artists.is_empty() {
                        artists = cat_artists;
                    }
                    if let Some(aid) = cs
                        .pointer("/relationships/artists/data/0/id")
                        .and_then(Value::as_str)
                        .filter(|s| !s.is_empty())
                    {
                        artist_id = aid.to_owned();
                    }
                    if let Some(albid) = cs
                        .pointer("/relationships/albums/data/0/id")
                        .and_then(Value::as_str)
                        .filter(|s| !s.is_empty())
                    {
                        album_id = albid.to_owned();
                    }
                }
            }
        }
    }

    if artist_id.is_empty()
        && let Some(first) = artists.first()
    {
        artist_id = first.id.clone();
    }

    (artist_id, album_id, artists)
}

pub async fn fetch_track_relations(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    track_id: &str,
    track_kind: &str,
) -> (String, String) {
    let (artist_id, album_id, _) =
        fetch_track_artists_and_relations(client, sf, lang, track_id, track_kind).await;
    (artist_id, album_id)
}

pub async fn resolve_artist_id_by_name(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    artist_name: &str,
) -> Option<String> {
    let needle = artist_name.trim();
    if needle.is_empty() {
        return None;
    }
    let q = AmpQuery::new(lang)
        .param("term", needle)
        .param("types", "artists")
        .param("limit", "5")
        .param("fields[artists]", "name");
    let body = client
        .get_json(&format!("/v1/catalog/{sf}/search"), &q)
        .await
        .ok()?;
    let artists = body.pointer("/results/artists/data")?.as_array()?;
    let needle_lower = needle.to_ascii_lowercase();
    for item in artists {
        let name = item
            .pointer("/attributes/name")
            .and_then(Value::as_str)
            .unwrap_or("")
            .trim();
        if name.to_ascii_lowercase() == needle_lower
            && let Some(id) = item
                .get("id")
                .and_then(Value::as_str)
                .filter(|s| !s.is_empty())
        {
            return Some(id.to_owned());
        }
    }
    artists
        .first()
        .and_then(|item| item.get("id").and_then(Value::as_str))
        .filter(|s| !s.is_empty())
        .map(ToOwned::to_owned)
}

pub async fn fetch_search_suggestions(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    term: &str,
) -> Result<Vec<String>, ApiError> {
    let q = AmpQuery::new(lang)
        .param("term", term)
        .param("kinds", "terms,topResults")
        .param(
            "fields[albums]",
            "artistName,artwork,contentRating,name,playParams,url",
        )
        .param("fields[artists]", "url,name,artwork")
        .add_to_set("with", &["naturalLanguage"])
        .add_to_set(
            "types",
            &[
                "activities",
                "albums",
                "artists",
                "editorial-items",
                "music-movies",
                "music-videos",
                "playlists",
                "record-labels",
                "songs",
                "stations",
                "tv-episodes",
            ],
        )
        .param("limit[results:terms]", "5")
        .param("limit[results:topResults]", "10")
        .param("omit[resource]", "autos")
        .set_art_url(&["c", "f"]);

    let body = client
        .get_edge_json(&format!("/v1/catalog/{sf}/search/suggestions"), &q)
        .await?;

    Ok(parse_search_suggestions_response(&body))
}

pub(super) fn parse_search_suggestions_response(body: &Value) -> Vec<String> {
    let mapper = ResourceMapper::from_response(body);
    let mut suggestions = Vec::new();
    let mut seen = std::collections::HashSet::new();
    if let Some(arr) = body
        .pointer("/results/suggestions")
        .and_then(Value::as_array)
    {
        for s in arr {
            let resolved_top = s
                .get("content")
                .map(|c| resolve_or_inline(&mapper, c))
                .and_then(|res| res.pointer("/attributes/name").and_then(Value::as_str))
                .map(str::to_owned);
            let candidate = s
                .get("displayTerm")
                .or_else(|| s.get("searchTerm"))
                .and_then(Value::as_str)
                .map(str::to_owned)
                .or(resolved_top);
            if let Some(disp) = candidate
                .map(|c| c.trim().to_owned())
                .filter(|c| !c.is_empty())
                && seen.insert(disp.to_lowercase())
            {
                suggestions.push(disp);
            }
        }
    }
    suggestions
}

pub async fn fetch_search_results(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    term: &str,
) -> Result<PageData, ApiError> {
    let q = AmpQuery::new(lang)
        .param("term", term)
        .param("limit", "21")
        .add_to_set(
            "types",
            &[
                "activities",
                "albums",
                "apple-curators",
                "artists",
                "curators",
                "editorial-items",
                "music-movies",
                "music-videos",
                "playlists",
                "record-labels",
                "songs",
                "stations",
                "tv-episodes",
                "uploaded-videos",
            ],
        )
        .add_to_set("extend", &["artistUrl"])
        .add_to_set(
            "with",
            &[
                "serverBubbles",
                "lyrics",
                "lyricHighlights",
                "subtitles",
                "naturalLanguage",
            ],
        )
        .param("art[music-videos:url]", "c")
        .param("relate[albums]", "artists")
        .param("relate[songs]", "albums")
        .param("include[albums]", "artists")
        .param("include[songs]", "artists")
        .param("include[music-videos]", "artists")
        .param("include[stations]", "radio-show")
        .param("fields[artists]", "url,name,artwork")
        .param("fields[albums]", "artistName,artistUrl,artwork,contentRating,editorialArtwork,editorialNotes,name,playParams,releaseDate,url,trackCount")
        .param("omit[resource]", "autos");

    let mut body = client
        .get_edge_json(&format!("/v1/catalog/{sf}/search"), &q)
        .await?;

    if client.has_user_token().await
        && let Ok(social_body) =
            crate::extended_endpoints::fetch_social_search(client, sf, lang, term).await
    {
        if let (Some(dst_res), Some(src_res)) = (
            body.get_mut("resources").and_then(Value::as_object_mut),
            social_body.get("resources").and_then(Value::as_object),
        ) {
            for (rtype, map) in src_res {
                if let Some(src_map) = map.as_object() {
                    let entry = dst_res
                        .entry(rtype.clone())
                        .or_insert_with(|| Value::Object(serde_json::Map::new()));
                    if let Some(dst_map) = entry.as_object_mut() {
                        for (k, v) in src_map {
                            dst_map.insert(k.clone(), v.clone());
                        }
                    }
                }
            }
        }
        if let (Some(dst_results), Some(src_results)) = (
            body.get_mut("results").and_then(Value::as_object_mut),
            social_body.get("results").and_then(Value::as_object),
        ) {
            for key in ["playlist", "profile", "top"] {
                if let Some(src_group) = src_results.get(key) {
                    if let Some(dst_group) = dst_results.get_mut(key) {
                        if let (Some(dst_arr), Some(src_arr)) = (
                            dst_group.get_mut("data").and_then(Value::as_array_mut),
                            src_group.get("data").and_then(Value::as_array),
                        ) {
                            dst_arr.extend(src_arr.iter().cloned());
                        }
                    } else {
                        dst_results.insert(key.to_owned(), src_group.clone());
                    }
                }
            }
        }
    }

    Ok(parse_search_results_page_for_lang(&body, term, lang))
}

#[cfg(test)]
pub(super) fn parse_search_results_page(body: &Value, term: &str) -> PageData {
    parse_search_results_page_for_lang(body, term, "en-GB")
}

pub(super) fn parse_search_results_page_for_lang(
    body: &Value,
    term: &str,
    lang: &str,
) -> PageData {
    let mapper = ResourceMapper::from_response(body);
    let i18n = i18n_for_lang(lang);
    let mut shelves = Vec::new();
    let mut subtitle = String::new();

    if let Some(qc_text) = body
        .pointer("/results/queryContext/text")
        .and_then(Value::as_str)
        .filter(|s| !s.is_empty())
    {
        subtitle = qc_text.to_owned();
    }

    let Some(results) = body.get("results").and_then(Value::as_object) else {
        return PageData {
            title: format!("Results for \u{201c}{term}\u{201d}"),
            subtitle,
            shelves,
            ..Default::default()
        };
    };

    let mut order: Vec<String> = body
        .pointer("/meta/results/order")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(Value::as_str)
                .map(ToOwned::to_owned)
                .collect()
        })
        .unwrap_or_default();
    for fallback in [
        "top",
        "artist",
        "song",
        "album",
        "playlist",
        "profile",
        "curator",
        "category",
        "radio_show",
        "radio_episode",
        "record_label",
        "station",
        "music_video",
        "video_extra",
    ] {
        if !order.iter().any(|k| k == fallback) {
            order.push(fallback.to_owned());
        }
    }

    for group_key in order {
        let plural = match group_key.as_str() {
            "song" => "songs",
            "artist" => "artists",
            "album" => "albums",
            "playlist" => "playlists",
            "profile" => "social-profiles",
            "curator" => "curators",
            "category" => "activities",
            "radio_show" => "apple-curators",
            "radio_episode" => "radio-episodes",
            "record_label" => "record-labels",
            "station" => "stations",
            "music_video" => "music-videos",
            "video_extra" => "uploaded-videos",
            other => other,
        };
        let Some(sec) = results.get(&group_key).or_else(|| results.get(plural)) else {
            continue;
        };
        let Some(data) = sec.get("data").and_then(Value::as_array) else {
            continue;
        };
        if data.is_empty() {
            continue;
        }
        let fallback_title = match group_key.as_str() {
            "top" => "Top Results".to_owned(),
            "song" => i18n.t("ASE.Web.Music.SideBar.Songs", &[]),
            "artist" => i18n.t("ASE.Web.Music.SideBar.Artists", &[]),
            "album" => i18n.t("ASE.Web.Music.SideBar.Album", &[]),
            "playlist" => i18n.t("ASE.Web.Music.Library.Playlists", &[]),
            "profile" => "Profiles".to_owned(),
            "curator" => "Curators".to_owned(),
            "category" => "Categories".to_owned(),
            "radio_show" => "Radio Shows".to_owned(),
            "radio_episode" => "Radio Episodes".to_owned(),
            "record_label" => "Record Labels".to_owned(),
            "station" => "Stations".to_owned(),
            "music_video" => i18n.t("ASE.Web.Music.SideBar.MusicVideos", &[]),
            "video_extra" => "Video Extras".to_owned(),
            _ => "Results".to_owned(),
        };
        let title = sec
            .get("name")
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
            .map(ToOwned::to_owned)
            .unwrap_or(fallback_title);

        let norm_group_key = match group_key.as_str() {
            "song" => "songs",
            "album" => "albums",
            "artist" => "artists",
            "playlist" => "playlists",
            other => other,
        };

        if group_key == "song" || group_key == "songs" {
            let song_tracks: Vec<TrackItem> = data
                .iter()
                .enumerate()
                .map(|(idx, item)| {
                    let resolved = resolve_or_inline(&mapper, item);
                    let mut tr = track_with_catalog_fallback(&mapper, resolved, (idx + 1) as u32);
                    if let Some(s) =
                        extract_lyric_highlight(item).or_else(|| extract_lyric_highlight(resolved))
                    {
                        tr.lyrics_snippet = s;
                    }
                    tr
                })
                .collect();
            if !song_tracks.is_empty() {
                shelves.push(ShelfSection {
                    id: format!("search-{norm_group_key}"),
                    title,
                    kind: "song_grid".into(),
                    items: Vec::new(),
                    tracks: song_tracks,
                    ..Default::default()
                });
            }
            continue;
        }

        let is_wide = group_key == "music_video" || group_key == "video_extra";
        let items: Vec<LockupItem> = data
            .iter()
            .map(|item| {
                let resolved = resolve_or_inline(&mapper, item);
                let mut l = lockup_from_value(resolved);
                if is_wide {
                    l.aspect_ratio = "wide".into();
                }
                if let Some(s) =
                    extract_lyric_highlight(item).or_else(|| extract_lyric_highlight(resolved))
                {
                    l.lyrics_snippet = s;
                }
                l
            })
            .filter(|l| !l.title.is_empty())
            .collect();
        if !items.is_empty() {
            shelves.push(ShelfSection {
                id: format!("search-{norm_group_key}"),
                title,
                kind: if group_key == "top" {
                    "top_search_lockup".into()
                } else {
                    "lockup".into()
                },
                items,
                tracks: Vec::new(),
                ..Default::default()
            });
        }
    }

    if shelves.is_empty()
        && subtitle.is_empty()
        && let Some(reason) = body
            .pointer("/meta/results/reason/text")
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
    {
        subtitle = reason.to_owned();
    }

    PageData {
        title: format!("Results for \u{201c}{term}\u{201d}"),
        subtitle,
        shelves,
        ..Default::default()
    }
}

fn extract_lyric_highlight(item: &Value) -> Option<String> {
    let candidates = [
        item.pointer("/meta/lyricHighlights/0/text"),
        item.pointer("/meta/lyricHighlights/0"),
        item.pointer("/attributes/lyricHighlights/0/text"),
        item.pointer("/attributes/lyricHighlights/0"),
        item.pointer("/meta/lyricHighlight"),
        item.pointer("/meta/matchedLyrics"),
        item.pointer("/attributes/lyricsExcerpt/text"),
    ];
    for c in candidates.into_iter().flatten() {
        if let Some(s) = c.as_str() {
            let cleaned = s.replace("<em>", "").replace("</em>", "").trim().to_owned();
            if !cleaned.is_empty() {
                return Some(cleaned);
            }
        }
    }
    None
}
