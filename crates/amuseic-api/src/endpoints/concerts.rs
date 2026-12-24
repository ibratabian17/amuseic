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

fn unix_days_from_civil(y: i64, m: u32, d: u32) -> i64 {
    let y = if m <= 2 { y - 1 } else { y };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = (y - era * 400) as u64;
    let m = m as u64;
    let d = d as u64;
    let doy = (153 * (if m > 2 { m - 3 } else { m + 9 }) + 2) / 5 + d - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    era * 146_097 + doe as i64 - 719_468
}

fn is_valid_iso_date(s: &str) -> bool {
    let b = s.as_bytes();
    b.len() == 10
        && b[4] == b'-'
        && b[7] == b'-'
        && b[0..4].iter().all(u8::is_ascii_digit)
        && b[5..7].iter().all(u8::is_ascii_digit)
        && b[8..10].iter().all(u8::is_ascii_digit)
}

fn concert_date_filter_for_preset(preset: Option<&str>) -> Option<String> {
    let p = preset?.trim();
    if p.is_empty() || p == "all" {
        return None;
    }
    if let Some((a, b)) = p.split_once("..") {
        let a = a.trim();
        let b = b.trim();
        if is_valid_iso_date(a) && is_valid_iso_date(b) {
            return Some(format!("{a}..{b}"));
        }
    }
    if is_valid_iso_date(p) {
        return Some(format!("{p}..{p}"));
    }
    let secs = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .ok()?
        .as_secs() as i64;
    let today_days = secs / 86_400;
    // 0 = Sun, 1 = Mon, ..., 5 = Fri, 6 = Sat
    let dow = (today_days + 4).rem_euclid(7);
    let (start_d, end_d) = match p {
        "today" => (today_days, today_days),
        "tomorrow" => (today_days + 1, today_days + 1),
        "this-week" => (today_days, today_days + 7),
        "this-weekend" => match dow {
            6 => (today_days, today_days + 1),
            0 => (today_days, today_days),
            _ => {
                let fri = today_days + (5 - dow);
                (fri, fri + 2)
            }
        },
        "next-weekend" => {
            let days_to_next_fri = match dow {
                0 => 5,
                6 => 6,
                5 => 7,
                _ => (5 - dow) + 7,
            };
            let fri = today_days + days_to_next_fri;
            (fri, fri + 2)
        }
        "this-month" => {
            let (y, m, _) = civil_from_unix_days(today_days);
            let first = unix_days_from_civil(y, m, 1);
            let (ny, nm) = if m == 12 { (y + 1, 1) } else { (y, m + 1) };
            let last = unix_days_from_civil(ny, nm, 1) - 1;
            (first, last)
        }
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
    let time_part = if trimmed.len() >= 16 && trimmed.as_bytes()[10] == b'T' {
        &trimmed[11..16]
    } else {
        ""
    };
    let readable = if !time_part.is_empty() {
        format!("{month_abbr} {day_str}, {year} · {time_part}")
    } else {
        format!("{month_abbr} {day_str}, {year}")
    };
    (month_abbr.to_owned(), day_str.to_owned(), readable)
}

fn format_artwork_template(template: &str, w: u32, h: u32) -> String {
    if template.is_empty() {
        return String::new();
    }
    template
        .replace("{w}", &w.to_string())
        .replace("{h}", &h.to_string())
        .replace("{c}", "bb")
        .replace("{f}", "jpg")
}

fn artist_hero_artwork(artist: &Value, w: u32, h: u32) -> String {
    if let Some(arr) = artist.pointer("/attributes/hero").and_then(Value::as_array) {
        for entry in arr {
            if let Some(content_arr) = entry.get("content").and_then(Value::as_array) {
                for item in content_arr {
                    if let Some(url) = item
                        .pointer("/artwork/url")
                        .or_else(|| item.get("url"))
                        .and_then(Value::as_str)
                        && !url.is_empty()
                    {
                        return format_artwork_template(url, w, h);
                    }
                }
            }
            if let Some(url) = entry
                .pointer("/content/artwork/url")
                .or_else(|| entry.pointer("/content/url"))
                .or_else(|| entry.pointer("/artwork/url"))
                .and_then(Value::as_str)
                && !url.is_empty()
            {
                return format_artwork_template(url, w, h);
            }
        }
    }
    if let Some(url) = artist
        .pointer("/attributes/editorialArtwork/storeFlowcase/url")
        .or_else(|| artist.pointer("/attributes/editorialArtwork/superHeroTall/url"))
        .or_else(|| artist.pointer("/attributes/artwork/url"))
        .and_then(Value::as_str)
        && !url.is_empty()
    {
        return format_artwork_template(url, w, h);
    }
    String::new()
}

fn normalize_hex_color(raw: &str) -> String {
    let trimmed = raw.trim().trim_start_matches('#');
    if trimmed.len() == 6 && trimmed.bytes().all(|b| b.is_ascii_hexdigit()) {
        format!("#{trimmed}")
    } else {
        String::new()
    }
}

fn is_hex_dark(hex: &str) -> bool {
    let h = hex.trim_start_matches('#');
    if h.len() != 6 {
        return false;
    }
    let r = u8::from_str_radix(&h[0..2], 16).unwrap_or(128) as f64;
    let g = u8::from_str_radix(&h[2..4], 16).unwrap_or(128) as f64;
    let b = u8::from_str_radix(&h[4..6], 16).unwrap_or(128) as f64;
    let luma = 0.299 * r + 0.587 * g + 0.114 * b;
    luma < 140.0
}

fn artwork_bg_color(v: &Value) -> String {
    v.pointer("/attributes/artwork/bgColor")
        .and_then(Value::as_str)
        .map(normalize_hex_color)
        .unwrap_or_default()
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
    let timezone = attr_str(v, "timezone");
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
    let subtitle = if !venue_name.is_empty() {
        venue_name.clone()
    } else if !readable_date.is_empty() {
        readable_date.clone()
    } else {
        venue_addr.clone()
    };
    let artwork_url = artist
        .map(|a| artwork_from_value(a, 360))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| artwork_from_value(v, 360));
    let hero_artwork_url = artist
        .map(|a| artist_hero_artwork(a, 540, 720))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| {
            let own = artwork_from_value(v, 540);
            if !own.is_empty() {
                own
            } else {
                artwork_url.clone()
            }
        });
    let bg_color = artist
        .map(artwork_bg_color)
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| artwork_bg_color(v));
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
        hero_artwork_url,
        bg_color,
        route_path,
        share_url: attr_str(v, "url"),
        concert_start_iso: start_iso,
        concert_timezone: timezone,
        ..Default::default()
    }
}

fn percent_encode_query_val(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for b in raw.bytes() {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~') {
            out.push(b as char);
        } else {
            out.push_str(&format!("%{b:02X}"));
        }
    }
    out
}

fn build_concerts_route(
    geo: Option<&str>,
    loc: Option<&str>,
    date: Option<&str>,
    genre: Option<&str>,
    container: Option<&str>,
) -> String {
    let mut parts = Vec::new();
    if let Some(v) = geo.filter(|s| !s.is_empty()) {
        parts.push(format!("geo={}", percent_encode_query_val(v)));
    }
    if let Some(v) = loc.filter(|s| !s.is_empty()) {
        parts.push(format!("loc={}", percent_encode_query_val(v)));
    }
    if let Some(v) = date.filter(|s| !s.is_empty() && *s != "all") {
        parts.push(format!("date={}", percent_encode_query_val(v)));
    }
    if let Some(v) = genre.filter(|s| !s.is_empty() && *s != "all") {
        parts.push(format!("genre={}", percent_encode_query_val(v)));
    }
    if let Some(v) = container.filter(|s| !s.is_empty()) {
        parts.push(format!("container={}", percent_encode_query_val(v)));
    }
    if parts.is_empty() {
        "/concerts".to_owned()
    } else {
        format!("/concerts?{}", parts.join("&"))
    }
}

fn parse_concerts_hub_containers(
    body: &Value,
    geo: Option<&str>,
    loc: Option<&str>,
    date_preset: Option<&str>,
    genre: Option<&str>,
) -> Vec<ShelfSection> {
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
                "popular-concerts" => "Popular".into(),
                "concerts-this-week" => "This Week".into(),
                "concerts-next-week" => "Next Week".into(),
                "all-upcoming-concerts" => "All Upcoming".into(),
                "more-upcoming-concerts" => "More Upcoming".into(),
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
            let kind = if key == "popular-concerts" || key == "favorite-artists-concerts" {
                "concert_poster"
            } else {
                "concert_list"
            };
            let has_more = container
                .get("next")
                .and_then(Value::as_str)
                .is_some_and(|s| !s.is_empty());
            let see_all_route = if has_more || items.len() >= 4 {
                build_concerts_route(
                    geo,
                    loc,
                    date_preset.filter(|s| *s != "all"),
                    genre,
                    Some(&key),
                )
            } else {
                String::new()
            };
            shelves.push(ShelfSection {
                id: format!("concerts-{key}"),
                title: sec_title,
                kind: kind.into(),
                see_all_route,
                items,
                ..Default::default()
            });
        }
    }
    shelves
}

async fn fetch_concert_genres_json(client: &AmpClient, sf: &str, lang: &str) -> String {
    let Ok(body) = crate::extended_endpoints::fetch_genres(client, sf, lang).await else {
        return "[]".into();
    };
    let mapper = ResourceMapper::from_response(&body);
    let mut entries: Vec<(String, String)> = Vec::new();
    let mut seen = std::collections::HashSet::new();

    if let Some(arr) = body.get("data").and_then(Value::as_array) {
        for item in arr {
            let Some(id) = item.get("id").and_then(Value::as_str) else {
                continue;
            };
            if id == "34" || !seen.insert(id.to_owned()) {
                continue;
            }
            let res = mapper.resource(id, "genres").unwrap_or(item);
            let name = res
                .pointer("/attributes/chartLabel")
                .or_else(|| res.pointer("/attributes/name"))
                .and_then(Value::as_str)
                .unwrap_or("")
                .trim();
            if !name.is_empty() {
                entries.push((id.to_owned(), name.to_owned()));
            }
        }
    }
    if entries.is_empty() {
        for res in mapper.resources_for_type("genres") {
            let Some(id) = res.get("id").and_then(Value::as_str) else {
                continue;
            };
            if id == "34" || !seen.insert(id.to_owned()) {
                continue;
            }
            let name = res
                .pointer("/attributes/chartLabel")
                .or_else(|| res.pointer("/attributes/name"))
                .and_then(Value::as_str)
                .unwrap_or("")
                .trim();
            if !name.is_empty() {
                entries.push((id.to_owned(), name.to_owned()));
            }
        }
    }
    entries.sort_by(|a, b| a.1.to_lowercase().cmp(&b.1.to_lowercase()));
    let json_items: Vec<Value> = entries
        .into_iter()
        .map(|(id, name)| serde_json::json!({ "id": id, "name": name }))
        .collect();
    serde_json::to_string(&json_items).unwrap_or_else(|_| "[]".into())
}

#[allow(clippy::too_many_arguments)]
pub async fn fetch_concerts_page(
    client: &AmpClient,
    sf: &str,
    lang: &str,
    geo_hash: Option<&str>,
    loc_name: Option<&str>,
    date_preset: Option<&str>,
    genre_id: Option<&str>,
    container: Option<&str>,
) -> Result<PageData, ApiError> {
    let hub_id = if sf.is_empty() { "us" } else { sf };
    let clean_geo = geo_hash.map(str::trim).filter(|s| !s.is_empty());
    let clean_loc = loc_name.map(str::trim).filter(|s| !s.is_empty());
    let date_filter = concert_date_filter_for_preset(date_preset);
    let clean_genre = genre_id
        .map(str::trim)
        .filter(|s| !s.is_empty() && *s != "all");
    let clean_container = container.map(str::trim).filter(|s| !s.is_empty());

    // Apple Music `/v1/concerts/{sf}/hub` requires `geoHashLocation` (except storefront "cn").
    // Without a geoHash, always load the Global Hub (matching Apple Music Web `Ece.perform`).
    if clean_geo.is_none() && hub_id != "cn" {
        let i18n = i18n_for_lang(lang);
        let cities: [(&str, &str); 8] = [
            ("dr5r", "MusicUI.ConcertsHub.GlobalHub.CityName.NewYork"),
            ("9q5c", "MusicUI.ConcertsHub.GlobalHub.CityName.LosAngeles"),
            ("gcpv", "MusicUI.ConcertsHub.GlobalHub.CityName.London"),
            ("xn76", "MusicUI.ConcertsHub.GlobalHub.CityName.Tokyo"),
            ("u09t", "MusicUI.ConcertsHub.GlobalHub.CityName.Paris"),
            ("r3gx", "MusicUI.ConcertsHub.GlobalHub.CityName.Sydney"),
            ("u33d", "MusicUI.ConcertsHub.GlobalHub.CityName.Berlin"),
            ("dpz8", "MusicUI.ConcertsHub.GlobalHub.CityName.Toronto"),
        ];

        let genres_fut = fetch_concert_genres_json(client, hub_id, lang);
        let cities_fut = async {
            let mut join_set = tokio::task::JoinSet::new();
            for (gh, city_key) in cities {
                let c = client.clone();
                let lang_s = lang.to_owned();
                let hub_s = hub_id.to_owned();
                let df_s = date_filter.clone();
                let gn_s = clean_genre.map(str::to_owned);
                join_set.spawn(async move {
                    let genre_slice: Vec<&str> = gn_s.as_deref().into_iter().collect();
                    let opts = crate::extended_endpoints::ConcertsHubOptions {
                        geo_hash: Some(gh),
                        date_filter: df_s.as_deref(),
                        genre_ids: &genre_slice,
                        container_limit: None,
                    };
                    let res = crate::extended_endpoints::fetch_concerts_hub_with_options(
                        &c,
                        &lang_s,
                        &hub_s,
                        &["popular-concerts"],
                        opts,
                    )
                    .await;
                    (gh, city_key, res)
                });
            }
            let mut out = Vec::new();
            while let Some(joined) = join_set.join_next().await {
                if let Ok(tuple) = joined {
                    out.push(tuple);
                }
            }
            out
        };

        let (genres_json, city_results) = tokio::join!(genres_fut, cities_fut);

        let mut shelves = Vec::new();
        for (gh, city_key, res) in city_results {
            let Ok(body) = res else {
                continue;
            };
            let mapper = ResourceMapper::from_response(&body);
            let Some(data_arr) = body
                .pointer("/results/containers/popular-concerts/data")
                .and_then(Value::as_array)
            else {
                continue;
            };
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
                let header_tpl = i18n.t("MusicUI.ConcertsHub.GlobalHub.CityHeader", &[]);
                let shelf_title = if header_tpl.contains("@@cityName@@") {
                    header_tpl.replace("@@cityName@@", &city_label)
                } else {
                    i18n.t("Amuseic.Concert.PopularIn", &[("city", &city_label)])
                };
                shelves.push(ShelfSection {
                    id: format!("concerts-city-{gh}"),
                    title: shelf_title,
                    kind: "concert_poster".into(),
                    see_all_route: build_concerts_route(
                        Some(gh),
                        Some(&city_label),
                        date_preset.filter(|s| *s != "all"),
                        clean_genre,
                        None,
                    ),
                    items,
                    ..Default::default()
                });
            }
        }
        shelves.sort_by_key(|s| std::cmp::Reverse(s.items.len()));
        return Ok(PageData {
            title: i18n.t("Amuseic.Routes.Concerts", &[]),
            concert_geo_hash: String::new(),
            concert_location_name: String::new(),
            concert_date_preset: date_preset.unwrap_or("all").to_owned(),
            concert_genres_json: genres_json,
            shelves,
            ..Default::default()
        });
    }

    // Single-container See-All mode: fetch a higher limit + paginate `next` cursors.
    if let Some(ckey) = clean_container {
        let genre_slice: Vec<&str> = clean_genre.into_iter().collect();
        let opts = crate::extended_endpoints::ConcertsHubOptions {
            geo_hash: clean_geo,
            date_filter: date_filter.as_deref(),
            genre_ids: &genre_slice,
            container_limit: Some(50),
        };
        let single_container = [ckey];
        let (hub_res, genres_json) = tokio::join!(
            crate::extended_endpoints::fetch_concerts_hub_with_options(
                client,
                lang,
                hub_id,
                &single_container,
                opts,
            ),
            fetch_concert_genres_json(client, hub_id, lang),
        );
        let body = hub_res?;
        let mapper = ResourceMapper::from_response(&body);
        let container_node = body.pointer(&format!("/results/containers/{ckey}"));
        let page_title = container_node
            .and_then(|c| c.get("title"))
            .and_then(Value::as_str)
            .filter(|s| !s.is_empty())
            .map(str::to_owned)
            .unwrap_or_else(|| match ckey {
                "favorite-artists-concerts" => "Favorite Artists".into(),
                "popular-concerts" => "Popular".into(),
                "concerts-this-week" => "This Week".into(),
                "concerts-next-week" => "Next Week".into(),
                "all-upcoming-concerts" => "All Upcoming".into(),
                "more-upcoming-concerts" => "More Upcoming".into(),
                _ => i18n_for_lang(lang).t("Amuseic.Routes.Concerts", &[]),
            });

        let mut seen_ids = std::collections::HashSet::new();
        let mut items = Vec::new();
        if let Some(data_arr) = container_node
            .and_then(|c| c.get("data"))
            .and_then(Value::as_array)
        {
            for entry in data_arr {
                let Some(cid) = entry.get("id").and_then(Value::as_str) else {
                    continue;
                };
                if !seen_ids.insert(cid.to_owned()) {
                    continue;
                }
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
        }

        let mut next_href = container_node
            .and_then(|c| c.get("next"))
            .and_then(Value::as_str)
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_owned);

        for _ in 0..3 {
            let Some(href) = next_href.take() else {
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
            let next_mapper = ResourceMapper::from_response(&next_body);
            let next_arr = next_body
                .pointer(&format!("/results/containers/{ckey}/data"))
                .or_else(|| next_body.get("data"))
                .and_then(Value::as_array);
            if let Some(arr) = next_arr {
                for entry in arr {
                    let Some(cid) = entry.get("id").and_then(Value::as_str) else {
                        continue;
                    };
                    if !seen_ids.insert(cid.to_owned()) {
                        continue;
                    }
                    let ctype = entry
                        .get("type")
                        .and_then(Value::as_str)
                        .unwrap_or("concerts");
                    if let Some(res) = next_mapper.resource(cid, ctype) {
                        let l = concert_lockup_from_value(res, &next_mapper);
                        if !l.title.is_empty() {
                            items.push(l);
                        }
                    }
                }
            }
            next_href = next_body
                .pointer(&format!("/results/containers/{ckey}/next"))
                .or_else(|| next_body.get("next"))
                .and_then(Value::as_str)
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .map(str::to_owned);
        }

        let shelves = if items.is_empty() {
            Vec::new()
        } else {
            vec![ShelfSection {
                id: format!("concerts-{ckey}-all"),
                title: page_title.clone(),
                kind: "concert_list".into(),
                hide_chevron: true,
                see_all_route: String::new(),
                items,
                ..Default::default()
            }]
        };
        return Ok(PageData {
            title: page_title,
            concert_geo_hash: clean_geo.unwrap_or("").to_owned(),
            concert_location_name: clean_loc.unwrap_or("").to_owned(),
            concert_date_preset: date_preset.unwrap_or("all").to_owned(),
            concert_genres_json: genres_json,
            shelves,
            ..Default::default()
        });
    }

    // Match Android/Web container selection: omit this-week/next-week/more-upcoming when a date filter is active.
    let containers: &[&str] = if date_filter.is_some() {
        &[
            "favorite-artists-concerts",
            "popular-concerts",
            "all-upcoming-concerts",
        ]
    } else {
        &[
            "favorite-artists-concerts",
            "popular-concerts",
            "concerts-this-week",
            "concerts-next-week",
            "more-upcoming-concerts",
        ]
    };
    let genre_slice: Vec<&str> = clean_genre.into_iter().collect();
    let opts = crate::extended_endpoints::ConcertsHubOptions {
        geo_hash: clean_geo,
        date_filter: date_filter.as_deref(),
        genre_ids: &genre_slice,
        container_limit: None,
    };

    let (hub_res, genres_json) = tokio::join!(
        crate::extended_endpoints::fetch_concerts_hub_with_options(
            client,
            lang,
            hub_id,
            containers,
            opts,
        ),
        fetch_concert_genres_json(client, hub_id, lang),
    );
    let body = hub_res?;

    let i18n = i18n_for_lang(lang);
    let mut shelves =
        parse_concerts_hub_containers(&body, clean_geo, clean_loc, date_preset, clean_genre);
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
                kind: "concert_poster".into(),
                items,
                ..Default::default()
            });
        }
    }

    Ok(PageData {
        title: i18n.t("Amuseic.Routes.Concerts", &[]),
        concert_geo_hash: clean_geo.unwrap_or("").to_owned(),
        concert_location_name: clean_loc.unwrap_or("").to_owned(),
        concert_date_preset: date_preset.unwrap_or("all").to_owned(),
        concert_genres_json: genres_json,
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
    let title = if !artist_name.is_empty() {
        artist_name.clone()
    } else if !raw_title.is_empty() {
        raw_title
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

    // Apple Music Web displays the primary artist's circular artwork and uses its bgColor for ambient tint.
    let artwork_url = primary_artist
        .map(|a| artwork_from_value(a, 500))
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| artwork_from_value(c, 500));
    let bg_color = primary_artist
        .map(artwork_bg_color)
        .filter(|s| !s.is_empty())
        .unwrap_or_else(|| artwork_bg_color(c));
    let is_dark_ambient = !bg_color.is_empty() && is_hex_dark(&bg_color);

    let i18n = i18n_for_lang(lang);
    let mut shelves = Vec::new();

    let playlists: Vec<LockupItem> = mapper
        .related(c, "playlists")
        .into_iter()
        .map(lockup_from_value)
        .filter(|l| !l.title.is_empty())
        .collect();
    if !playlists.is_empty() {
        let setlist_title = {
            let t = i18n.t("MusicUI.ConcertDetail.SetList.Header", &[]);
            if t == "MusicUI.ConcertDetail.SetList.Header" || t.is_empty() {
                "Concert Set List".into()
            } else {
                t
            }
        };
        shelves.push(ShelfSection {
            id: "concert-setlist".into(),
            title: setlist_title,
            kind: "concert_setlist".into(),
            items: playlists,
            ..Default::default()
        });
    }

    if artists.len() > 1 {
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
        bg_color,
        is_dark_ambient,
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
