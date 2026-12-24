use std::collections::HashMap;

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum Route {
    Home,
    New,
    Grouping {
        id: String,
    },
    Curator {
        id: String,
    },
    Room {
        id: String,
    },
    MultiRoom {
        id: String,
    },
    RecommendationSeeAll {
        id: String,
    },
    ArtistSeeAll {
        id: String,
        section: String,
    },
    Radio,
    LiveRadioSchedule {
        id: String,
    },
    Album {
        id: String,
    },
    Playlist {
        id: String,
    },
    Artist {
        id: String,
    },
    MusicVideo {
        id: String,
    },
    Song {
        id: String,
    },
    Charts {
        kind: Option<String>,
        genre_id: Option<String>,
    },
    Profile {
        handle: String,
    },
    Credits {
        id: String,
    },
    LyricsSnippet {
        id: String,
        ts: u64,
        te: u64,
        tk: String,
        lang: Option<String>,
    },
    Concerts {
        geo_hash: Option<String>,
        loc_name: Option<String>,
        date_preset: Option<String>,
        genre_id: Option<String>,
        container: Option<String>,
    },
    ConcertDetail {
        id: String,
    },
    ArtistConcerts {
        id: String,
    },
    Replay,
    SearchLanding,
    SearchResults {
        term: String,
        scope: Option<String>,
    },
    Library,
    LibrarySongs,
    LibraryDownloaded,
    LibraryDownloadedAlbum {
        id: String,
    },
    LibraryMusicVideos,
    LibraryAlbums,
    LibraryAlbum {
        id: String,
    },
    LibraryArtist {
        id: String,
    },
    LibraryAllPlaylists,
    LibraryPlaylist {
        id: String,
    },
    LibraryPlaylistFolder {
        id: String,
    },
    LibraryMadeForYou {
        sort: Option<String>,
    },
    LibraryRecentlyAdded,
    LibraryComposers,
    LibraryGenres,
    LibraryCompilations,
    LibraryTvAndMovies,
    JoinSharePlay {
        p: String,
        v: Option<String>,
        h: Option<String>,
        l: Option<String>,
    },
    TransferMusic,
    TransferMusicAuthCallback,
    DeepLink {
        app: Option<String>,
        p: Option<String>,
    },
    Ipod,
    ExternalRedirect {
        path: String,
    },
    NotFound {
        path: String,
    },
}

impl Route {
    pub fn parse(input: &str) -> Self {
        let trimmed = input.trim();
        let (raw_path, raw_query) = match trimmed.split_once('?') {
            Some((p, q)) => (p, Some(q)),
            None => (trimmed, None),
        };
        let query = parse_query(raw_query.unwrap_or(""));
        let path = strip_storefront_prefix(raw_path);

        for ext in [
            "book/",
            "account/",
            "mac-app/",
            "story/",
            "podcast/",
            "developer/",
        ] {
            if path == ext.trim_end_matches('/') || path.starts_with(ext) {
                return Self::ExternalRedirect {
                    path: format!("/{path}"),
                };
            }
        }

        let segs: Vec<&str> = path.split('/').filter(|s| !s.is_empty()).collect();
        match segs.as_slice() {
            []
            | ["home"]
            | ["listen-now"]
            | ["listennow"]
            | ["for-you"]
            | ["foryou"]
            | ["for_you"] => Self::Home,
            ["new"] | ["browse"] => Self::New,
            ["charts"] | ["top-charts"] | ["new", "top-charts"] | ["browse", "top-charts"] => {
                Self::Charts {
                    kind: None,
                    genre_id: query.get("genreId").cloned(),
                }
            }
            ["charts", kind]
            | ["top-charts", kind]
            | ["new", "top-charts", kind]
            | ["browse", "top-charts", kind] => Self::Charts {
                kind: Some((*kind).to_owned()),
                genre_id: query.get("genreId").cloned(),
            },
            ["charts", kind, genre_id]
            | ["top-charts", kind, genre_id]
            | ["new", "top-charts", kind, genre_id]
            | ["browse", "top-charts", kind, genre_id] => Self::Charts {
                kind: Some((*kind).to_owned()),
                genre_id: Some((*genre_id).to_owned()),
            },
            ["WebObjects", "MZStore.woa", "wa", "viewTop"] => Self::Charts {
                kind: None,
                genre_id: query.get("genreId").cloned(),
            },
            ["WebObjects", "MZStore.woa", "wa", "viewGrouping"]
            | ["WebObjects", "MZStore.woa", "wa", "viewFeature"] => {
                match query
                    .get("fcId")
                    .or_else(|| query.get("id"))
                    .filter(|s| !s.is_empty())
                {
                    Some(id) => Self::Grouping { id: id.clone() },
                    None => Self::New,
                }
            }
            ["WebObjects", "MZStore.woa", "wa", "viewRoom"] => {
                match query
                    .get("fcId")
                    .or_else(|| query.get("id"))
                    .filter(|s| !s.is_empty())
                {
                    Some(id) => Self::Room { id: id.clone() },
                    None => Self::NotFound {
                        path: trimmed.to_owned(),
                    },
                }
            }
            ["WebObjects", "MZStore.woa", "wa", "viewMultiRoom"] => {
                match query
                    .get("fcId")
                    .or_else(|| query.get("id"))
                    .filter(|s| !s.is_empty())
                {
                    Some(id) => Self::MultiRoom { id: id.clone() },
                    None => Self::NotFound {
                        path: trimmed.to_owned(),
                    },
                }
            }
            ["WebObjects", "MZStore.woa", "wa", "viewAlbum"] => {
                match query.get("id").filter(|s| !s.is_empty()) {
                    Some(id) => Self::Album { id: id.clone() },
                    None => Self::NotFound {
                        path: trimmed.to_owned(),
                    },
                }
            }
            ["WebObjects", "MZStore.woa", "wa", "viewArtist"] => {
                match query.get("id").filter(|s| !s.is_empty()) {
                    Some(id) => Self::Artist { id: id.clone() },
                    None => Self::NotFound {
                        path: trimmed.to_owned(),
                    },
                }
            }
            ["WebObjects", "MZStore.woa", "wa", "viewArtistSeeAll"] => {
                match query.get("id").filter(|s| !s.is_empty()) {
                    Some(id) => match query.get("section").filter(|s| !s.is_empty()) {
                        Some(section) => Self::ArtistSeeAll {
                            id: id.clone(),
                            section: section.clone(),
                        },
                        None => Self::Artist { id: id.clone() },
                    },
                    None => Self::NotFound {
                        path: trimmed.to_owned(),
                    },
                }
            }
            ["WebObjects", "MZStore.woa", "wa", "viewPlaylist"] => {
                match query.get("id").filter(|s| !s.is_empty()) {
                    Some(id) => Self::Playlist { id: id.clone() },
                    None => Self::NotFound {
                        path: trimmed.to_owned(),
                    },
                }
            }
            ["WebObjects", "MZStore.woa", "wa", "viewMusicVideo"] => {
                match query.get("id").filter(|s| !s.is_empty()) {
                    Some(id) => Self::MusicVideo { id: id.clone() },
                    None => Self::NotFound {
                        path: trimmed.to_owned(),
                    },
                }
            }
            ["WebObjects", "MZStoreElements2.woa", "wa", "socialProfile"] => {
                match query.get("id").filter(|s| !s.is_empty()) {
                    Some(id) => Self::Profile { handle: id.clone() },
                    None => Self::NotFound {
                        path: trimmed.to_owned(),
                    },
                }
            }
            ["collection", ..] if query.get("fcId").is_some_and(|s| !s.is_empty()) => Self::Room {
                id: query.get("fcId").cloned().unwrap_or_default(),
            },
            ["grouping", id]
            | ["grouping", _, id]
            | ["groupings", id]
            | ["groupings", _, id]
            | ["genre", id]
            | ["genre", _, id]
            | ["genres", id]
            | ["genres", _, id] => Self::Grouping {
                id: (*id).to_owned(),
            },
            ["curator", id]
            | ["curator", _, id]
            | ["curators", id]
            | ["curators", _, id]
            | ["apple-curator", id]
            | ["apple-curator", _, id]
            | ["apple-curators", id]
            | ["apple-curators", _, id]
            | ["label", id]
            | ["label", _, id]
            | ["labels", id]
            | ["labels", _, id]
            | ["show", id]
            | ["show", _, id]
            | ["shows", id]
            | ["shows", _, id] => Self::Curator {
                id: (*id).to_owned(),
            },
            ["room", id] | ["room", _, id] | ["rooms", id] | ["rooms", _, id] => Self::Room {
                id: (*id).to_owned(),
            },
            ["multi-room", id]
            | ["multi-room", _, id]
            | ["multi-rooms", id]
            | ["multi-rooms", _, id] => Self::MultiRoom {
                id: (*id).to_owned(),
            },
            ["recommendations", id, "see-all"] => Self::RecommendationSeeAll {
                id: (*id).to_owned(),
            },
            ["artist", id, "see-all", section]
            | ["artist", _, id, "see-all", section]
            | ["artists", id, "see-all", section] => Self::ArtistSeeAll {
                id: (*id).to_owned(),
                section: (*section).to_owned(),
            },
            ["radio"] => Self::Radio,
            ["radio", id]
            | ["radio-episode", id]
            | ["radio-episode", _, id]
            | ["station", id]
            | ["station", _, id]
            | ["stations", id]
            | ["stations", _, id]
            | ["genre-stations", id]
            | ["personal-station", id]
            | ["personal-station", _, id]
            | ["personal-stations", id]
            | ["personal-stations", _, id] => Self::LiveRadioSchedule {
                id: (*id).to_owned(),
            },
            ["WebObjects", "MZStore.woa", "wa", "viewRadioStation"] => match query.get("id") {
                Some(id) if !id.is_empty() => Self::LiveRadioSchedule { id: id.clone() },
                _ => Self::Radio,
            },
            ["album", id] | ["album", _, id] | ["albums", id] | ["albums", _, id] => Self::Album {
                id: (*id).to_owned(),
            },
            ["playlist", id] | ["playlist", _, id] | ["playlists", id] | ["playlists", _, id] => {
                Self::Playlist {
                    id: (*id).to_owned(),
                }
            }
            ["credits", id]
            | ["song", _, id, "credits"]
            | ["song", id, "credits"]
            | ["songs", _, id, "credits"]
            | ["songs", id, "credits"] => Self::Credits {
                id: (*id).to_owned(),
            },
            ["song", id] | ["song", _, id] | ["songs", id] | ["songs", _, id] => Self::Song {
                id: (*id).to_owned(),
            },
            ["artist", id]
            | ["artist", _, id]
            | ["artist", _, id, _]
            | ["artists", id]
            | ["artists", _, id]
            | ["artists", _, id, _] => Self::Artist {
                id: (*id).to_owned(),
            },
            ["music-video", id]
            | ["music-video", _, id]
            | ["music-videos", id]
            | ["music-videos", _, id]
            | ["uploaded-video", id]
            | ["uploaded-video", _, id]
            | ["uploaded-videos", id]
            | ["uploaded-videos", _, id]
            | ["uploaded-audio", id]
            | ["uploaded-audio", _, id]
            | ["uploaded-audios", id]
            | ["uploaded-audios", _, id]
            | ["music-movie", id]
            | ["music-movie", _, id]
            | ["music-movies", id]
            | ["music-movies", _, id] => Self::MusicVideo {
                id: (*id).to_owned(),
            },
            ["profile", handle] | ["profiles", handle] => Self::Profile {
                handle: (*handle).to_owned(),
            },
            ["lyrics", id] => Self::LyricsSnippet {
                id: (*id).to_owned(),
                ts: query.get("ts").and_then(|v| v.parse().ok()).unwrap_or(0),
                te: query.get("te").and_then(|v| v.parse().ok()).unwrap_or(0),
                tk: query.get("tk").cloned().unwrap_or_default(),
                lang: query.get("l").cloned(),
            },
            ["concerts"] => Self::Concerts {
                geo_hash: query.get("geo").filter(|s| !s.is_empty()).cloned(),
                loc_name: query.get("loc").filter(|s| !s.is_empty()).cloned(),
                date_preset: query.get("date").filter(|s| !s.is_empty()).cloned(),
                genre_id: query.get("genre").filter(|s| !s.is_empty()).cloned(),
                container: query.get("container").filter(|s| !s.is_empty()).cloned(),
            },
            ["concerts", "artist", id] => Self::ArtistConcerts {
                id: (*id).to_owned(),
            },
            ["concerts", id] | ["concert", id] => Self::ConcertDetail {
                id: (*id).to_owned(),
            },
            ["replay"] | ["replay", "all-time-insights"] => Self::Replay,
            ["search"] => match query.get("term").filter(|t| !t.is_empty()) {
                Some(term) => Self::SearchResults {
                    term: term.clone(),
                    scope: query.get("scope").filter(|s| !s.is_empty()).cloned(),
                },
                None => Self::SearchLanding,
            },
            ["library"] => Self::Library,
            ["library", "songs"] => Self::LibrarySongs,
            ["library", "downloaded"] => Self::LibraryDownloaded,
            ["library", "downloaded", "album", id] => Self::LibraryDownloadedAlbum {
                id: (*id).to_owned(),
            },
            ["library", "music-videos"] => Self::LibraryMusicVideos,
            ["library", "albums"] => Self::LibraryAlbums,
            ["library", "albums", id] => Self::LibraryAlbum {
                id: (*id).to_owned(),
            },
            ["library", "artists"] | ["library", "artist", "all"] => Self::LibraryArtist {
                id: "all".to_owned(),
            },
            ["library", "artist", id] | ["library", "artists", id] => Self::LibraryArtist {
                id: (*id).to_owned(),
            },
            ["library", "all-playlists"] => Self::LibraryAllPlaylists,
            ["library", "playlist", id] => Self::LibraryPlaylist {
                id: (*id).to_owned(),
            },
            ["library", "playlist-folder", id] => Self::LibraryPlaylistFolder {
                id: (*id).to_owned(),
            },
            ["library", "made-for-you"] => Self::LibraryMadeForYou {
                sort: query.get("sort").cloned(),
            },
            ["library", "recently-added"] => Self::LibraryRecentlyAdded,
            ["library", "composers"] => Self::LibraryComposers,
            ["library", "genres"] => Self::LibraryGenres,
            ["library", "compilations"] => Self::LibraryCompilations,
            ["library", "tv-and-movies"] => Self::LibraryTvAndMovies,
            ["join"] => match query.get("p") {
                Some(p) if !p.is_empty() => Self::JoinSharePlay {
                    p: p.clone(),
                    v: query.get("v").cloned(),
                    h: query.get("h").cloned(),
                    l: query.get("l").cloned(),
                },
                _ => Self::NotFound {
                    path: trimmed.to_owned(),
                },
            },
            ["transfer-music"] => Self::TransferMusic,
            ["transfer-music", "auth-callback"] => Self::TransferMusicAuthCallback,
            ["deeplink"] => Self::DeepLink {
                app: query.get("app").cloned(),
                p: query.get("p").cloned(),
            },
            ["ipod"] => Self::Ipod,
            _ => Self::NotFound {
                path: trimmed.to_owned(),
            },
        }
    }

    pub fn canonical_path(&self) -> String {
        match self {
            Self::Home => "/home".into(),
            Self::New => "/new".into(),
            Self::Grouping { id } => format!("/grouping/{id}"),
            Self::Curator { id } => format!("/curator/{id}"),
            Self::Room { id } => format!("/room/{id}"),
            Self::MultiRoom { id } => format!("/multi-room/{id}"),
            Self::RecommendationSeeAll { id } => format!("/recommendations/{id}/see-all"),
            Self::ArtistSeeAll { id, section } => format!("/artist/{id}/see-all/{section}"),
            Self::Radio => "/radio".into(),
            Self::LiveRadioSchedule { id } => format!("/radio/{id}"),
            Self::Album { id } => format!("/album/{id}"),
            Self::Playlist { id } => format!("/playlist/{id}"),
            Self::Artist { id } => format!("/artist/{id}"),
            Self::MusicVideo { id } => format!("/music-video/{id}"),
            Self::Song { id } => format!("/song/{id}"),
            Self::Charts {
                kind: Some(k),
                genre_id: Some(g),
            } => format!("/charts/{k}/{g}"),
            Self::Charts {
                kind: Some(k),
                genre_id: None,
            } => format!("/charts/{k}"),
            Self::Charts {
                kind: None,
                genre_id: Some(g),
            } => format!("/charts?genreId={}", percent_encode_component(g)),
            Self::Charts {
                kind: None,
                genre_id: None,
            } => "/charts".into(),
            Self::Profile { handle } => format!("/profile/{handle}"),
            Self::Credits { id } => format!("/credits/{id}"),
            Self::LyricsSnippet { id, .. } => format!("/lyrics/{id}"),
            Self::Concerts {
                geo_hash,
                loc_name,
                date_preset,
                genre_id,
                container,
            } => {
                let mut params = Vec::new();
                if let Some(g) = geo_hash.as_deref().filter(|s| !s.is_empty()) {
                    params.push(format!("geo={}", percent_encode_component(g)));
                }
                if let Some(loc) = loc_name.as_deref().filter(|s| !s.is_empty()) {
                    params.push(format!("loc={}", percent_encode_component(loc)));
                }
                if let Some(d) = date_preset.as_deref().filter(|s| !s.is_empty()) {
                    params.push(format!("date={}", percent_encode_component(d)));
                }
                if let Some(gn) = genre_id.as_deref().filter(|s| !s.is_empty()) {
                    params.push(format!("genre={}", percent_encode_component(gn)));
                }
                if let Some(c) = container.as_deref().filter(|s| !s.is_empty()) {
                    params.push(format!("container={}", percent_encode_component(c)));
                }
                if params.is_empty() {
                    "/concerts".into()
                } else {
                    format!("/concerts?{}", params.join("&"))
                }
            }
            Self::ConcertDetail { id } => format!("/concerts/{id}"),
            Self::ArtistConcerts { id } => format!("/concerts/artist/{id}"),
            Self::Replay => "/replay".into(),
            Self::SearchLanding => "/search".into(),
            Self::SearchResults {
                term,
                scope: Some(scope),
            } => {
                format!(
                    "/search?term={}&scope={}",
                    percent_encode_component(term),
                    percent_encode_component(scope)
                )
            }
            Self::SearchResults { term, scope: None } => {
                format!("/search?term={}", percent_encode_component(term))
            }
            Self::Library => "/library".into(),
            Self::LibrarySongs => "/library/songs".into(),
            Self::LibraryDownloaded => "/library/downloaded".into(),
            Self::LibraryDownloadedAlbum { id } => format!("/library/downloaded/album/{id}"),
            Self::LibraryMusicVideos => "/library/music-videos".into(),
            Self::LibraryAlbums => "/library/albums".into(),
            Self::LibraryAlbum { id } => format!("/library/albums/{id}"),
            Self::LibraryArtist { id } => format!("/library/artist/{id}"),
            Self::LibraryAllPlaylists => "/library/all-playlists/".into(),
            Self::LibraryPlaylist { id } => format!("/library/playlist/{id}"),
            Self::LibraryPlaylistFolder { id } => format!("/library/playlist-folder/{id}"),
            Self::LibraryMadeForYou { sort: Some(s) } => format!("/library/made-for-you?sort={s}"),
            Self::LibraryMadeForYou { sort: None } => "/library/made-for-you".into(),
            Self::LibraryRecentlyAdded => "/library/recently-added".into(),
            Self::LibraryComposers => "/library/composers".into(),
            Self::LibraryGenres => "/library/genres".into(),
            Self::LibraryCompilations => "/library/compilations".into(),
            Self::LibraryTvAndMovies => "/library/tv-and-movies".into(),
            Self::JoinSharePlay { p, .. } => format!("/join?p={p}"),
            Self::TransferMusic => "/transfer-music".into(),
            Self::TransferMusicAuthCallback => "/transfer-music/auth-callback".into(),
            Self::DeepLink { .. } => "/deeplink".into(),
            Self::Ipod => "/ipod".into(),
            Self::ExternalRedirect { path } | Self::NotFound { path } => path.clone(),
        }
    }
}

fn strip_storefront_prefix(path: &str) -> &str {
    let trimmed = path.trim_start_matches('/');
    if let Some((first, rest)) = trimmed.split_once('/') {
        if first.len() == 2 && first.chars().all(|c| c.is_ascii_lowercase()) {
            return rest;
        }
    } else if trimmed.len() == 2 && trimmed.chars().all(|c| c.is_ascii_lowercase()) {
        return "";
    }
    trimmed
}

fn percent_decode_form(raw: &str) -> String {
    let bytes = raw.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'+' {
            out.push(b' ');
            i += 1;
        } else if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let (Some(hi), Some(lo)) = (hex_val(bytes[i + 1]), hex_val(bytes[i + 2])) {
                out.push((hi << 4) | lo);
                i += 3;
                continue;
            }
            out.push(bytes[i]);
            i += 1;
        } else {
            out.push(bytes[i]);
            i += 1;
        }
    }
    String::from_utf8(out).unwrap_or_else(|_| raw.to_owned())
}

fn percent_encode_component(raw: &str) -> String {
    let mut out = String::with_capacity(raw.len());
    for &b in raw.as_bytes() {
        if b.is_ascii_alphanumeric() || matches!(b, b'-' | b'_' | b'.' | b'~') {
            out.push(b as char);
        } else {
            out.push_str(&format!("%{b:02X}"));
        }
    }
    out
}

fn hex_val(b: u8) -> Option<u8> {
    match b {
        b'0'..=b'9' => Some(b - b'0'),
        b'a'..=b'f' => Some(b - b'a' + 10),
        b'A'..=b'F' => Some(b - b'A' + 10),
        _ => None,
    }
}

fn parse_query(q: &str) -> HashMap<String, String> {
    let mut map = HashMap::new();
    for pair in q.split('&').filter(|p| !p.is_empty()) {
        let (k, v) = pair.split_once('=').unwrap_or((pair, ""));
        map.insert(percent_decode_form(k), percent_decode_form(v));
    }
    map
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_storefront_prefixed_and_direct_routes() {
        assert_eq!(Route::parse("/id/home"), Route::Home);
        assert_eq!(Route::parse("/us/browse"), Route::New);
        assert_eq!(Route::parse("/new"), Route::New);
        assert_eq!(Route::parse("/radio"), Route::Radio);
        assert_eq!(
            Route::parse("/radio/ra.978194965"),
            Route::LiveRadioSchedule {
                id: "ra.978194965".into()
            }
        );
    }

    #[test]
    fn distinguishes_search_landing_vs_results() {
        assert_eq!(Route::parse("/search"), Route::SearchLanding);
        assert_eq!(Route::parse("/search?term="), Route::SearchLanding);
        assert_eq!(
            Route::parse("/search?term=daft+punk"),
            Route::SearchResults {
                term: "daft punk".into(),
                scope: None,
            }
        );
        assert_eq!(
            Route::parse("/search?term=taylor%20swift"),
            Route::SearchResults {
                term: "taylor swift".into(),
                scope: None,
            }
        );
        assert_eq!(
            Route::parse("/search?term=daft+punk&scope=library"),
            Route::SearchResults {
                term: "daft punk".into(),
                scope: Some("library".into()),
            }
        );
    }

    #[test]
    fn parses_library_and_special_routes() {
        assert_eq!(
            Route::parse("/library/all-playlists/"),
            Route::LibraryAllPlaylists
        );
        assert_eq!(
            Route::parse("/library/playlist/p.12345"),
            Route::LibraryPlaylist {
                id: "p.12345".into()
            }
        );
        assert_eq!(
            Route::parse("/join?p=abc&v=1"),
            Route::JoinSharePlay {
                p: "abc".into(),
                v: Some("1".into()),
                h: None,
                l: None,
            }
        );
        assert!(matches!(
            Route::parse("/account/billing"),
            Route::ExternalRedirect { .. }
        ));
    }

    #[test]
    fn parses_slugged_catalog_urls() {
        assert_eq!(
            Route::parse("/us/album/gta/6812476961"),
            Route::Album {
                id: "6812476961".into()
            }
        );
        assert_eq!(
            Route::parse("/us/artist/gracie-abrams/1450554836"),
            Route::Artist {
                id: "1450554836".into()
            }
        );
        assert_eq!(
            Route::parse("/us/playlist/todays-hits/pl.f4d106fed2bd41149aaacabb233eb5eb"),
            Route::Playlist {
                id: "pl.f4d106fed2bd41149aaacabb233eb5eb".into()
            }
        );
    }

    #[test]
    fn search_canonical_path_percent_encodes_for_round_trip() {
        let r = Route::SearchResults {
            term: "AC/DC & Friends=1".into(),
            scope: Some("library".into()),
        };
        let path = r.canonical_path();
        assert!(
            !path.contains(" & "),
            "term must be percent-encoded: {path}"
        );
        assert_eq!(Route::parse(&path), r);
    }

    #[test]
    fn parses_plural_amp_types_and_legacy_mzstore_routes() {
        assert_eq!(
            Route::parse("/apple-curators/976439548"),
            Route::Curator {
                id: "976439548".into()
            }
        );
        assert_eq!(
            Route::parse("/us/curators/apple-music-pop/12345"),
            Route::Curator { id: "12345".into() }
        );
        assert_eq!(
            Route::parse("/groupings/42"),
            Route::Grouping { id: "42".into() }
        );
        assert_eq!(Route::parse("/rooms/99"), Route::Room { id: "99".into() });
        assert_eq!(
            Route::parse("/multi-rooms/101"),
            Route::MultiRoom { id: "101".into() }
        );
        assert_eq!(
            Route::parse("/stations/ra.978194965"),
            Route::LiveRadioSchedule {
                id: "ra.978194965".into()
            }
        );
        assert_eq!(
            Route::parse("/albums/123"),
            Route::Album { id: "123".into() }
        );
        assert_eq!(
            Route::parse("/playlists/pl.u-123"),
            Route::Playlist {
                id: "pl.u-123".into()
            }
        );
        assert_eq!(
            Route::parse("/artists/456"),
            Route::Artist { id: "456".into() }
        );
        assert_eq!(
            Route::parse("/songs/789/credits"),
            Route::Credits { id: "789".into() }
        );
        assert_eq!(
            Route::parse("/us/WebObjects/MZStore.woa/wa/viewRoom?fcId=room123"),
            Route::Room {
                id: "room123".into()
            }
        );
        assert_eq!(
            Route::parse("/us/WebObjects/MZStore.woa/wa/viewAlbum?id=999"),
            Route::Album { id: "999".into() }
        );
        assert_eq!(
            Route::parse("/us/collection/featured?fcId=col42"),
            Route::Room { id: "col42".into() }
        );
        assert_eq!(Route::parse("/replay/all-time-insights"), Route::Replay);
    }

    fn assert_routes(cases: &[(&str, Route)]) {
        for (path, expected) in cases {
            assert_eq!(&Route::parse(path), expected, "{path}");
        }
    }

    fn not_found(path: &str) -> Route {
        Route::NotFound { path: path.into() }
    }

    #[test]
    fn library_paths_round_trip() {
        let id = || "l.42".to_owned();
        let cases = [
            ("/library", Route::Library),
            ("/library/songs", Route::LibrarySongs),
            ("/library/downloaded", Route::LibraryDownloaded),
            (
                "/library/downloaded/album/l.42",
                Route::LibraryDownloadedAlbum { id: id() },
            ),
            ("/library/music-videos", Route::LibraryMusicVideos),
            ("/library/albums", Route::LibraryAlbums),
            ("/library/albums/l.42", Route::LibraryAlbum { id: id() }),
            ("/library/artist/l.42", Route::LibraryArtist { id: id() }),
            (
                "/library/playlist-folder/l.42",
                Route::LibraryPlaylistFolder { id: id() },
            ),
            (
                "/library/made-for-you",
                Route::LibraryMadeForYou { sort: None },
            ),
            (
                "/library/made-for-you?sort=name",
                Route::LibraryMadeForYou {
                    sort: Some("name".into()),
                },
            ),
            ("/library/recently-added", Route::LibraryRecentlyAdded),
            ("/library/composers", Route::LibraryComposers),
            ("/library/genres", Route::LibraryGenres),
            ("/library/compilations", Route::LibraryCompilations),
            ("/library/tv-and-movies", Route::LibraryTvAndMovies),
        ];
        assert_routes(&cases);
        for (path, route) in &cases {
            assert_eq!(route.canonical_path(), *path);
        }
        assert_routes(&[
            (
                "/library/artists",
                Route::LibraryArtist { id: "all".into() },
            ),
            ("/library/artists/l.42", Route::LibraryArtist { id: id() }),
        ]);
    }

    #[test]
    fn parses_chart_and_see_all_links() {
        let charts = |kind: Option<&str>, genre_id: Option<&str>| Route::Charts {
            kind: kind.map(Into::into),
            genre_id: genre_id.map(Into::into),
        };
        let see_all = || Route::ArtistSeeAll {
            id: "7".into(),
            section: "top-songs".into(),
        };
        assert_routes(&[
            ("/us/charts", charts(None, None)),
            ("/us/new/top-charts?genreId=20", charts(None, Some("20"))),
            ("/us/browse/top-charts/songs", charts(Some("songs"), None)),
            ("/us/charts/albums/20", charts(Some("albums"), Some("20"))),
            ("/us/artist/7/see-all/top-songs", see_all()),
            ("/us/artist/some-name/7/see-all/top-songs", see_all()),
            (
                "/recommendations/6-27/see-all",
                Route::RecommendationSeeAll { id: "6-27".into() },
            ),
        ]);
    }

    #[test]
    fn parses_song_video_profile_and_lyrics_links() {
        assert_routes(&[
            ("/us/song/some-name/9", Route::Song { id: "9".into() }),
            (
                "/us/music-video/some-name/9",
                Route::MusicVideo { id: "9".into() },
            ),
            (
                "/us/profile/someone",
                Route::Profile {
                    handle: "someone".into(),
                },
            ),
            (
                "/us/lyrics/9?ts=10&te=20&tk=token&l=ja",
                Route::LyricsSnippet {
                    id: "9".into(),
                    ts: 10,
                    te: 20,
                    tk: "token".into(),
                    lang: Some("ja".into()),
                },
            ),
        ]);
    }

    #[test]
    fn concert_filters_round_trip_and_ignore_empty_values() {
        let concerts = |geo: Option<&str>,
                        loc: Option<&str>,
                        date: Option<&str>,
                        genre: Option<&str>| Route::Concerts {
            geo_hash: geo.map(Into::into),
            loc_name: loc.map(Into::into),
            date_preset: date.map(Into::into),
            genre_id: genre.map(Into::into),
            container: None,
        };
        let filtered = concerts(Some("u3q"), Some("Jakarta"), Some("this-week"), Some("20"));
        let path = "/concerts?geo=u3q&loc=Jakarta&date=this-week&genre=20";
        assert_eq!(filtered.canonical_path(), path);
        assert_eq!(
            concerts(Some(""), Some(""), Some(""), Some("")).canonical_path(),
            "/concerts"
        );
        assert_routes(&[
            (path, filtered),
            (
                "/concerts?geo=&loc=&date=&genre=",
                concerts(None, None, None, None),
            ),
            ("/concerts/55", Route::ConcertDetail { id: "55".into() }),
            (
                "/concerts/artist/55",
                Route::ArtistConcerts { id: "55".into() },
            ),
        ]);
    }

    #[test]
    fn parses_legacy_store_links() {
        let id = || "5".to_owned();
        assert_routes(&[
            (
                "/WebObjects/MZStore.woa/wa/viewTop?genreId=20",
                Route::Charts {
                    kind: None,
                    genre_id: Some("20".into()),
                },
            ),
            (
                "/WebObjects/MZStore.woa/wa/viewGrouping?id=5",
                Route::Grouping { id: id() },
            ),
            (
                "/WebObjects/MZStore.woa/wa/viewMultiRoom?fcId=5",
                Route::MultiRoom { id: id() },
            ),
            (
                "/WebObjects/MZStore.woa/wa/viewArtist?id=5",
                Route::Artist { id: id() },
            ),
            (
                "/WebObjects/MZStore.woa/wa/viewArtistSeeAll?id=5&section=top-songs",
                Route::ArtistSeeAll {
                    id: id(),
                    section: "top-songs".into(),
                },
            ),
            (
                "/WebObjects/MZStore.woa/wa/viewArtistSeeAll?id=5&section=",
                Route::Artist { id: id() },
            ),
            (
                "/WebObjects/MZStore.woa/wa/viewPlaylist?id=5",
                Route::Playlist { id: id() },
            ),
            (
                "/WebObjects/MZStore.woa/wa/viewMusicVideo?id=5",
                Route::MusicVideo { id: id() },
            ),
            (
                "/WebObjects/MZStoreElements2.woa/wa/socialProfile?id=5",
                Route::Profile { handle: id() },
            ),
            (
                "/WebObjects/MZStore.woa/wa/viewRadioStation?id=5",
                Route::LiveRadioSchedule { id: id() },
            ),
            (
                "/WebObjects/MZStore.woa/wa/viewRadioStation?id=",
                Route::Radio,
            ),
        ]);
    }

    #[test]
    fn links_with_an_empty_id_are_not_found() {
        for path in [
            "/WebObjects/MZStore.woa/wa/viewMultiRoom?fcId=",
            "/WebObjects/MZStore.woa/wa/viewArtist?id=",
            "/WebObjects/MZStore.woa/wa/viewArtistSeeAll?id=",
            "/WebObjects/MZStore.woa/wa/viewPlaylist?id=",
            "/WebObjects/MZStore.woa/wa/viewMusicVideo?id=",
            "/WebObjects/MZStoreElements2.woa/wa/socialProfile?id=",
            "/collection/featured?fcId=",
            "/join?p=",
        ] {
            assert_routes(&[(path, not_found(path))]);
        }
    }

    #[test]
    fn parses_transfer_deeplink_and_ipod_links() {
        assert_routes(&[
            ("/transfer-music", Route::TransferMusic),
            (
                "/transfer-music/auth-callback",
                Route::TransferMusicAuthCallback,
            ),
            (
                "/deeplink?app=music&p=home",
                Route::DeepLink {
                    app: Some("music".into()),
                    p: Some("home".into()),
                },
            ),
            ("/ipod", Route::Ipod),
        ]);
    }

    #[test]
    fn search_terms_decode_escapes_and_keep_malformed_ones() {
        for (query, term) in [
            ("bj%c3%b6rk", "bj\u{f6}rk"),
            ("100%", "100%"),
            ("50%2", "50%2"),
            ("%zzap", "%zzap"),
        ] {
            assert_routes(&[(
                &format!("/search?term={query}"),
                Route::SearchResults {
                    term: term.into(),
                    scope: None,
                },
            )]);
        }
    }

    #[test]
    fn search_paths_leave_unreserved_characters_readable() {
        let route = Route::SearchResults {
            term: "a-b_c.d~e f".into(),
            scope: None,
        };
        assert_eq!(route.canonical_path(), "/search?term=a-b_c.d~e%20f");
    }
}
