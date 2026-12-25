use super::dmap;
use super::library::{fetch_containers_raw, fetch_items_all, parse_containers_response};
use super::session::DaapSession;
use crate::client::AppleStoreError;
use crate::cloud_bag::resolve_cloud_bag_urls;
use crate::ffi::{aauth_client, aauth_store_session};
use std::time::{SystemTime, UNIX_EPOCH};

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct DaapMutationResult {
    pub server_revision: u32,
    pub update_required: bool,
    pub added_daap_id: u32,
    pub playlist_global_id: String,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum DaapAddTarget {
    AdamId { adam_id: u64, is_container: bool },
    PlaylistGlobalId(String),
    CloudId { cloud_id: u32, is_container: bool },
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum DaapPlaylistTrackRef {
    DaapId(u32),
    AdamId(u64),
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct DaapPlaylistMetadataOptions {
    pub is_public: Option<bool>,
    pub is_visible: Option<bool>,
    pub parent_id: Option<u32>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum DaapPinEntity {
    Playlist(u32),
    Song(u32),
    Artist(String),
    Album(String),
}

impl DaapPinEntity {
    fn item_kind(&self) -> u8 {
        match self {
            Self::Playlist(_) => 1,
            Self::Song(_) => 2,
            Self::Artist(_) => 6,
            Self::Album(_) => 7,
        }
    }

    fn push_id_atom(&self, out: &mut Vec<u8>) {
        match self {
            Self::Playlist(id) | Self::Song(id) => {
                dmap::push_atom(out, b"miid", &id.to_be_bytes());
            }
            Self::Artist(id) => {
                dmap::push_atom(out, b"arid", id.trim().as_bytes());
            }
            Self::Album(id) => {
                dmap::push_atom(out, b"ajAi", id.trim().as_bytes());
            }
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(u32)]
pub enum DaapPinPositionType {
    Start = 1,
    End = 2,
    After = 3,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum DaapPinEditCommand {
    Add {
        entity: DaapPinEntity,
        pin_id: String,
        position_type: DaapPinPositionType,
        after_pin_id: Option<String>,
        tap_action: u32,
    },
    Delete {
        entity: DaapPinEntity,
    },
    Move {
        entity: DaapPinEntity,
        position_type: DaapPinPositionType,
        after_pin_id: Option<String>,
    },
    UpdateAction {
        entity: DaapPinEntity,
        tap_action: u32,
    },
}

pub(super) fn unix_timestamp_u32() -> u32 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_secs() as u32)
        .unwrap_or(0)
}

pub(super) fn open_session_and_db(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
) -> Result<(DaapSession, u32, u32), AppleStoreError> {
    let bag = resolve_cloud_bag_urls(client, session)?;
    let daap = DaapSession::open(client, session, &bag.daap_base_url)?;
    let revision = daap.update_revision()?;
    let db_id = daap.database_id(revision)?;
    Ok((daap, db_id, revision))
}

pub(super) fn parse_mutation_response(
    status: u16,
    body: &[u8],
    label: &str,
) -> Result<DaapMutationResult, AppleStoreError> {
    if !(200..300).contains(&status) {
        return Err(AppleStoreError::Store(format!(
            "{label} returned HTTP {status}{}",
            dmap::format_body_snippet(body)
        )));
    }
    let mstt = dmap::parse_u32_recursive(body, *b"mstt");
    if let Some(code) = mstt
        && code != 200
    {
        return Err(AppleStoreError::Store(format!(
            "{label} returned DMAP status {code}{}",
            dmap::format_body_snippet(body)
        )));
    }
    let server_revision = dmap::parse_u32_recursive(body, *b"musr").unwrap_or(0);
    let update_required = dmap::parse_u32_recursive(body, *b"mupr").is_some_and(|v| v != 0);
    let added_daap_id = dmap::parse_u32_recursive(body, *b"miid").unwrap_or(0);
    let playlist_global_id = dmap::parse_str_recursive(body, *b"ajPG")
        .or_else(|| dmap::parse_str_recursive(body, *b"aePG"))
        .unwrap_or_default();
    Ok(DaapMutationResult {
        server_revision,
        update_required,
        added_daap_id,
        playlist_global_id,
    })
}

fn resolve_container_daap_id(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    playlist_global_id: &str,
    playlist_name: &str,
) -> Result<u32, AppleStoreError> {
    let body = fetch_containers_raw(daap, db_id, revision, 0)?;
    let (containers, _) = parse_containers_response(&body);
    let target_gid = playlist_global_id.trim();
    let target_name = playlist_name.trim();

    if !target_gid.is_empty()
        && let Some(c) = containers.iter().find(|c| {
            !c.is_base_playlist
                && (c.universal_library_id.eq_ignore_ascii_case(target_gid)
                    || c.global_id.eq_ignore_ascii_case(target_gid)
                    || format!("daap.pl.{}", c.daap_id).eq_ignore_ascii_case(target_gid))
        })
        && c.daap_id > 0
    {
        return Ok(c.daap_id);
    }
    if !target_name.is_empty()
        && let Some(c) = containers
            .iter()
            .find(|c| !c.is_base_playlist && c.name.eq_ignore_ascii_case(target_name))
        && c.daap_id > 0
    {
        return Ok(c.daap_id);
    }
    Err(AppleStoreError::Store(format!(
        "DAAP container not found for playlist '{target_gid}' ('{target_name}')"
    )))
}

fn resolve_item_daap_ids(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    id: &str,
) -> Result<Vec<u32>, AppleStoreError> {
    let target = id.trim();
    if target.is_empty() {
        return Ok(Vec::new());
    }
    let (items, _) = fetch_items_all(daap, db_id, revision, 0)?;
    let numeric = target.parse::<u64>().ok();
    let mut matched = Vec::new();
    for t in &items {
        if t.daap_id == 0 {
            continue;
        }
        let is_match = (!t.universal_library_id.is_empty() && t.universal_library_id == target)
            || (!t.cloud_album_id.is_empty() && t.cloud_album_id == target)
            || numeric.is_some_and(|n| {
                n > 0
                    && (t.subscription_adam_id == n || t.adam_id == n || u64::from(t.daap_id) == n)
            });
        if is_match {
            matched.push(t.daap_id);
        }
    }
    Ok(matched)
}

pub(crate) fn build_add_to_library_dmap(revision: u32, target: &DaapAddTarget) -> Vec<u8> {
    let (mikd, mida_inner) = match target {
        DaapAddTarget::AdamId {
            adam_id,
            is_container,
        } => {
            let mut inner = Vec::with_capacity(16);
            dmap::push_atom(&mut inner, b"aeAi", &adam_id.to_be_bytes());
            (if *is_container { 1u8 } else { 2u8 }, inner)
        }
        DaapAddTarget::PlaylistGlobalId(gid) => {
            let mut inner = Vec::with_capacity(8 + gid.len());
            dmap::push_atom(&mut inner, b"ajPG", gid.trim().as_bytes());
            (1u8, inner)
        }
        DaapAddTarget::CloudId {
            cloud_id,
            is_container,
        } => {
            let mut inner = Vec::with_capacity(12);
            dmap::push_atom(&mut inner, b"miid", &cloud_id.to_be_bytes());
            (if *is_container { 1u8 } else { 2u8 }, inner)
        }
    };

    let mut ajca = Vec::with_capacity(32 + mida_inner.len());
    dmap::push_atom(&mut ajca, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut ajca, b"mikd", &[mikd]);
    dmap::push_atom(&mut ajca, b"mida", &mida_inner);

    let mut out = Vec::with_capacity(8 + ajca.len());
    dmap::push_atom(&mut out, b"ajCA", &ajca);
    out
}

pub(crate) fn build_bulk_delete_dmap(is_container: bool, daap_ids: &[u32]) -> Vec<u8> {
    let mut mida = Vec::with_capacity(daap_ids.len() * 12);
    for &id in daap_ids {
        dmap::push_atom(&mut mida, b"miid", &id.to_be_bytes());
    }

    let mut mebr = Vec::with_capacity(32 + mida.len());
    if !is_container {
        dmap::push_atom(&mut mebr, b"ajDM", &1u32.to_be_bytes());
    }
    dmap::push_atom(&mut mebr, b"mikd", &[if is_container { 1u8 } else { 2u8 }]);
    dmap::push_atom(&mut mebr, b"mida", &mida);

    let mut out = Vec::with_capacity(8 + mebr.len());
    dmap::push_atom(&mut out, b"mebr", &mebr);
    out
}

pub(crate) fn build_add_favorite_dmap(
    revision: u32,
    timestamp: u32,
    store_or_global_ids: &[&str],
) -> Vec<u8> {
    let mut mlcl = Vec::new();
    for id in store_or_global_ids {
        let trimmed = id.trim();
        if trimmed.is_empty() {
            continue;
        }
        let mut mlit = Vec::with_capacity(24 + trimmed.len());
        dmap::push_atom(&mut mlit, b"aelr", &timestamp.to_be_bytes());
        dmap::push_atom(&mut mlit, b"ajCI", trimmed.as_bytes());
        dmap::push_atom(&mut mlcl, b"mlit", &mlit);
    }

    let mut ajaf = Vec::with_capacity(32 + mlcl.len());
    dmap::push_atom(&mut ajaf, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut ajaf, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut ajaf, b"mlcl", &mlcl);

    let mut out = Vec::with_capacity(8 + ajaf.len());
    dmap::push_atom(&mut out, b"ajAf", &ajaf);
    out
}

/// Wraps each item's `miid` and changed fields for `/databases/{id}/items/edit`.
pub(super) fn build_item_edit_dmap(
    item_kind: u8,
    revision: u32,
    timestamp: u32,
    items: &[Vec<u8>],
) -> Vec<u8> {
    let mut mlcl = Vec::new();
    for item in items {
        dmap::push_atom(&mut mlcl, b"mlit", item);
    }

    let mut mebs = Vec::with_capacity(40 + mlcl.len());
    dmap::push_atom(&mut mebs, b"mikd", &[item_kind]);
    dmap::push_atom(&mut mebs, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut mebs, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut mebs, b"mlcl", &mlcl);

    let mut out = Vec::with_capacity(8 + mebs.len());
    dmap::push_atom(&mut out, b"mebs", &mebs);
    out
}

pub(crate) fn build_set_liked_state_dmap_for_kind(
    item_kind: u8,
    revision: u32,
    timestamp: u32,
    daap_id: u32,
    liked_state: u8,
) -> Vec<u8> {
    let mut mlit = Vec::with_capacity(24);
    dmap::push_atom(&mut mlit, b"miid", &daap_id.to_be_bytes());
    dmap::push_atom(&mut mlit, b"aels", &[liked_state]);
    build_item_edit_dmap(item_kind, revision, timestamp, &[mlit])
}

pub(crate) fn build_set_liked_state_dmap(
    is_container: bool,
    revision: u32,
    timestamp: u32,
    daap_id: u32,
    liked_state: u8,
) -> Vec<u8> {
    build_set_liked_state_dmap_for_kind(
        if is_container { 1u8 } else { 2u8 },
        revision,
        timestamp,
        daap_id,
        liked_state,
    )
}

pub(crate) fn build_set_artist_liked_state_dmap(
    revision: u32,
    timestamp: u32,
    artist_daap_id: u32,
    liked_state: u8,
) -> Vec<u8> {
    build_set_liked_state_dmap_for_kind(6u8, revision, timestamp, artist_daap_id, liked_state)
}

pub(crate) fn build_set_add_to_playlist_behavior_dmap(revision: u32, behavior: u8) -> Vec<u8> {
    let mut mebs = Vec::with_capacity(32);
    dmap::push_atom(&mut mebs, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut mebs, b"mikd", &[1u8]);
    dmap::push_atom(&mut mebs, b"ajFA", &[behavior]);
    let mut out = Vec::with_capacity(8 + mebs.len());
    dmap::push_atom(&mut out, b"mebs", &mebs);
    out
}

pub(crate) fn build_set_add_to_favorites_behavior_dmap(revision: u32, behavior: u8) -> Vec<u8> {
    let mut mebs = Vec::with_capacity(32);
    dmap::push_atom(&mut mebs, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut mebs, b"mikd", &[1u8]);
    dmap::push_atom(&mut mebs, b"ajFL", &[behavior]);
    let mut out = Vec::with_capacity(8 + mebs.len());
    dmap::push_atom(&mut out, b"mebs", &mebs);
    out
}

pub(crate) fn build_edit_pins_dmap(
    timestamp: u32,
    session_id: u32,
    revision: u32,
    commands: &[DaapPinEditCommand],
) -> Vec<u8> {
    let mut mbcl = Vec::new();
    for cmd in commands {
        match cmd {
            DaapPinEditCommand::Add {
                entity,
                pin_id,
                position_type,
                after_pin_id,
                tap_action,
            } => {
                let mut ajna = Vec::with_capacity(64);
                entity.push_id_atom(&mut ajna);
                if !pin_id.trim().is_empty() {
                    dmap::push_atom(&mut ajna, b"ajli", pin_id.trim().as_bytes());
                }
                dmap::push_atom(&mut ajna, b"ajpt", &(*position_type as u32).to_be_bytes());
                if let Some(after) = after_pin_id
                    .as_deref()
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                {
                    dmap::push_atom(&mut ajna, b"ajlp", after.as_bytes());
                }
                dmap::push_atom(&mut ajna, b"mikd", &[entity.item_kind()]);
                dmap::push_atom(&mut ajna, b"ajtp", &tap_action.to_be_bytes());
                dmap::push_atom(&mut mbcl, b"ajna", &ajna);
            }
            DaapPinEditCommand::Delete { entity } => {
                let mut ajnd = Vec::with_capacity(32);
                entity.push_id_atom(&mut ajnd);
                dmap::push_atom(&mut ajnd, b"mikd", &[entity.item_kind()]);
                dmap::push_atom(&mut mbcl, b"ajnd", &ajnd);
            }
            DaapPinEditCommand::Move {
                entity,
                position_type,
                after_pin_id,
            } => {
                let mut ajnm = Vec::with_capacity(48);
                entity.push_id_atom(&mut ajnm);
                dmap::push_atom(&mut ajnm, b"ajpt", &(*position_type as u32).to_be_bytes());
                dmap::push_atom(&mut ajnm, b"mikd", &[entity.item_kind()]);
                if let Some(after) = after_pin_id
                    .as_deref()
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                {
                    dmap::push_atom(&mut ajnm, b"ajlp", after.as_bytes());
                }
                dmap::push_atom(&mut mbcl, b"ajnm", &ajnm);
            }
            DaapPinEditCommand::UpdateAction { entity, tap_action } => {
                let mut ajpn = Vec::with_capacity(32);
                entity.push_id_atom(&mut ajpn);
                dmap::push_atom(&mut ajpn, b"mikd", &[entity.item_kind()]);
                dmap::push_atom(&mut ajpn, b"ajtp", &tap_action.to_be_bytes());
                dmap::push_atom(&mut mbcl, b"ajpn", &ajpn);
            }
        }
    }

    let mut ajne = Vec::with_capacity(48 + mbcl.len());
    dmap::push_atom(&mut ajne, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut ajne, b"mlid", &session_id.to_be_bytes());
    dmap::push_atom(&mut ajne, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut ajne, b"mbcl", &mbcl);

    let mut out = Vec::with_capacity(8 + ajne.len());
    dmap::push_atom(&mut out, b"ajne", &ajne);
    out
}

pub(crate) fn build_create_playlist_dmap_with_options(
    revision: u32,
    name: &str,
    description: &str,
    adam_ids: &[u64],
    options: &DaapPlaylistMetadataOptions,
) -> Vec<u8> {
    let mut mlit = Vec::with_capacity(64 + name.len() + description.len() + adam_ids.len() * 16);
    dmap::push_atom(&mut mlit, b"minm", name.as_bytes());
    dmap::push_atom(&mut mlit, b"aePK", &[0u8]);
    if !description.is_empty() {
        dmap::push_atom(&mut mlit, b"aepd", description.as_bytes());
    }
    if let Some(is_public) = options.is_public {
        dmap::push_atom(&mut mlit, b"ajSH", &[u8::from(is_public)]);
    }
    if let Some(is_visible) = options.is_visible {
        dmap::push_atom(&mut mlit, b"ajiv", &[u8::from(is_visible)]);
    }
    if let Some(parent_id) = options.parent_id {
        dmap::push_atom(&mut mlit, b"mpco", &parent_id.to_be_bytes());
    }
    if !adam_ids.is_empty() {
        let mut mida = Vec::with_capacity(adam_ids.len() * 16);
        for &adam_id in adam_ids {
            if adam_id > 0 {
                dmap::push_atom(&mut mida, b"aeAi", &adam_id.to_be_bytes());
            }
        }
        if !mida.is_empty() {
            dmap::push_atom(&mut mlit, b"mida", &mida);
        }
    }

    let mut mlcl = Vec::with_capacity(8 + mlit.len());
    dmap::push_atom(&mut mlcl, b"mlit", &mlit);

    let mut meba = Vec::with_capacity(24 + mlcl.len());
    dmap::push_atom(&mut meba, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut meba, b"mikd", &[1u8]);
    dmap::push_atom(&mut meba, b"mlcl", &mlcl);

    let mut out = Vec::with_capacity(8 + meba.len());
    dmap::push_atom(&mut out, b"meba", &meba);
    out
}

#[cfg(test)]
pub(crate) fn build_create_playlist_dmap(
    revision: u32,
    name: &str,
    description: &str,
    adam_ids: &[u64],
) -> Vec<u8> {
    build_create_playlist_dmap_with_options(
        revision,
        name,
        description,
        adam_ids,
        &DaapPlaylistMetadataOptions::default(),
    )
}

pub(crate) fn build_add_store_items_to_playlist_dmap(revision: u32, adam_ids: &[u64]) -> Vec<u8> {
    let mut mida = Vec::with_capacity(adam_ids.len() * 16);
    for &adam_id in adam_ids {
        if adam_id > 0 {
            dmap::push_atom(&mut mida, b"aeAi", &adam_id.to_be_bytes());
        }
    }

    let mut ajca = Vec::with_capacity(24 + mida.len());
    dmap::push_atom(&mut ajca, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut ajca, b"mikd", &[2u8]);
    dmap::push_atom(&mut ajca, b"mida", &mida);

    let mut out = Vec::with_capacity(8 + ajca.len());
    dmap::push_atom(&mut out, b"ajCA", &ajca);
    out
}

pub(crate) fn build_bulk_edit_playlist_tracks_dmap(
    revision: u32,
    container_id: u32,
    items: &[DaapPlaylistTrackRef],
) -> Vec<u8> {
    let mut mida = Vec::with_capacity(items.len() * 16);
    for item in items {
        match *item {
            DaapPlaylistTrackRef::DaapId(id) if id > 0 => {
                dmap::push_atom(&mut mida, b"miid", &id.to_be_bytes());
            }
            DaapPlaylistTrackRef::AdamId(id) if id > 0 => {
                dmap::push_atom(&mut mida, b"aeAi", &id.to_be_bytes());
            }
            _ => {}
        }
    }

    let mut mlit = Vec::with_capacity(24 + mida.len());
    dmap::push_atom(&mut mlit, b"miid", &container_id.to_be_bytes());
    dmap::push_atom(&mut mlit, b"mida", &mida);

    let mut mlcl = Vec::with_capacity(8 + mlit.len());
    dmap::push_atom(&mut mlcl, b"mlit", &mlit);

    let mut mebs = Vec::with_capacity(24 + mlcl.len());
    dmap::push_atom(&mut mebs, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut mebs, b"mikd", &[1u8]);
    dmap::push_atom(&mut mebs, b"mlcl", &mlcl);

    let mut out = Vec::with_capacity(8 + mebs.len());
    dmap::push_atom(&mut out, b"mebs", &mebs);
    out
}

pub(crate) fn build_update_playlist_metadata_dmap_with_options(
    revision: u32,
    timestamp: u32,
    container_id: u32,
    new_name: Option<&str>,
    new_description: Option<&str>,
    options: &DaapPlaylistMetadataOptions,
) -> Vec<u8> {
    let mut mlit = Vec::with_capacity(80);
    dmap::push_atom(&mut mlit, b"miid", &container_id.to_be_bytes());
    if let Some(name) = new_name {
        dmap::push_atom(&mut mlit, b"minm", name.as_bytes());
    }
    if let Some(desc) = new_description {
        dmap::push_atom(&mut mlit, b"aepd", desc.as_bytes());
    }
    if let Some(is_public) = options.is_public {
        dmap::push_atom(&mut mlit, b"ajSH", &[u8::from(is_public)]);
    }
    if let Some(is_visible) = options.is_visible {
        dmap::push_atom(&mut mlit, b"ajiv", &[u8::from(is_visible)]);
    }
    if let Some(parent_id) = options.parent_id {
        dmap::push_atom(&mut mlit, b"mpco", &parent_id.to_be_bytes());
    }

    let mut mlcl = Vec::with_capacity(8 + mlit.len());
    dmap::push_atom(&mut mlcl, b"mlit", &mlit);

    let mut mebs = Vec::with_capacity(40 + mlcl.len());
    dmap::push_atom(&mut mebs, b"mikd", &[1u8]);
    dmap::push_atom(&mut mebs, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut mebs, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut mebs, b"mlcl", &mlcl);

    let mut out = Vec::with_capacity(8 + mebs.len());
    dmap::push_atom(&mut out, b"mebs", &mebs);
    out
}

#[cfg(test)]
pub(crate) fn build_update_playlist_metadata_dmap(
    revision: u32,
    timestamp: u32,
    container_id: u32,
    new_name: Option<&str>,
    new_description: Option<&str>,
) -> Vec<u8> {
    build_update_playlist_metadata_dmap_with_options(
        revision,
        timestamp,
        container_id,
        new_name,
        new_description,
        &DaapPlaylistMetadataOptions::default(),
    )
}

pub(crate) fn add_to_library(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    target: &DaapAddTarget,
) -> Result<DaapMutationResult, AppleStoreError> {
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let url = format!(
        "{}/databases/{db_id}/cloud-add?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_add_to_library_dmap(revision, target);
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP cloud-add")
}

pub(crate) fn delete_from_library(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    kind: &str,
    id: &str,
    daap_id_hints: &[u32],
) -> Result<DaapMutationResult, AppleStoreError> {
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let is_container = kind.contains("playlist") || id.starts_with("p.") || id.starts_with("pl.");

    let target_ids: Vec<u32> = if !daap_id_hints.is_empty() {
        daap_id_hints.iter().copied().filter(|&x| x > 0).collect()
    } else if is_container {
        vec![resolve_container_daap_id(&daap, db_id, revision, id, "")?]
    } else {
        resolve_item_daap_ids(&daap, db_id, revision, id)?
    };

    if target_ids.is_empty() {
        return Err(AppleStoreError::Store(format!(
            "DAAP delete could not resolve '{id}' ({kind}) to any cloud item id"
        )));
    }

    let url = format!(
        "{}/databases/{db_id}/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_bulk_delete_dmap(is_container, &target_ids);
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP bulk-delete")
}

pub(crate) fn add_favorite(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    store_or_global_id: &str,
) -> Result<DaapMutationResult, AppleStoreError> {
    let trimmed = store_or_global_id.trim();
    if trimmed.is_empty() {
        return Err(AppleStoreError::Store(
            "DAAP add-favorite requires an id".into(),
        ));
    }
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let url = format!(
        "{}/databases/{db_id}/add-favorite?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_add_favorite_dmap(revision, unix_timestamp_u32(), &[trimmed]);
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP add-favorite")
}

pub(crate) fn set_item_liked_state(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    item_ref: &str,
    daap_id_hint: Option<u32>,
    liked_state: u8,
) -> Result<DaapMutationResult, AppleStoreError> {
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let target_id = match daap_id_hint.filter(|&id| id > 0) {
        Some(id) => id,
        None => resolve_item_daap_ids(&daap, db_id, revision, item_ref)?
            .into_iter()
            .next()
            .ok_or_else(|| {
                AppleStoreError::Store(format!(
                    "DAAP item not found in cloud library for '{item_ref}'"
                ))
            })?,
    };
    let url = format!(
        "{}/databases/{db_id}/items/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_set_liked_state_dmap(
        false,
        revision,
        unix_timestamp_u32(),
        target_id,
        liked_state,
    );
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP items/edit")
}

pub(crate) fn set_playlist_liked_state(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    liked_state: u8,
) -> Result<DaapMutationResult, AppleStoreError> {
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let container_id =
        resolve_container_daap_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let url = format!(
        "{}/databases/{db_id}/containers/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_set_liked_state_dmap(
        true,
        revision,
        unix_timestamp_u32(),
        container_id,
        liked_state,
    );
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP containers/edit")
}

pub(crate) fn set_artist_liked_state(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    artist_daap_id: u32,
    liked_state: u8,
) -> Result<DaapMutationResult, AppleStoreError> {
    if artist_daap_id == 0 {
        return Err(AppleStoreError::Store(
            "DAAP artist liked state requires a non-zero artist DAAP id".into(),
        ));
    }
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let url = format!(
        "{}/databases/{db_id}/items/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_set_artist_liked_state_dmap(
        revision,
        unix_timestamp_u32(),
        artist_daap_id,
        liked_state,
    );
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP artist items/edit")
}

pub(crate) fn set_add_to_playlist_behavior(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    behavior: u8,
) -> Result<DaapMutationResult, AppleStoreError> {
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let url = format!(
        "{}/databases/{db_id}/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_set_add_to_playlist_behavior_dmap(revision, behavior);
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP set-add-to-playlist-behavior")
}

pub(crate) fn set_add_to_favorites_behavior(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    behavior: u8,
) -> Result<DaapMutationResult, AppleStoreError> {
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let url = format!(
        "{}/databases/{db_id}/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_set_add_to_favorites_behavior_dmap(revision, behavior);
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP set-add-to-favorites-behavior")
}

pub(crate) fn edit_pins(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    commands: &[DaapPinEditCommand],
) -> Result<DaapMutationResult, AppleStoreError> {
    if commands.is_empty() {
        return Err(AppleStoreError::Store(
            "DAAP edit-pins requires at least one command".into(),
        ));
    }
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let url = format!(
        "{}/databases/{db_id}/pins?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_edit_pins_dmap(unix_timestamp_u32(), daap.session_id(), revision, commands);
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP edit-pins")
}

pub(crate) fn create_playlist_with_options(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    name: &str,
    description: &str,
    adam_ids: &[u64],
    options: &DaapPlaylistMetadataOptions,
) -> Result<DaapMutationResult, AppleStoreError> {
    let trimmed = name.trim();
    if trimmed.is_empty() {
        return Err(AppleStoreError::Store("Playlist name is required".into()));
    }
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let url = format!(
        "{}/databases/{db_id}/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload =
        build_create_playlist_dmap_with_options(revision, trimmed, description, adam_ids, options);
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP bulk-add-playlist")
}

pub(crate) fn create_playlist(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    name: &str,
    description: &str,
    adam_ids: &[u64],
) -> Result<DaapMutationResult, AppleStoreError> {
    create_playlist_with_options(
        client,
        session,
        name,
        description,
        adam_ids,
        &DaapPlaylistMetadataOptions::default(),
    )
}

pub(crate) fn add_tracks_to_playlist(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    adam_ids: &[u64],
) -> Result<DaapMutationResult, AppleStoreError> {
    if adam_ids.is_empty() {
        return Err(AppleStoreError::Store(
            "No numeric adam IDs to add to playlist".into(),
        ));
    }
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let container_id =
        resolve_container_daap_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let url = format!(
        "{}/databases/{db_id}/containers/{container_id}/cloud-add?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_add_store_items_to_playlist_dmap(revision, adam_ids);
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP container cloud-add")
}

pub(crate) fn edit_playlist_tracks(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    items: &[DaapPlaylistTrackRef],
) -> Result<DaapMutationResult, AppleStoreError> {
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let container_id =
        resolve_container_daap_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let url = format!(
        "{}/databases/{db_id}/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_bulk_edit_playlist_tracks_dmap(revision, container_id, items);
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP bulk-edit-playlist")
}

pub(crate) fn update_playlist_metadata_with_options(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    old_name: &str,
    new_name: Option<&str>,
    new_description: Option<&str>,
    options: &DaapPlaylistMetadataOptions,
) -> Result<DaapMutationResult, AppleStoreError> {
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let container_id =
        resolve_container_daap_id(&daap, db_id, revision, playlist_global_id, old_name)?;
    let url = format!(
        "{}/databases/{db_id}/containers/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_update_playlist_metadata_dmap_with_options(
        revision,
        unix_timestamp_u32(),
        container_id,
        new_name,
        new_description,
        options,
    );
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP containers/edit metadata")
}

pub(crate) fn update_playlist_metadata(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    old_name: &str,
    new_name: Option<&str>,
    new_description: Option<&str>,
) -> Result<DaapMutationResult, AppleStoreError> {
    update_playlist_metadata_with_options(
        client,
        session,
        playlist_global_id,
        old_name,
        new_name,
        new_description,
        &DaapPlaylistMetadataOptions::default(),
    )
}

pub(crate) fn delete_playlist(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
) -> Result<DaapMutationResult, AppleStoreError> {
    let (daap, db_id, revision) = open_session_and_db(client, session)?;
    let container_id =
        resolve_container_daap_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let url = format!(
        "{}/databases/{db_id}/edit?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let payload = build_bulk_delete_dmap(true, &[container_id]);
    let (status, body) = daap.post_dmap_raw(&url, &payload)?;
    parse_mutation_response(status, &body, "DAAP delete-playlist")
}

#[cfg(test)]
mod tests {
    use super::*;

    fn atom(tag: &[u8; 4], payload: &[u8]) -> Vec<u8> {
        let mut out = Vec::with_capacity(8 + payload.len());
        dmap::push_atom(&mut out, tag, payload);
        out
    }

    #[test]
    fn encodes_cloud_add_for_song_and_playlist() {
        let song_dmap = build_add_to_library_dmap(
            42,
            &DaapAddTarget::AdamId {
                adam_id: 1440857780,
                is_container: false,
            },
        );
        assert_eq!(&song_dmap[..4], b"ajCA");
        assert_eq!(dmap::parse_u32_recursive(&song_dmap, *b"musr"), Some(42));
        assert!(song_dmap.windows(4).any(|w| w == b"aeAi"));

        let pl_dmap =
            build_add_to_library_dmap(42, &DaapAddTarget::PlaylistGlobalId("pl.u-abc".into()));
        assert_eq!(&pl_dmap[..4], b"ajCA");
        assert_eq!(
            dmap::parse_str_recursive(&pl_dmap, *b"ajPG").as_deref(),
            Some("pl.u-abc")
        );
    }

    #[test]
    fn encodes_bulk_delete_for_items_and_containers() {
        let item_del = build_bulk_delete_dmap(false, &[101, 202]);
        assert_eq!(&item_del[..4], b"mebr");
        assert_eq!(dmap::parse_u32_recursive(&item_del, *b"ajDM"), Some(1));
        assert_eq!(dmap::parse_u32_recursive(&item_del, *b"miid"), Some(101));

        let pl_del = build_bulk_delete_dmap(true, &[7]);
        assert_eq!(&pl_del[..4], b"mebr");
        assert_eq!(dmap::parse_u32_recursive(&pl_del, *b"ajDM"), None);
        assert_eq!(dmap::parse_u32_recursive(&pl_del, *b"miid"), Some(7));
    }

    #[test]
    fn encodes_add_favorite_and_liked_state() {
        let fav = build_add_favorite_dmap(10, 1_700_000_000, &["1440857780"]);
        assert_eq!(&fav[..4], b"ajAf");
        assert_eq!(dmap::parse_u32_recursive(&fav, *b"musr"), Some(10));
        assert_eq!(
            dmap::parse_str_recursive(&fav, *b"ajCI").as_deref(),
            Some("1440857780")
        );

        let liked = build_set_liked_state_dmap(false, 10, 1_700_000_000, 55, 2);
        assert_eq!(&liked[..4], b"mebs");
        assert_eq!(dmap::parse_u32_recursive(&liked, *b"miid"), Some(55));
        assert!(liked.windows(4).any(|w| w == b"aels"));
    }

    #[test]
    fn encodes_playlist_create_and_edit_dmap() {
        let created = build_create_playlist_dmap(5, "Late Night", "Chill", &[111, 222]);
        assert_eq!(&created[..4], b"meba");
        assert_eq!(
            dmap::parse_str_recursive(&created, *b"minm").as_deref(),
            Some("Late Night")
        );
        assert_eq!(
            dmap::parse_str_recursive(&created, *b"aepd").as_deref(),
            Some("Chill")
        );

        let updated = build_update_playlist_metadata_dmap(
            6,
            1_700_000_000,
            99,
            Some("Late Night 2"),
            Some("Updated desc"),
        );
        assert_eq!(&updated[..4], b"mebs");
        assert_eq!(
            dmap::parse_str_recursive(&updated, *b"minm").as_deref(),
            Some("Late Night 2")
        );
        assert_eq!(
            dmap::parse_str_recursive(&updated, *b"aepd").as_deref(),
            Some("Updated desc")
        );

        let edited = build_bulk_edit_playlist_tracks_dmap(
            6,
            99,
            &[
                DaapPlaylistTrackRef::DaapId(12),
                DaapPlaylistTrackRef::AdamId(333),
            ],
        );
        assert_eq!(&edited[..4], b"mebs");
        assert_eq!(dmap::parse_u32_recursive(&edited, *b"miid"), Some(99));
        assert!(edited.windows(4).any(|w| w == b"aeAi"));
    }

    #[test]
    fn parses_mutation_response() {
        let mut inner = Vec::new();
        inner.extend_from_slice(&atom(b"mstt", &200u32.to_be_bytes()));
        inner.extend_from_slice(&atom(b"musr", &77u32.to_be_bytes()));
        inner.extend_from_slice(&atom(b"mupr", &1u32.to_be_bytes()));
        inner.extend_from_slice(&atom(b"miid", &501u32.to_be_bytes()));
        let resp = atom(b"ajca", &inner);

        let parsed = parse_mutation_response(200, &resp, "test").unwrap();
        assert_eq!(parsed.server_revision, 77);
        assert!(parsed.update_required);
        assert_eq!(parsed.added_daap_id, 501);
    }

    #[test]
    fn encodes_playlist_visibility_and_parent_folder_options() {
        let opts = DaapPlaylistMetadataOptions {
            is_public: Some(true),
            is_visible: Some(true),
            parent_id: Some(77),
        };
        let created =
            build_create_playlist_dmap_with_options(12, "Roadtrip", "Summer", &[123], &opts);
        assert_eq!(&created[..4], b"meba");
        assert!(created.windows(4).any(|w| w == b"ajSH"));
        assert!(created.windows(4).any(|w| w == b"ajiv"));
        assert_eq!(dmap::parse_u32_recursive(&created, *b"mpco"), Some(77));

        let updated = build_update_playlist_metadata_dmap_with_options(
            13,
            1_700_000_000,
            88,
            Some("Roadtrip 2"),
            None,
            &opts,
        );
        assert_eq!(&updated[..4], b"mebs");
        assert!(updated.windows(4).any(|w| w == b"ajSH"));
        assert!(updated.windows(4).any(|w| w == b"ajiv"));
        assert_eq!(dmap::parse_u32_recursive(&updated, *b"mpco"), Some(77));
    }

    #[test]
    fn encodes_artist_liked_state_and_library_behaviors() {
        let artist = build_set_artist_liked_state_dmap(20, 1_700_000_000, 999, 2);
        assert_eq!(&artist[..4], b"mebs");
        assert_eq!(dmap::parse_u32_recursive(&artist, *b"miid"), Some(999));
        let mikd_pos = artist.windows(4).position(|w| w == b"mikd").unwrap();
        assert_eq!(artist[mikd_pos + 8], 6u8);
        let aels_pos = artist.windows(4).position(|w| w == b"aels").unwrap();
        assert_eq!(artist[aels_pos + 8], 2u8);

        let pl_beh = build_set_add_to_playlist_behavior_dmap(21, 1);
        assert_eq!(&pl_beh[..4], b"mebs");
        assert_eq!(dmap::parse_u32_recursive(&pl_beh, *b"musr"), Some(21));
        let ajfa_pos = pl_beh.windows(4).position(|w| w == b"ajFA").unwrap();
        assert_eq!(pl_beh[ajfa_pos + 8], 1u8);

        let fav_beh = build_set_add_to_favorites_behavior_dmap(22, 2);
        assert_eq!(&fav_beh[..4], b"mebs");
        assert_eq!(dmap::parse_u32_recursive(&fav_beh, *b"musr"), Some(22));
        let ajfl_pos = fav_beh.windows(4).position(|w| w == b"ajFL").unwrap();
        assert_eq!(fav_beh[ajfl_pos + 8], 2u8);
    }

    #[test]
    fn encodes_edit_pins_commands_for_all_entity_types() {
        let cmds = vec![
            DaapPinEditCommand::Add {
                entity: DaapPinEntity::Playlist(101),
                pin_id: "PIN-1".into(),
                position_type: DaapPinPositionType::End,
                after_pin_id: None,
                tap_action: 1,
            },
            DaapPinEditCommand::Move {
                entity: DaapPinEntity::Artist("r.12345".into()),
                position_type: DaapPinPositionType::After,
                after_pin_id: Some("PIN-1".into()),
            },
            DaapPinEditCommand::UpdateAction {
                entity: DaapPinEntity::Album("l.67890".into()),
                tap_action: 2,
            },
            DaapPinEditCommand::Delete {
                entity: DaapPinEntity::Song(202),
            },
        ];
        let payload = build_edit_pins_dmap(1_700_000_000, 7, 30, &cmds);
        assert_eq!(&payload[..4], b"ajne");
        assert_eq!(
            dmap::parse_u32_recursive(&payload, *b"mstc"),
            Some(1_700_000_000)
        );
        assert_eq!(dmap::parse_u32_recursive(&payload, *b"mlid"), Some(7));
        assert_eq!(dmap::parse_u32_recursive(&payload, *b"musr"), Some(30));
        assert!(payload.windows(4).any(|w| w == b"ajna"));
        assert!(payload.windows(4).any(|w| w == b"ajnm"));
        assert!(payload.windows(4).any(|w| w == b"ajpn"));
        assert!(payload.windows(4).any(|w| w == b"ajnd"));
        assert_eq!(
            dmap::parse_str_recursive(&payload, *b"arid").as_deref(),
            Some("r.12345")
        );
        assert_eq!(
            dmap::parse_str_recursive(&payload, *b"ajAi").as_deref(),
            Some("l.67890")
        );
        assert_eq!(
            dmap::parse_str_recursive(&payload, *b"ajli").as_deref(),
            Some("PIN-1")
        );
        assert_eq!(
            dmap::parse_str_recursive(&payload, *b"ajlp").as_deref(),
            Some("PIN-1")
        );
    }
}
