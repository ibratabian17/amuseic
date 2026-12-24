use super::mapping::{artwork_from_value, attr_str, i18n_for_lang, lockup_from_value, view_title};
use crate::client::{AmpClient, ApiError};
use amuseic_core::models::{LockupItem, PageData, ShelfSection};
use amuseic_core::resource_map::ResourceMapper;
use serde_json::Value;

pub(super) fn concert_view_resources<'a>(
    mapper: &'a ResourceMapper,
    parent: &Value,
    view_key: &str,
) -> Vec<&'a Value> {
    let Some(arr) = parent
        .pointer(&format!("/views/{view_key}/data"))
        .and_then(Value::as_array)
    else {
        return Vec::new();
    };
    let mut out = Vec::with_capacity(arr.len());
    for entry in arr {
        let Some(id) = entry.get("id").and_then(Value::as_str) else {
            continue;
        };
        let rtype = entry
            .get("type")
            .and_then(Value::as_str)
            .unwrap_or("concerts");
        if let Some(res) = mapper.resource(id, rtype) {
            out.push(res);
        }
    }
    out
}

fn civil_from_unix_days(z: i64) -> (i64, u32, u32) {
    let z = z + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = (z - era * 146_097) as u64;
    let yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365;
    let y = yoe as i64 + era * 400;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = doy - (153 * mp + 2) / 5 + 1;
    let m = if mp < 10 { mp + 3 } else { mp - 9 };
    let y = if m <= 2 { y + 1 } else { y };
    (y, m as u32, d as u32)
}

fn concert_date_filter_for_preset(preset: Option<&str>) -> Option<String> {
    let p = preset?.trim();
    if p.is_empty() || p == "all" {
        return None;
    }
    let secs = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .ok()?
        .as_secs() as i64;
    let today_days = secs / 86_400;
    let dow = (today_days + 4).rem_euclid(7);
    let (start_d, end_d) = match p {
        "this-week" => (today_days, today_days + 7),
        "this-weekend" => {
            let days_to_fri = (5 - dow).rem_euclid(7);
            let fri = today_days + days_to_fri;
            (fri, fri + 2)
        }
        "this-month" => (today_days, today_days + 30),
        _ => return None,
    };
    let (y1, m1, d1) = civil_from_unix_days(start_d);
    let (y2, m2, d2) = civil_from_unix_days(end_d);
    Some(format!("{y1:04}-{m1:02}-{d1:02}..{y2:04}-{m2:02}-{d2:02}"))
}

fn format_concert_date_parts(iso: &str) -> (String, String, String) {
    let trimmed = iso.trim();
    if trimmed.len() < 10 {
        return (String::new(), String::new(), String::new());
    }
    let year = &trimmed[0..4];
    let month_num: u32 = trimmed[5..7].parse().unwrap_or(0);
    let day = trimmed[8..10].trim_start_matches('0');
    let day_str = if day.is_empty() { "1" } else { day };
    let month_abbr = match month_num {
        1 => "Jan",
        2 => "Feb",
        3 => "Mar",
        4 => "Apr",
        5 => "May",
        6 => "Jun",
        7 => "Jul",
        8 => "Aug",
        9 => "Sep",
        10 => "Oct",
        11 => "Nov",
        12 => "Dec",
        _ => "",
    };
    let month_nice = match month_num {
        1 => "Jan",
        2 => "Feb",
        3 => "Mar",
        4 => "Apr",
        5 => "May",
        6 => "Jun",
        7 => "Jul",
        8 => "Aug",
        9 => "Sep",
        10 => "Oct",
        11 => "Nov",
        12 => "Dec",
        _ => "",
    };
    let time_part = if trimmed.len() >= 16 && trimmed.as_bytes()[10] == b'T' {
        &trimmed[11..16]
    } else {
        ""
    };
    let readable = if !time_part.is_empty() {
        format!("{month_nice} {day_str}, {year} · {time_part}")
    } else {
        format!("{month_nice} {day_str}, {year}")
    };
    (month_abbr.to_owned(), day_str.to_owned(), readable)
}

fn venue_summary_from_concert(v: &Value, mapper: &ResourceMapper) -> (String, String) {
    let venue = mapper.related(v, "venues").into_iter().next();
    let Some(vn) = venue else {
        return (String::new(), String::new());
    };
    let vname = attr_str(vn, "name");
    let addr = vn
        .pointer("/attributes/structuredAddress/address")
        .and_then(Value::as_str)
        .unwrap_or("");
    let city = vn
        .pointer("/attributes/structuredAddress/city")
        .and_then(Value::as_str)
        .unwrap_or("");
    let region = vn
        .pointer("/attributes/structuredAddress/region")
        .and_then(Value::as_str)
        .unwrap_or("");
    let full_addr = match (!addr.is_empty(), !city.is_empty(), !region.is_empty()) {
        (true, true, true) => format!("{addr}, {city}, {region}"),
        (false, true, true) => format!("{city}, {region}"),
        (true, true, false) => format!("{addr}, {city}"),
        (false, true, false) => city.to_owned(),
        (true, false, _) => addr.to_owned(),
        _ => String::new(),
    };
    (vname, full_addr)
}

pub(super) fn concert_lockup_from_value(v: &Value, mapper: &ResourceMapper) -> LockupItem {
    let id = v.get("id").and_then(Value::as_str).unwrap_or("").to_owned();
    let artist = mapper.related(v, "artists").into_iter().next();
    let artist_name = artist.map(|a| attr_str(a, "name")).unwrap_or_default();
    let raw_name = attr_str(v, "name");
    let title = if !artist_name.is_empty() {
        artist_name.clone()
    } else if !raw_name.is_empty() {
        raw_name
    } else {
        "Upcoming Concert".to_owned()
    };
    let start_iso = attr_str(v, "startISODateTime");
    let (mon, day, readable_date) = format_concert_date_parts(&start_iso);
    let (venue_name, venue_addr) = venue_summary_from_concert(v, mapper);
    let venue_city = mapper
        .related(v, "venues")
        .into_iter()
        .next()
        .and_then(|vn| vn.pointer("/attributes/structuredAddress/city"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();
    let city_or_addr = if !venue_city.is_empty() {
        venue_city
    } else {
        venue_addr.clone()
    };
    let subtitle = match (!venue_name.is_empty(), !readable_date.is_empty()) {
        (true, true) => format!("{venue_name} · {readable_date}"),
        (true, false) => venue_name.clone(),
        (false, true) => readable_date.clone(),
        (false, false) => venue_addr.clone(),
    };
    let artwork_url = artist
        .map(|a| artwork_from_value(a, 360))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| artwork_from_value(v, 360));
    let eyebrow = if !mon.is_empty() && !day.is_empty() {
        format!("{mon}|{day}")
    } else {
        String::new()
    };
    let route_path = if !id.is_empty() {
        format!("/concerts/{id}")
    } else {
        "/concerts".to_owned()
    };
    LockupItem {
        id,
        kind: "concerts".into(),
        title,
        subtitle,
        eyebrow,
        description: city_or_addr,
        artwork_url,
        route_path,
        share_url: attr_str(v, "url"),
        ..Default::default()
    }
}

fn parse_concerts_hub_containers(body: &Value) -> Vec<ShelfSection> {
    let mapper = ResourceMapper::from_response(body);
    let Some(containers_obj) = body
        .pointer("/results/containers")
        .and_then(Value::as_object)
    else {
        return Vec::new();
    };
    let default_order: Vec<String> = [
        "favorite-artists-concerts",
        "popular-concerts",
        "concerts-this-week",
        "concerts-next-week",
        "all-upcoming-concerts",
        "more-upcoming-concerts",
    ]
    .iter()
    .map(|s| (*s).to_owned())
    .collect();

    let order: Vec<String> = body
        .pointer("/results/meta/containers/order")
        .and_then(Value::as_array)
        .map(|arr| {
            arr.iter()
                .filter_map(Value::as_str)
                .map(str::to_owned)
                .collect::<Vec<_>>()
        })
        .filter(|v| !v.is_empty())
        .unwrap_or(default_order);

    let mut shelves = Vec::new();
    for key in order {
        let Some(container) = containers_obj.get(&key) else {
            continue;
        };
        let sec_title = container
            .get("title")
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
            .map(str::to_owned)
            .unwrap_or_else(|| match key.as_str() {
                "favorite-artists-concerts" => "Favorite Artists".into(),
                "popular-concerts" => "Popular Concerts".into(),
                "concerts-this-week" => "Concerts This Week".into(),
                "concerts-next-week" => "Concerts Next Week".into(),
                "all-upcoming-concerts" => "All Upcoming Concerts".into(),
                "more-upcoming-concerts" => "More Upcoming Concerts".into(),
                _ => "Concerts".into(),
            });
        let Some(data_arr) = container.get("data").and_then(Value::as_array) else {
            continue;
        };
        let mut items = Vec::with_capacity(data_arr.len());
        for entry in data_arr {
            let Some(cid) = entry.get("id").and_then(Value::as_str) else {
                continue;
            };
            let ctype = entry
                .get("type")
                .and_then(Value::as_str)
                .unwrap_or("concerts");
            if let Some(res) = mapper.resource(cid, ctype) {
                let l = concert_lockup_from_value(res, &mapper);
                if !l.title.is_empty() {
                    items.push(l);
                }
            }
        }
        if !items.is_empty() {
            let kind = if key == "favorite-artists-concerts" || key == "popular-concerts" {
                "lockup"
            } else {
                "concert_list"
            };
            shelves.push(ShelfSection {
                id: format!("concerts-{key}"),
                title: sec_title,
                kind: kind.into(),
                items,
                ..Default::default()
            });
        }
    }
    shelves
}

pub async fn fetch_concerts_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    geo_hash: Option<&str>,
    date_preset: Option<&str>,
    genre_id: Option<&str>,
) -> Result<PageData, ApiError> {
    let hub_id = if sf.is_empty() { "us" } else { sf };
    let clean_geo = geo_hash.map(str::trim).filter(|s| !s.is_empty());
    let date_filter = concert_date_filter_for_preset(date_preset);
    let clean_genre = genre_id
        .map(str::trim)
        .filter(|s| !s.is_empty() && *s != "all");

    if clean_geo.is_none() && date_filter.is_none() && clean_genre.is_none() {
        let i18n = i18n_for_lang(lang);
        let cities = [
            ("dr5r", "MusicUI.ConcertsHub.GlobalHub.CityName.NewYork"),
            ("9q5c", "MusicUI.ConcertsHub.GlobalHub.CityName.LosAngeles"),
            ("gcpv", "MusicUI.ConcertsHub.GlobalHub.CityName.London"),
            ("xn76", "MusicUI.ConcertsHub.GlobalHub.CityName.Tokyo"),
            ("u09t", "MusicUI.ConcertsHub.GlobalHub.CityName.Paris"),
            ("r3gx", "MusicUI.ConcertsHub.GlobalHub.CityName.Sydney"),
            ("u33d", "MusicUI.ConcertsHub.GlobalHub.CityName.Berlin"),
            ("dpz8", "MusicUI.ConcertsHub.GlobalHub.CityName.Toronto"),
        ];
        let mut shelves = Vec::new();
        for (gh, city_key) in cities {
            let opts = crate::extended_endpoints::ConcertsHubOptions {
                geo_hash: Some(gh),
                date_filter: None,
                genre_ids: &[],
            };
            if let Ok(body) = crate::extended_endpoints::fetch_concerts_hub_with_options(
                client,
                lang,
                hub_id,
                &["popular-concerts"],
                opts,
            )
            .await
            {
                let mapper = ResourceMapper::from_response(&body);
                if let Some(data_arr) = body
                    .pointer("/results/containers/popular-concerts/data")
                    .and_then(Value::as_array)
                {
                    let mut seen_artists = std::collections::HashSet::new();
                    let mut items = Vec::new();
                    for entry in data_arr {
                        let Some(cid) = entry.get("id").and_then(Value::as_str) else {
                            continue;
                        };
                        let ctype = entry
                            .get("type")
                            .and_then(Value::as_str)
                            .unwrap_or("concerts");
                        let Some(res) = mapper.resource(cid, ctype) else {
                            continue;
                        };
                        if let Some(aid) = res
                            .pointer("/relationships/artists/data/0/id")
                            .and_then(Value::as_str)
                            && !seen_artists.insert(aid.to_owned())
                        {
                            continue;
                        }
                        let l = concert_lockup_from_value(res, &mapper);
                        if !l.title.is_empty() {
                            items.push(l);
                        }
                    }
                    if !items.is_empty() {
                        let city_label = i18n.t(city_key, &[]);
                        let shelf_title = body
                            .pointer("/results/containers/popular-concerts/title")
                            .and_then(Value::as_str)
                            .filter(|s| !s.is_empty() && s.contains(&city_label))
                            .map(str::to_owned)
                            .unwrap_or_else(|| {
                                i18n.t("Amuseic.Concert.PopularIn", &[("city", &city_label)])
                            });
                        shelves.push(ShelfSection {
                            id: format!("concerts-city-{gh}"),
                            title: shelf_title,
                            kind: "lockup".into(),
                            items,
                            ..Default::default()
                        });
                    }
                }
            }
        }
        shelves.sort_by_key(|s| std::cmp::Reverse(s.items.len()));
        return Ok(PageData {
            title: i18n.t("Amuseic.Routes.Concerts", &[]),
            concert_geo_hash: String::new(),
            concert_date_preset: "all".into(),
            shelves,
            ..Default::default()
        });
    }

    let containers = [
        "favorite-artists-concerts",
        "popular-concerts",
        "concerts-this-week",
        "concerts-next-week",
        "all-upcoming-concerts",
        "more-upcoming-concerts",
    ];
    let genre_slice: Vec<&str> = clean_genre.into_iter().collect();
    let opts = crate::extended_endpoints::ConcertsHubOptions {
        geo_hash: clean_geo,
        date_filter: date_filter.as_deref(),
        genre_ids: &genre_slice,
    };
    let body = crate::extended_endpoints::fetch_concerts_hub_with_options(
        client,
        lang,
        hub_id,
        &containers,
        opts,
    )
    .await?;

    let i18n = i18n_for_lang(lang);
    let mut shelves = parse_concerts_hub_containers(&body);
    if shelves.is_empty() {
        let mapper = ResourceMapper::from_response(&body);
        let items: Vec<LockupItem> = mapper
            .resources_for_type("concerts")
            .into_iter()
            .map(|c| concert_lockup_from_value(c, &mapper))
            .filter(|l| !l.title.is_empty())
            .collect();
        if !items.is_empty() {
            shelves.push(ShelfSection {
                id: "concerts-hub".into(),
                title: i18n.t("MusicUI.ArtistConcertsPage.Eyebrow", &[]),
                kind: "lockup".into(),
                items,
                ..Default::default()
            });
        }
    }

    Ok(PageData {
        title: i18n.t("Amuseic.Routes.Concerts", &[]),
        concert_geo_hash: clean_geo.unwrap_or("").to_owned(),
        concert_date_preset: date_preset.unwrap_or("all").to_owned(),
        shelves,
        ..Default::default()
    })
}

pub async fn fetch_concert_detail_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    id: &str,
) -> Result<PageData, ApiError> {
    let body = crate::extended_endpoints::fetch_concert_detail(client, sf, lang, id).await?;
    let mapper = ResourceMapper::from_response(&body);
    let concert = super::mapping::primary_resource_with_types(&body, &mapper, &["concerts"]);

    let Some(c) = concert else {
        return Ok(PageData {
            title: "Concert".into(),
            resource_id: id.to_owned(),
            resource_kind: "concerts".into(),
            ..Default::default()
        });
    };

    let artists = mapper.related(c, "artists");
    let primary_artist = artists.first().copied();
    let artist_id = primary_artist
        .and_then(|a| a.get("id"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();
    let artist_name = primary_artist
        .map(|a| attr_str(a, "name"))
        .unwrap_or_default();

    let raw_title = attr_str(c, "name");
    let title = if !raw_title.is_empty() {
        raw_title
    } else if !artist_name.is_empty() {
        artist_name.clone()
    } else {
        "Concert".to_owned()
    };

    let start_iso = attr_str(c, "startISODateTime");
    let timezone = attr_str(c, "timezone");
    let (_, _, readable_date) = format_concert_date_parts(&start_iso);
    let (venue_name, venue_addr) = venue_summary_from_concert(c, &mapper);

    let mut tickets_list: Vec<Value> = Vec::new();
    if let Some(arr) = c.pointer("/attributes/tickets").and_then(Value::as_array) {
        for t in arr {
            let url = t.get("url").and_then(Value::as_str).unwrap_or("");
            if url.is_empty() {
                continue;
            }
            let name = t
                .pointer("/dataProvider/name")
                .or_else(|| t.get("vendor"))
                .and_then(Value::as_str)
                .filter(|s| !s.is_empty())
                .unwrap_or("Get Tickets");
            tickets_list.push(serde_json::json!({
                "name": name,
                "url": url,
            }));
        }
    }
    let primary_ticket_url = tickets_list
        .first()
        .and_then(|t| t.get("url"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();
    let ticket_provider = c
        .pointer("/attributes/eventDataProviders/0/name")
        .or_else(|| c.pointer("/attributes/ticketDataProvider/name"))
        .and_then(Value::as_str)
        .unwrap_or("")
        .to_owned();

    let artwork_url = {
        let own = artwork_from_value(c, 500);
        if !own.is_empty() {
            own
        } else {
            primary_artist
                .map(|a| artwork_from_value(a, 500))
                .unwrap_or_default()
        }
    };

    let mut shelves = Vec::new();

    let playlists: Vec<LockupItem> = mapper
        .related(c, "playlists")
        .into_iter()
        .map(lockup_from_value)
        .filter(|l| !l.title.is_empty())
        .collect();
    if !playlists.is_empty() {
        shelves.push(ShelfSection {
            id: "concert-setlist".into(),
            title: "Set List".into(),
            kind: "lockup".into(),
            items: playlists,
            ..Default::default()
        });
    }

    let i18n = i18n_for_lang(lang);
    let artist_items: Vec<LockupItem> = artists
        .into_iter()
        .map(lockup_from_value)
        .filter(|l| !l.title.is_empty())
        .collect();
    if !artist_items.is_empty() {
        shelves.push(ShelfSection {
            id: "concert-artists".into(),
            title: i18n.t("ASE.Web.Music.SideBar.Artists", &[]),
            kind: "circle_lockup".into(),
            items: artist_items,
            ..Default::default()
        });
    }

    let more_items: Vec<LockupItem> = concert_view_resources(&mapper, c, "more-upcoming-concerts")
        .into_iter()
        .map(|mc| concert_lockup_from_value(mc, &mapper))
        .filter(|l| !l.title.is_empty() && l.id != id)
        .collect();
    if !more_items.is_empty() {
        shelves.push(ShelfSection {
            id: "concert-more-upcoming".into(),
            title: view_title(c, "more-upcoming-concerts", "More Upcoming Concerts"),
            kind: "concert_list".into(),
            see_all_route: if !artist_id.is_empty() {
                format!("/concerts/artist/{artist_id}")
            } else {
                String::new()
            },
            items: more_items,
            ..Default::default()
        });
    }

    let share_url = {
        let u = attr_str(c, "url");
        if !u.is_empty() {
            u
        } else {
            format!("https://music.apple.com/{sf}/concerts/{id}")
        }
    };

    Ok(PageData {
        title,
        subtitle: artist_name,
        artist_id,
        artwork_url,
        release_date: readable_date,
        resource_id: id.to_owned(),
        resource_kind: "concerts".into(),
        share_url,
        concert_start_iso: start_iso,
        concert_timezone: timezone,
        concert_venue_name: venue_name,
        concert_venue_address: venue_addr,
        concert_ticket_url: primary_ticket_url,
        concert_ticket_provider: ticket_provider,
        concert_tickets_json: serde_json::to_string(&tickets_list).unwrap_or_else(|_| "[]".into()),
        shelves,
        ..Default::default()
    })
}

pub async fn fetch_artist_concerts_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    id: &str,
    geo_hash: Option<&str>,
) -> Result<PageData, ApiError> {
    let body =
        crate::extended_endpoints::fetch_artist_concerts(client, sf, lang, id, geo_hash).await?;
    let mapper = ResourceMapper::from_response(&body);
    let artist = super::mapping::primary_resource_with_types(&body, &mapper, &["artists"]);

    let artist_name = artist
        .map(|a| attr_str(a, "name"))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| "Artist".to_owned());
    let artwork_url = artist
        .map(|a| artwork_from_value(a, 300))
        .unwrap_or_default();

    let i18n = i18n_for_lang(lang);
    let upcoming_fallback = i18n.t("MusicUI.ArtistConcertsPage.Eyebrow", &[]);
    let mut shelves = Vec::new();
    if let Some(a) = artist {
        for (view_key, label) in [
            ("nearby-upcoming-concerts", "Nearby Upcoming Concerts"),
            ("all-upcoming-concerts", upcoming_fallback.as_str()),
        ] {
            let items: Vec<LockupItem> = concert_view_resources(&mapper, a, view_key)
                .into_iter()
                .map(|c| concert_lockup_from_value(c, &mapper))
                .filter(|l| !l.title.is_empty())
                .collect();
            if !items.is_empty() {
                shelves.push(ShelfSection {
                    id: format!("artist-{view_key}"),
                    title: view_title(a, view_key, label),
                    kind: "concert_list".into(),
                    items,
                    ..Default::default()
                });
            }
        }
    }

    Ok(PageData {
        title: format!("{artist_name} Concerts"),
        subtitle: artist_name,
        artist_id: id.to_owned(),
        artwork_url,
        resource_id: id.to_owned(),
        resource_kind: "artists".into(),
        share_url: format!("https://music.apple.com/{sf}/concerts/artist/{id}"),
        shelves,
        ..Default::default()
    })
}
