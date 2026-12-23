use super::dmap;
use super::session::DaapSession;
use crate::client::AppleStoreError;
use crate::cloud_bag::resolve_cloud_bag_urls;
use crate::ffi::{aauth_client, aauth_store_session};
use std::collections::HashMap;

const COLLAB_CONTAINERS_META: &str = "dmap.itemid,dmap.itemname,dmap.parentcontainerid,daap.baseplaylist,com.apple.itunes.cloud-id,com.apple.itunes.store.playlist-global-id,com.apple.itunes.store.universal-library-id";
const COLLAB_CONTAINER_ITEMS_META: &str = "dmap.itemid,dmap.containeritemid,dmap.itemname,com.apple.itunes.adam-ids-array,com.apple.itunes.store.song-id,com.apple.itunes.store.subscription-adam-id,com.apple.itunes.store-collaborative-playlist-item-uuid,com.apple.itunes.store.collaborative-playlist-item-position-uuid";

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(u32)]
pub enum CollaboratorInviteType {
    Open = 1,
    ApprovalRequired = 2,
}

impl CollaboratorInviteType {
    pub fn from_u32(val: u32) -> Self {
        match val {
            2 => Self::ApprovalRequired,
            _ => Self::Open,
        }
    }

    pub fn as_u32(self) -> u32 {
        self as u32
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum CollaborativePosition {
    Start,
    End,
    After(String),
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum CollaborativeEditCommand {
    Add {
        adam_id: i64,
        position: CollaborativePosition,
        item_uuid: String,
        position_uuid: String,
    },
    Remove {
        item_uuid: String,
    },
    Move {
        item_uuid: String,
        position: CollaborativePosition,
        position_uuid: String,
    },
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct CollaborativeMetadataUpdate {
    pub name: Option<String>,
    pub description: Option<String>,
    pub cover_artwork_recipe: Option<String>,
    pub invite_type: Option<CollaboratorInviteType>,
}

impl CollaborativeMetadataUpdate {
    pub fn is_empty(&self) -> bool {
        self.name.is_none()
            && self.description.is_none()
            && self.cover_artwork_recipe.is_none()
            && self.invite_type.is_none()
    }
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct CollaborativeTrackEntry {
    pub item_id: u32,
    pub container_item_id: u32,
    pub adam_id: i64,
    pub item_uuid: String,
    pub position_uuid: String,
    pub title: String,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct CollaborationResponse {
    pub status: u32,
    pub status_message: String,
    pub revision: u32,
    pub update_required: bool,
    pub container_id: u32,
    pub playlist_global_id: String,
    pub invite_link: String,
    pub invite_link_expiration: u64,
    pub invite_type: u32,
    pub is_host: bool,
    pub limit_status: u32,
    pub social_profile_id: String,
}

pub fn generate_collab_uuid() -> String {
    let mut bytes = [0u8; 16];
    if let Ok(raw) = kotone::tllv::os_rand_bytes(16)
        && raw.len() == 16
    {
        bytes.copy_from_slice(&raw);
    } else {
        let nanos = std::time::SystemTime::now()
            .duration_since(std::time::UNIX_EPOCH)
            .unwrap_or_default()
            .as_nanos();
        bytes.copy_from_slice(&nanos.to_be_bytes());
    }
    bytes[6] = (bytes[6] & 0x0F) | 0x40;
    bytes[8] = (bytes[8] & 0x3F) | 0x80;
    format!(
        "{:02X}{:02X}{:02X}{:02X}-{:02X}{:02X}-{:02X}{:02X}-{:02X}{:02X}-{:02X}{:02X}{:02X}{:02X}{:02X}{:02X}",
        bytes[0],
        bytes[1],
        bytes[2],
        bytes[3],
        bytes[4],
        bytes[5],
        bytes[6],
        bytes[7],
        bytes[8],
        bytes[9],
        bytes[10],
        bytes[11],
        bytes[12],
        bytes[13],
        bytes[14],
        bytes[15],
    )
}

fn unix_timestamp_u32() -> u32 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs() as u32
}

pub fn build_start_collaboration_dmap(
    timestamp: u32,
    session_id: u32,
    container_id: u32,
    invite_type: CollaboratorInviteType,
) -> Vec<u8> {
    let mut body = Vec::with_capacity(64);
    dmap::push_atom(&mut body, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut body, b"mlid", &session_id.to_be_bytes());
    dmap::push_atom(&mut body, b"miid", &container_id.to_be_bytes());
    dmap::push_atom(&mut body, b"ajCO", &invite_type.as_u32().to_be_bytes());
    let mut out = Vec::with_capacity(8 + body.len());
    dmap::push_atom(&mut out, b"ajcs", &body);
    out
}

pub fn build_end_collaboration_dmap(timestamp: u32, session_id: u32, container_id: u32) -> Vec<u8> {
    let mut body = Vec::with_capacity(48);
    dmap::push_atom(&mut body, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut body, b"mlid", &session_id.to_be_bytes());
    dmap::push_atom(&mut body, b"miid", &container_id.to_be_bytes());
    let mut out = Vec::with_capacity(8 + body.len());
    dmap::push_atom(&mut out, b"ajce", &body);
    out
}

pub fn build_join_collaboration_dmap(
    timestamp: u32,
    session_id: u32,
    playlist_global_id: &str,
    invite_url: &str,
) -> Vec<u8> {
    let mut mlit = Vec::with_capacity(playlist_global_id.len() + invite_url.len() + 32);
    if !playlist_global_id.is_empty() {
        dmap::push_atom(&mut mlit, b"ajPG", playlist_global_id.as_bytes());
    }
    if !invite_url.is_empty() {
        dmap::push_atom(&mut mlit, b"ajCi", invite_url.as_bytes());
    }
    let mut mlcl = Vec::with_capacity(8 + mlit.len());
    dmap::push_atom(&mut mlcl, b"mlit", &mlit);

    let mut body = Vec::with_capacity(32 + mlcl.len());
    dmap::push_atom(&mut body, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut body, b"mlid", &session_id.to_be_bytes());
    dmap::push_atom(&mut body, b"mlcl", &mlcl);

    let mut out = Vec::with_capacity(8 + body.len());
    dmap::push_atom(&mut out, b"ajPj", &body);
    out
}

pub fn build_leave_collaboration_dmap(
    timestamp: u32,
    session_id: u32,
    playlist_global_id: &str,
    social_profile_ids: &[&str],
) -> Vec<u8> {
    let mut body = Vec::with_capacity(64 + playlist_global_id.len());
    dmap::push_atom(&mut body, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut body, b"mlid", &session_id.to_be_bytes());
    dmap::push_atom(&mut body, b"ajPG", playlist_global_id.as_bytes());

    let mut mlcl = Vec::new();
    for spid in social_profile_ids {
        let trimmed = spid.trim();
        if !trimmed.is_empty() {
            let mut mlit = Vec::with_capacity(8 + trimmed.len());
            dmap::push_atom(&mut mlit, b"spid", trimmed.as_bytes());
            dmap::push_atom(&mut mlcl, b"mlit", &mlit);
        }
    }
    if !mlcl.is_empty() {
        dmap::push_atom(&mut body, b"mlcl", &mlcl);
    }

    let mut out = Vec::with_capacity(8 + body.len());
    dmap::push_atom(&mut out, b"ajPL", &body);
    out
}

pub fn build_approve_collaborator_dmap(
    timestamp: u32,
    session_id: u32,
    playlist_global_id: &str,
    social_profile_id: &str,
    approve: bool,
) -> Vec<u8> {
    let mut mlit = Vec::with_capacity(24 + social_profile_id.len());
    dmap::push_atom(&mut mlit, b"spid", social_profile_id.trim().as_bytes());
    let mode: u8 = if approve { 1 } else { 2 };
    dmap::push_atom(&mut mlit, b"ajPP", &[mode]);

    let mut mlcl = Vec::with_capacity(8 + mlit.len());
    dmap::push_atom(&mut mlcl, b"mlit", &mlit);

    let mut body = Vec::with_capacity(48 + playlist_global_id.len() + mlcl.len());
    dmap::push_atom(&mut body, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut body, b"mlid", &session_id.to_be_bytes());
    dmap::push_atom(&mut body, b"ajPG", playlist_global_id.as_bytes());
    dmap::push_atom(&mut body, b"mlcl", &mlcl);

    let mut out = Vec::with_capacity(8 + body.len());
    dmap::push_atom(&mut out, b"ajPA", &body);
    out
}

pub fn build_refresh_invite_link_dmap(
    timestamp: u32,
    session_id: u32,
    playlist_global_id: &str,
) -> Vec<u8> {
    let mut body = Vec::with_capacity(48 + playlist_global_id.len());
    dmap::push_atom(&mut body, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut body, b"mlid", &session_id.to_be_bytes());
    dmap::push_atom(&mut body, b"ajPG", playlist_global_id.as_bytes());
    let mut out = Vec::with_capacity(8 + body.len());
    dmap::push_atom(&mut out, b"ajPr", &body);
    out
}

pub fn build_change_invite_type_dmap(
    timestamp: u32,
    revision: u32,
    session_id: u32,
    container_id: u32,
    edit_session_uuid: Option<&str>,
    invite_type: CollaboratorInviteType,
) -> Vec<u8> {
    let metadata = CollaborativeMetadataUpdate {
        invite_type: Some(invite_type),
        ..Default::default()
    };
    build_collaborative_edit_dmap(
        timestamp,
        revision,
        session_id,
        container_id,
        edit_session_uuid,
        &[],
        Some(&metadata),
    )
}

pub fn build_playlist_item_reaction_dmap(
    timestamp: u32,
    revision: u32,
    session_id: u32,
    container_id: u32,
    item_uuid: &str,
    add_reaction: Option<&str>,
    remove_reaction: Option<&str>,
    reaction_timestamp: u64,
) -> Vec<u8> {
    let mut mbcl = Vec::with_capacity(64);
    if let Some(reaction) = add_reaction.map(str::trim).filter(|s| !s.is_empty()) {
        let mut ajrs = Vec::with_capacity(48 + item_uuid.len() + reaction.len());
        dmap::push_atom(&mut ajrs, b"ajCU", item_uuid.trim().as_bytes());
        dmap::push_atom(&mut ajrs, b"ajRU", reaction.as_bytes());
        dmap::push_atom(&mut ajrs, b"ajRD", &reaction_timestamp.to_be_bytes());
        dmap::push_atom(&mut mbcl, b"ajRs", &ajrs);
    } else {
        let reaction = remove_reaction.map(str::trim).unwrap_or_default();
        let mut ajru = Vec::with_capacity(32 + item_uuid.len() + reaction.len());
        dmap::push_atom(&mut ajru, b"ajCU", item_uuid.trim().as_bytes());
        dmap::push_atom(&mut ajru, b"ajRU", reaction.as_bytes());
        dmap::push_atom(&mut mbcl, b"ajRu", &ajru);
    }

    let mut body = Vec::with_capacity(56 + mbcl.len());
    dmap::push_atom(&mut body, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut body, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut body, b"mlid", &session_id.to_be_bytes());
    dmap::push_atom(&mut body, b"miid", &container_id.to_be_bytes());
    dmap::push_atom(&mut body, b"mbcl", &mbcl);

    let mut out = Vec::with_capacity(8 + body.len());
    dmap::push_atom(&mut out, b"ajPe", &body);
    out
}

fn push_position_atoms(out: &mut Vec<u8>, position: &CollaborativePosition) {
    match position {
        CollaborativePosition::Start => {
            dmap::push_atom(out, b"ajPt", &1u32.to_be_bytes());
        }
        CollaborativePosition::End => {
            dmap::push_atom(out, b"ajPt", &2u32.to_be_bytes());
        }
        CollaborativePosition::After(ref_uuid) => {
            dmap::push_atom(out, b"ajPt", &3u32.to_be_bytes());
            dmap::push_atom(out, b"ajRi", ref_uuid.as_bytes());
        }
    }
}

pub fn build_collaborative_edit_dmap(
    timestamp: u32,
    revision: u32,
    session_id: u32,
    container_id: u32,
    edit_session_uuid: Option<&str>,
    commands: &[CollaborativeEditCommand],
    metadata: Option<&CollaborativeMetadataUpdate>,
) -> Vec<u8> {
    let mut mbcl = Vec::new();
    for cmd in commands {
        match cmd {
            CollaborativeEditCommand::Add {
                adam_id,
                position,
                item_uuid,
                position_uuid,
            } => {
                let mut entry = Vec::with_capacity(128);
                push_position_atoms(&mut entry, position);
                dmap::push_atom(&mut entry, b"aeAi", &adam_id.to_be_bytes());
                dmap::push_atom(&mut entry, b"ajCU", item_uuid.as_bytes());
                dmap::push_atom(&mut entry, b"ajPu", position_uuid.as_bytes());
                dmap::push_atom(&mut mbcl, b"ajCa", &entry);
            }
            CollaborativeEditCommand::Remove { item_uuid } => {
                let mut entry = Vec::with_capacity(48);
                dmap::push_atom(&mut entry, b"ajCU", item_uuid.as_bytes());
                dmap::push_atom(&mut mbcl, b"ajCr", &entry);
            }
            CollaborativeEditCommand::Move {
                item_uuid,
                position,
                position_uuid,
            } => {
                let mut entry = Vec::with_capacity(128);
                push_position_atoms(&mut entry, position);
                dmap::push_atom(&mut entry, b"ajCU", item_uuid.as_bytes());
                dmap::push_atom(&mut entry, b"ajPu", position_uuid.as_bytes());
                dmap::push_atom(&mut mbcl, b"ajCm", &entry);
            }
        }
    }

    if let Some(meta) = metadata
        && !meta.is_empty()
    {
        let mut ajmu = Vec::new();
        if let Some(name) = meta.name.as_deref() {
            dmap::push_atom(&mut ajmu, b"minm", name.as_bytes());
        }
        if let Some(desc) = meta.description.as_deref() {
            dmap::push_atom(&mut ajmu, b"aepd", desc.as_bytes());
        }
        if let Some(recipe) = meta.cover_artwork_recipe.as_deref() {
            dmap::push_atom(&mut ajmu, b"ajAR", recipe.as_bytes());
        }
        if let Some(invite_type) = meta.invite_type {
            dmap::push_atom(&mut ajmu, b"ajCO", &invite_type.as_u32().to_be_bytes());
        }
        dmap::push_atom(&mut mbcl, b"ajMU", &ajmu);
    }

    let mut body = Vec::with_capacity(64 + mbcl.len());
    dmap::push_atom(&mut body, b"mstc", &timestamp.to_be_bytes());
    dmap::push_atom(&mut body, b"musr", &revision.to_be_bytes());
    dmap::push_atom(&mut body, b"mlid", &session_id.to_be_bytes());
    dmap::push_atom(&mut body, b"miid", &container_id.to_be_bytes());
    if let Some(es) = edit_session_uuid.filter(|s| !s.is_empty()) {
        dmap::push_atom(&mut body, b"ajES", es.as_bytes());
    }
    dmap::push_atom(&mut body, b"mbcl", &mbcl);

    let mut out = Vec::with_capacity(8 + body.len());
    dmap::push_atom(&mut out, b"ajPe", &body);
    out
}

fn looks_like_nested_dmap(payload: &[u8]) -> bool {
    if payload.len() < 8 {
        return false;
    }
    let mut offset = 0usize;
    let mut count = 0usize;
    while offset < payload.len() {
        if payload.len() - offset < 8 {
            return false;
        }
        let tag = &payload[offset..offset + 4];
        if !tag.iter().all(|b| b.is_ascii_alphanumeric()) {
            return false;
        }
        let len = u32::from_be_bytes(payload[offset + 4..offset + 8].try_into().unwrap_or([0; 4]))
            as usize;
        let Some(next) = offset.checked_add(8).and_then(|v| v.checked_add(len)) else {
            return false;
        };
        if next > payload.len() {
            return false;
        }
        offset = next;
        count += 1;
    }
    count > 0 && offset == payload.len()
}

pub fn parse_collaboration_response(data: &[u8]) -> CollaborationResponse {
    let mut resp = CollaborationResponse::default();

    fn walk(buf: &[u8], resp: &mut CollaborationResponse) {
        for (tag, val) in dmap::iter_atoms(buf) {
            match &tag {
                b"mstt" => {
                    if let Some(v) = dmap::decode_uint(val) {
                        resp.status = v as u32;
                    }
                }
                b"msts" => {
                    if let Some(s) = dmap::decode_str(val) {
                        resp.status_message = s;
                    }
                }
                b"musr" => {
                    if let Some(v) = dmap::decode_uint(val) {
                        resp.revision = v as u32;
                    }
                }
                b"mupr" | b"mupq" => {
                    if let Some(v) = dmap::decode_uint(val) {
                        resp.update_required = v != 0;
                    }
                }
                b"miid" => {
                    if let Some(v) = dmap::decode_uint(val) {
                        resp.container_id = v as u32;
                    }
                }
                b"ajPG" => {
                    if let Some(s) = dmap::decode_str(val) {
                        resp.playlist_global_id = s;
                    }
                }
                b"ajCi" => {
                    if let Some(s) = dmap::decode_str(val) {
                        resp.invite_link = s;
                    }
                }
                b"ajCx" => {
                    if let Some(v) = dmap::decode_uint(val) {
                        resp.invite_link_expiration = v;
                    }
                }
                b"ajCO" => {
                    if let Some(v) = dmap::decode_uint(val) {
                        resp.invite_type = v as u32;
                    }
                }
                b"ajCh" => {
                    if let Some(v) = dmap::decode_uint(val) {
                        resp.is_host = v != 0;
                    }
                }
                b"ajCe" => {
                    if let Some(v) = dmap::decode_uint(val) {
                        resp.limit_status = v as u32;
                    }
                }
                b"spid" => {
                    if let Some(s) = dmap::decode_str(val) {
                        resp.social_profile_id = s;
                    }
                }
                _ if dmap::is_container(tag) || looks_like_nested_dmap(val) => {
                    walk(val, resp);
                }
                _ => {}
            }
        }
    }

    walk(data, &mut resp);
    resp
}

pub fn parse_collaborative_tracks_response(data: &[u8]) -> Vec<CollaborativeTrackEntry> {
    let mut tracks = Vec::new();

    fn walk(buf: &[u8], out: &mut Vec<CollaborativeTrackEntry>) {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                if let Some(entry) = parse_collab_track_mlit(payload) {
                    out.push(entry);
                }
            } else if dmap::is_container(tag) {
                walk(payload, out);
            }
        }
    }

    walk(data, &mut tracks);
    tracks
}

fn parse_collab_track_mlit(buf: &[u8]) -> Option<CollaborativeTrackEntry> {
    let mut entry = CollaborativeTrackEntry::default();
    let mut fallback_adam_id: i64 = 0;

    for (tag, val) in dmap::iter_atoms(buf) {
        match &tag {
            b"miid" => {
                if let Some(v) = dmap::decode_uint(val) {
                    entry.item_id = v as u32;
                }
            }
            b"mcti" => {
                if let Some(v) = dmap::decode_uint(val) {
                    entry.container_item_id = v as u32;
                }
            }
            b"ajCU" => {
                if let Some(s) = dmap::decode_str(val) {
                    entry.item_uuid = s;
                }
            }
            b"ajPu" => {
                if let Some(s) = dmap::decode_str(val) {
                    entry.position_uuid = s;
                }
            }
            b"minm" => {
                if let Some(s) = dmap::decode_str(val) {
                    entry.title = s;
                }
            }
            b"ajsa" | b"aeS2" => {
                if let Some(v) = dmap::decode_uint(val)
                    && v > 0
                {
                    entry.adam_id = v as i64;
                }
            }
            b"asai" | b"aeAi" | b"aeSI" => {
                if let Some(v) = dmap::decode_uint(val)
                    && v > 0
                {
                    fallback_adam_id = v as i64;
                }
            }
            _ => {}
        }
    }

    if entry.adam_id == 0 {
        entry.adam_id = fallback_adam_id;
    }

    if entry.item_id == 0
        && entry.container_item_id == 0
        && entry.item_uuid.is_empty()
        && entry.adam_id == 0
    {
        return None;
    }
    Some(entry)
}

fn find_container_id(data: &[u8], playlist_global_id: &str, playlist_name: &str) -> Option<u32> {
    let mut name_fallback: Option<u32> = None;
    let target_gid = playlist_global_id.trim();
    let target_name = playlist_name.trim();

    fn walk(
        buf: &[u8],
        target_gid: &str,
        target_name: &str,
        name_fallback: &mut Option<u32>,
    ) -> Option<u32> {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                let mut miid: Option<u32> = None;
                let mut aepg: Option<&str> = None;
                let mut ajpg: Option<&str> = None;
                let mut ulid: Option<&str> = None;
                let mut minm: Option<&str> = None;
                for (t, v) in dmap::iter_atoms(payload) {
                    match &t {
                        b"miid" => miid = dmap::decode_uint(v).map(|n| n as u32),
                        b"aePG" => aepg = std::str::from_utf8(v).ok().map(str::trim),
                        b"ajPG" => ajpg = std::str::from_utf8(v).ok().map(str::trim),
                        b"ulid" => ulid = std::str::from_utf8(v).ok().map(str::trim),
                        b"minm" => minm = std::str::from_utf8(v).ok().map(str::trim),
                        _ => {}
                    }
                }
                if let Some(id) = miid {
                    if !target_gid.is_empty()
                        && (aepg == Some(target_gid)
                            || ajpg == Some(target_gid)
                            || ulid == Some(target_gid))
                    {
                        return Some(id);
                    }
                    if name_fallback.is_none()
                        && !target_name.is_empty()
                        && minm.is_some_and(|n| n.eq_ignore_ascii_case(target_name))
                    {
                        *name_fallback = Some(id);
                    }
                }
            } else if dmap::is_container(tag)
                && let Some(found) = walk(payload, target_gid, target_name, name_fallback)
            {
                return Some(found);
            }
        }
        None
    }

    walk(data, target_gid, target_name, &mut name_fallback).or(name_fallback)
}

fn find_playlist_global_id(data: &[u8], playlist_ref: &str, playlist_name: &str) -> Option<String> {
    let mut name_fallback: Option<String> = None;
    let target_ref = playlist_ref.trim();
    let target_name = playlist_name.trim();

    fn walk(
        buf: &[u8],
        target_ref: &str,
        target_name: &str,
        name_fallback: &mut Option<String>,
    ) -> Option<String> {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                let mut aepg: Option<&str> = None;
                let mut ajpg: Option<&str> = None;
                let mut ulid: Option<&str> = None;
                let mut minm: Option<&str> = None;
                for (t, v) in dmap::iter_atoms(payload) {
                    match &t {
                        b"aePG" => {
                            aepg = std::str::from_utf8(v)
                                .ok()
                                .map(str::trim)
                                .filter(|s| !s.is_empty())
                        }
                        b"ajPG" => {
                            ajpg = std::str::from_utf8(v)
                                .ok()
                                .map(str::trim)
                                .filter(|s| !s.is_empty())
                        }
                        b"ulid" => {
                            ulid = std::str::from_utf8(v)
                                .ok()
                                .map(str::trim)
                                .filter(|s| !s.is_empty())
                        }
                        b"minm" => {
                            minm = std::str::from_utf8(v)
                                .ok()
                                .map(str::trim)
                                .filter(|s| !s.is_empty())
                        }
                        _ => {}
                    }
                }
                if let Some(gid) = ajpg.or(aepg) {
                    if !target_ref.is_empty()
                        && (aepg == Some(target_ref)
                            || ajpg == Some(target_ref)
                            || ulid == Some(target_ref))
                    {
                        return Some(gid.to_owned());
                    }
                    if name_fallback.is_none()
                        && !target_name.is_empty()
                        && minm.is_some_and(|n| n.eq_ignore_ascii_case(target_name))
                    {
                        *name_fallback = Some(gid.to_owned());
                    }
                }
            } else if dmap::is_container(tag)
                && let Some(found) = walk(payload, target_ref, target_name, name_fallback)
            {
                return Some(found);
            }
        }
        None
    }

    walk(data, target_ref, target_name, &mut name_fallback).or(name_fallback)
}

fn summarize_containers(data: &[u8]) -> String {
    let mut count = 0usize;
    let mut samples: Vec<String> = Vec::new();
    fn walk(buf: &[u8], count: &mut usize, samples: &mut Vec<String>) {
        for (tag, payload) in dmap::iter_atoms(buf) {
            if &tag == b"mlit" {
                *count += 1;
                if samples.len() < 8 {
                    let mut miid: Option<u32> = None;
                    let mut gid = String::new();
                    let mut name = String::new();
                    for (t, v) in dmap::iter_atoms(payload) {
                        match &t {
                            b"miid" => miid = dmap::decode_uint(v).map(|n| n as u32),
                            b"aePG" | b"ajPG" => {
                                if gid.is_empty()
                                    && let Ok(s) = std::str::from_utf8(v)
                                {
                                    gid = s.trim().to_owned();
                                }
                            }
                            b"minm" => {
                                if let Ok(s) = std::str::from_utf8(v) {
                                    name = s.trim().to_owned();
                                }
                            }
                            _ => {}
                        }
                    }
                    samples.push(format!("{:?}/{}:{}", miid, gid, name));
                }
            } else if dmap::is_container(tag) {
                walk(payload, count, samples);
            }
        }
    }
    walk(data, &mut count, &mut samples);
    format!("count={count} sample=[{}]", samples.join(", "))
}

fn resolve_playlist_container_id(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    playlist_global_id: &str,
    playlist_name: &str,
) -> Result<u32, AppleStoreError> {
    let url = format!(
        "{}/databases/{db_id}/containers?session-id={}&revision-number={revision}&delta=0&meta={COLLAB_CONTAINERS_META}",
        daap.base_url(),
        daap.session_id()
    );
    let body = daap.get(&url, "DAAP containers")?;
    if let Some(id) = find_container_id(&body, playlist_global_id, playlist_name) {
        return Ok(id);
    }
    let diag = summarize_containers(&body);
    eprintln!(
        "[amuseic-collab] playlist not found: gid={playlist_global_id} name={playlist_name} db_id={db_id} rev={revision} {diag}"
    );
    Err(AppleStoreError::Store(format!(
        "Playlist {playlist_global_id} not found in Apple Cloud Library"
    )))
}

fn resolve_playlist_global_id(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    playlist_ref: &str,
    playlist_name: &str,
) -> Result<String, AppleStoreError> {
    let trimmed = playlist_ref.trim();
    if trimmed.starts_with("pl.") {
        return Ok(trimmed.to_owned());
    }
    let url = format!(
        "{}/databases/{db_id}/containers?session-id={}&revision-number={revision}&delta=0&meta={COLLAB_CONTAINERS_META}",
        daap.base_url(),
        daap.session_id()
    );
    let body = daap.get(&url, "DAAP containers")?;
    if let Some(gid) = find_playlist_global_id(&body, trimmed, playlist_name) {
        return Ok(gid);
    }
    if !trimmed.is_empty() {
        return Ok(trimmed.to_owned());
    }
    Err(AppleStoreError::Store(
        "Playlist global ID not found in Apple Cloud Library".into(),
    ))
}

fn fetch_collaborative_tracks_in_session(
    daap: &DaapSession,
    db_id: u32,
    revision: u32,
    container_id: u32,
) -> Result<Vec<CollaborativeTrackEntry>, AppleStoreError> {
    let url = format!(
        "{}/databases/{db_id}/containers/{container_id}/items?session-id={}&revision-number={revision}&delta=0&meta={COLLAB_CONTAINER_ITEMS_META}",
        daap.base_url(),
        daap.session_id()
    );
    let body = daap.get(&url, "DAAP container items")?;
    Ok(parse_collaborative_tracks_response(&body))
}

pub(crate) fn post_collaboration(
    daap: &DaapSession,
    db_id: u32,
    dmap_body: &[u8],
    label: &str,
) -> Result<CollaborationResponse, AppleStoreError> {
    let url = format!(
        "{}/databases/{db_id}/collaboration?session-id={}",
        daap.base_url(),
        daap.session_id()
    );
    let (status, body) = daap.post_dmap_raw(&url, dmap_body)?;
    if !(200..300).contains(&status) {
        let parsed_err = parse_collaboration_response(&body);
        let detail = if parsed_err.status != 0 || !parsed_err.status_message.is_empty() {
            format!(
                " (dmap status={}{})",
                parsed_err.status,
                if parsed_err.status_message.is_empty() {
                    String::new()
                } else {
                    format!(", msg={}", parsed_err.status_message)
                }
            )
        } else {
            dmap::format_body_snippet(&body)
        };
        return Err(AppleStoreError::Store(format!(
            "{label} returned HTTP {status}{detail}"
        )));
    }
    let parsed = parse_collaboration_response(&body);
    if parsed.status != 0 && parsed.status != 200 {
        let msg = if parsed.status_message.is_empty() {
            format!(
                "{label} returned DMAP status {} (limit_status={}){}",
                parsed.status,
                parsed.limit_status,
                dmap::format_body_snippet(&body)
            )
        } else {
            format!(
                "{label} failed (status {}): {}",
                parsed.status, parsed.status_message
            )
        };
        return Err(AppleStoreError::Store(msg));
    }
    Ok(parsed)
}

fn open_session_with_db(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
) -> Result<(DaapSession, u32, u32), AppleStoreError> {
    let bag = resolve_cloud_bag_urls(client, session)?;
    let daap = DaapSession::open(client, session, &bag.daap_base_url)?;
    let revision = daap.update_revision()?;
    let db_id = daap.database_id(revision)?;
    Ok((daap, db_id, revision))
}

pub(crate) fn fetch_collaborative_tracks(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
) -> Result<Vec<CollaborativeTrackEntry>, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let container_id =
        resolve_playlist_container_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    fetch_collaborative_tracks_in_session(&daap, db_id, revision, container_id)
}

pub(crate) fn edit_collaborative_playlist(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    commands: &[CollaborativeEditCommand],
    metadata: Option<&CollaborativeMetadataUpdate>,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let container_id =
        resolve_playlist_container_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let edit_session = generate_collab_uuid();
    let body = build_collaborative_edit_dmap(
        unix_timestamp_u32(),
        revision,
        daap.session_id(),
        container_id,
        Some(&edit_session),
        commands,
        metadata,
    );
    post_collaboration(&daap, db_id, &body, "DAAP collaborative edit")
}

pub(crate) fn add_tracks_to_collaborative_playlist(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    adam_ids: &[i64],
    position: CollaborativePosition,
) -> Result<CollaborationResponse, AppleStoreError> {
    if adam_ids.is_empty() {
        return Err(AppleStoreError::Store(
            "No valid numeric catalog song IDs to add to collaborative playlist".into(),
        ));
    }
    let mut commands = Vec::with_capacity(adam_ids.len());
    let mut prev_uuid: Option<String> = None;
    for (idx, &adam_id) in adam_ids.iter().enumerate() {
        let item_uuid = generate_collab_uuid();
        let position_uuid = generate_collab_uuid();
        let cmd_pos = if idx == 0 {
            position.clone()
        } else if let Some(ref prev) = prev_uuid {
            match position {
                CollaborativePosition::End => CollaborativePosition::End,
                CollaborativePosition::Start | CollaborativePosition::After(_) => {
                    CollaborativePosition::After(prev.clone())
                }
            }
        } else {
            CollaborativePosition::End
        };
        prev_uuid = Some(item_uuid.clone());
        commands.push(CollaborativeEditCommand::Add {
            adam_id,
            position: cmd_pos,
            item_uuid,
            position_uuid,
        });
    }
    edit_collaborative_playlist(
        client,
        session,
        playlist_global_id,
        playlist_name,
        &commands,
        None,
    )
}

pub(crate) fn remove_track_from_collaborative_playlist(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    track_index: Option<usize>,
    adam_id_hint: Option<i64>,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let container_id =
        resolve_playlist_container_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let tracks = fetch_collaborative_tracks_in_session(&daap, db_id, revision, container_id)?;

    let target = track_index
        .and_then(|idx| tracks.get(idx))
        .filter(|t| {
            !t.item_uuid.is_empty()
                && adam_id_hint.is_none_or(|hint| hint <= 0 || t.adam_id == 0 || t.adam_id == hint)
        })
        .or_else(|| {
            adam_id_hint.filter(|&id| id > 0).and_then(|id| {
                tracks
                    .iter()
                    .find(|t| t.adam_id == id && !t.item_uuid.is_empty())
            })
        })
        .or_else(|| {
            track_index
                .and_then(|idx| tracks.get(idx))
                .filter(|t| !t.item_uuid.is_empty())
        })
        .ok_or_else(|| {
            AppleStoreError::Store(
                "Could not locate collaborative track UUID in Apple Cloud Library".into(),
            )
        })?;

    let commands = vec![CollaborativeEditCommand::Remove {
        item_uuid: target.item_uuid.clone(),
    }];
    let edit_session = generate_collab_uuid();
    let body = build_collaborative_edit_dmap(
        unix_timestamp_u32(),
        revision,
        daap.session_id(),
        container_id,
        Some(&edit_session),
        &commands,
        None,
    );
    post_collaboration(&daap, db_id, &body, "DAAP collaborative remove track")
}

pub(crate) fn move_track_in_collaborative_playlist(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    from_index: usize,
    to_index: usize,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let container_id =
        resolve_playlist_container_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let tracks = fetch_collaborative_tracks_in_session(&daap, db_id, revision, container_id)?;
    let moving = tracks
        .get(from_index)
        .filter(|t| !t.item_uuid.is_empty())
        .ok_or_else(|| {
            AppleStoreError::Store(format!(
                "Collaborative track index {from_index} out of range or missing UUID"
            ))
        })?;

    let clamped_to = to_index.min(tracks.len().saturating_sub(1));
    if clamped_to == from_index {
        return Ok(CollaborationResponse {
            status: 200,
            revision,
            container_id,
            playlist_global_id: playlist_global_id.to_owned(),
            ..Default::default()
        });
    }

    let position = if clamped_to == 0 {
        CollaborativePosition::Start
    } else {
        let remaining: Vec<&CollaborativeTrackEntry> = tracks
            .iter()
            .enumerate()
            .filter(|(i, _)| *i != from_index)
            .map(|(_, t)| t)
            .collect();
        match remaining.get(clamped_to.saturating_sub(1)) {
            Some(prev) if !prev.item_uuid.is_empty() => {
                CollaborativePosition::After(prev.item_uuid.clone())
            }
            _ => CollaborativePosition::End,
        }
    };

    let commands = vec![CollaborativeEditCommand::Move {
        item_uuid: moving.item_uuid.clone(),
        position,
        position_uuid: generate_collab_uuid(),
    }];
    let edit_session = generate_collab_uuid();
    let body = build_collaborative_edit_dmap(
        unix_timestamp_u32(),
        revision,
        daap.session_id(),
        container_id,
        Some(&edit_session),
        &commands,
        None,
    );
    post_collaboration(&daap, db_id, &body, "DAAP collaborative move track")
}

pub fn compute_collaborative_diff_commands(
    current: &[CollaborativeTrackEntry],
    desired_adam_ids: &[i64],
) -> Vec<CollaborativeEditCommand> {
    let mut pools: HashMap<i64, Vec<String>> = HashMap::new();
    for entry in current {
        if entry.adam_id > 0 && !entry.item_uuid.is_empty() {
            pools
                .entry(entry.adam_id)
                .or_default()
                .push(entry.item_uuid.clone());
        }
    }
    for list in pools.values_mut() {
        list.reverse();
    }

    let mut desired_plan: Vec<(i64, Option<String>)> = Vec::with_capacity(desired_adam_ids.len());
    for &adam_id in desired_adam_ids {
        let reused = pools.get_mut(&adam_id).and_then(Vec::pop);
        desired_plan.push((adam_id, reused));
    }

    let mut commands = Vec::new();

    let mut removed_uuids = Vec::new();
    for list in pools.values() {
        for uuid in list {
            removed_uuids.push(uuid.clone());
        }
    }
    for entry in current {
        if entry.adam_id == 0 && !entry.item_uuid.is_empty() {
            removed_uuids.push(entry.item_uuid.clone());
        }
    }
    for uuid in &removed_uuids {
        commands.push(CollaborativeEditCommand::Remove {
            item_uuid: uuid.clone(),
        });
    }

    let mut live_order: Vec<String> = current
        .iter()
        .filter(|e| !e.item_uuid.is_empty() && !removed_uuids.contains(&e.item_uuid))
        .map(|e| e.item_uuid.clone())
        .collect();

    let mut prev_uuid: Option<String> = None;
    for (idx, (adam_id, existing_uuid)) in desired_plan.into_iter().enumerate() {
        let target_pos = match prev_uuid.as_deref() {
            None => CollaborativePosition::Start,
            Some(prev) => CollaborativePosition::After(prev.to_owned()),
        };

        if let Some(uuid) = existing_uuid {
            let already_in_place = live_order.get(idx).map(String::as_str) == Some(uuid.as_str());
            if !already_in_place {
                commands.push(CollaborativeEditCommand::Move {
                    item_uuid: uuid.clone(),
                    position: target_pos,
                    position_uuid: generate_collab_uuid(),
                });
                if let Some(old_pos) = live_order.iter().position(|u| u == &uuid) {
                    live_order.remove(old_pos);
                }
                let insert_at = idx.min(live_order.len());
                live_order.insert(insert_at, uuid.clone());
            }
            prev_uuid = Some(uuid);
        } else if adam_id > 0 {
            let new_uuid = generate_collab_uuid();
            commands.push(CollaborativeEditCommand::Add {
                adam_id,
                position: target_pos,
                item_uuid: new_uuid.clone(),
                position_uuid: generate_collab_uuid(),
            });
            let insert_at = idx.min(live_order.len());
            live_order.insert(insert_at, new_uuid.clone());
            prev_uuid = Some(new_uuid);
        }
    }

    commands
}

pub(crate) fn replace_collaborative_playlist_tracks(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    desired_adam_ids: &[i64],
    metadata: Option<&CollaborativeMetadataUpdate>,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let container_id =
        resolve_playlist_container_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let current = fetch_collaborative_tracks_in_session(&daap, db_id, revision, container_id)?;
    let commands = compute_collaborative_diff_commands(&current, desired_adam_ids);
    let has_meta = metadata.is_some_and(|m| !m.is_empty());
    if commands.is_empty() && !has_meta {
        return Ok(CollaborationResponse {
            status: 200,
            revision,
            container_id,
            playlist_global_id: playlist_global_id.to_owned(),
            ..Default::default()
        });
    }
    let edit_session = generate_collab_uuid();
    let body = build_collaborative_edit_dmap(
        unix_timestamp_u32(),
        revision,
        daap.session_id(),
        container_id,
        Some(&edit_session),
        &commands,
        metadata,
    );
    post_collaboration(&daap, db_id, &body, "DAAP collaborative replace tracks")
}

pub(crate) fn start_collaboration(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    invite_type: CollaboratorInviteType,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let container_id =
        resolve_playlist_container_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let body = build_start_collaboration_dmap(
        unix_timestamp_u32(),
        daap.session_id(),
        container_id,
        invite_type,
    );
    post_collaboration(&daap, db_id, &body, "DAAP start collaboration")
}

pub(crate) fn end_collaboration(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let container_id =
        resolve_playlist_container_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let body = build_end_collaboration_dmap(unix_timestamp_u32(), daap.session_id(), container_id);
    post_collaboration(&daap, db_id, &body, "DAAP end collaboration")
}

pub(crate) fn join_collaboration(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    invite_url: &str,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, _revision) = open_session_with_db(client, session)?;
    let body = build_join_collaboration_dmap(
        unix_timestamp_u32(),
        daap.session_id(),
        playlist_global_id.trim(),
        invite_url.trim(),
    );
    post_collaboration(&daap, db_id, &body, "DAAP join collaboration")
}

pub(crate) fn leave_collaboration(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    social_profile_ids: &[&str],
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let resolved_gid = resolve_playlist_global_id(&daap, db_id, revision, playlist_global_id, "")?;
    let body = build_leave_collaboration_dmap(
        unix_timestamp_u32(),
        daap.session_id(),
        &resolved_gid,
        social_profile_ids,
    );
    post_collaboration(&daap, db_id, &body, "DAAP leave collaboration")
}

pub(crate) fn approve_collaborator(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    social_profile_id: &str,
    approve: bool,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let resolved_gid = resolve_playlist_global_id(&daap, db_id, revision, playlist_global_id, "")?;
    let body = build_approve_collaborator_dmap(
        unix_timestamp_u32(),
        daap.session_id(),
        &resolved_gid,
        social_profile_id.trim(),
        approve,
    );
    post_collaboration(&daap, db_id, &body, "DAAP approve collaborator")
}

pub(crate) fn change_collaboration_invite_type(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    invite_type: CollaboratorInviteType,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let container_id =
        resolve_playlist_container_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let body = build_change_invite_type_dmap(
        unix_timestamp_u32(),
        revision,
        daap.session_id(),
        container_id,
        None,
        invite_type,
    );
    post_collaboration(&daap, db_id, &body, "DAAP change collaboration invite type")
}

pub(crate) fn set_playlist_item_reaction(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    item_uuid: &str,
    add_reaction: Option<&str>,
    remove_reaction: Option<&str>,
) -> Result<CollaborationResponse, AppleStoreError> {
    let trimmed_uuid = item_uuid.trim();
    if trimmed_uuid.is_empty() {
        return Err(AppleStoreError::Store(
            "DAAP playlist item reaction requires a non-empty item UUID".into(),
        ));
    }
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let container_id =
        resolve_playlist_container_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let now = unix_timestamp_u32();
    let body = build_playlist_item_reaction_dmap(
        now,
        revision,
        daap.session_id(),
        container_id,
        trimmed_uuid,
        add_reaction,
        remove_reaction,
        u64::from(now),
    );
    post_collaboration(&daap, db_id, &body, "DAAP playlist item reaction")
}

pub(crate) fn react_to_collaborative_track(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
    playlist_name: &str,
    track_index: Option<usize>,
    adam_id_hint: Option<i64>,
    add_reaction: Option<&str>,
    remove_reaction: Option<&str>,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let container_id =
        resolve_playlist_container_id(&daap, db_id, revision, playlist_global_id, playlist_name)?;
    let tracks = fetch_collaborative_tracks_in_session(&daap, db_id, revision, container_id)?;
    let target = track_index
        .and_then(|idx| tracks.get(idx))
        .filter(|t| {
            !t.item_uuid.is_empty()
                && adam_id_hint.is_none_or(|hint| hint <= 0 || t.adam_id == 0 || t.adam_id == hint)
        })
        .or_else(|| {
            adam_id_hint.filter(|&id| id > 0).and_then(|id| {
                tracks
                    .iter()
                    .find(|t| t.adam_id == id && !t.item_uuid.is_empty())
            })
        })
        .or_else(|| {
            track_index
                .and_then(|idx| tracks.get(idx))
                .filter(|t| !t.item_uuid.is_empty())
        })
        .ok_or_else(|| {
            AppleStoreError::Store("Could not locate collaborative track UUID for reaction".into())
        })?;
    let now = unix_timestamp_u32();
    let body = build_playlist_item_reaction_dmap(
        now,
        revision,
        daap.session_id(),
        container_id,
        &target.item_uuid,
        add_reaction,
        remove_reaction,
        u64::from(now),
    );
    post_collaboration(&daap, db_id, &body, "DAAP playlist item reaction")
}

pub(crate) fn refresh_collaboration_invite_link(
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    playlist_global_id: &str,
) -> Result<CollaborationResponse, AppleStoreError> {
    let (daap, db_id, revision) = open_session_with_db(client, session)?;
    let resolved_gid = resolve_playlist_global_id(&daap, db_id, revision, playlist_global_id, "")?;
    let body =
        build_refresh_invite_link_dmap(unix_timestamp_u32(), daap.session_id(), &resolved_gid);
    post_collaboration(&daap, db_id, &body, "DAAP refresh invite link")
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
    fn generates_valid_uppercase_uuid_v4() {
        let uuid = generate_collab_uuid();
        assert_eq!(uuid.len(), 36);
        let parts: Vec<&str> = uuid.split('-').collect();
        assert_eq!(parts.len(), 5);
        assert_eq!(parts[0].len(), 8);
        assert_eq!(parts[1].len(), 4);
        assert_eq!(parts[2].len(), 4);
        assert_eq!(parts[3].len(), 4);
        assert_eq!(parts[4].len(), 12);
        assert!(parts[2].starts_with('4'));
        assert!(matches!(
            parts[3].chars().next(),
            Some('8' | '9' | 'A' | 'B')
        ));
    }

    #[test]
    fn encodes_start_and_end_collaboration_dmap() {
        let start = build_start_collaboration_dmap(
            1_700_000_000,
            42,
            101,
            CollaboratorInviteType::ApprovalRequired,
        );
        assert_eq!(&start[0..4], b"ajcs");
        assert_eq!(
            dmap::parse_u32_recursive(&start, *b"mstc"),
            Some(1_700_000_000)
        );
        assert_eq!(dmap::parse_u32_recursive(&start, *b"mlid"), Some(42));
        assert_eq!(dmap::parse_u32_recursive(&start, *b"miid"), Some(101));
        assert_eq!(dmap::parse_u32_recursive(&start, *b"ajCO"), Some(2));

        let end = build_end_collaboration_dmap(1_700_000_001, 42, 101);
        assert_eq!(&end[0..4], b"ajce");
        assert_eq!(dmap::parse_u32_recursive(&end, *b"miid"), Some(101));
        assert_eq!(dmap::parse_u32_recursive(&end, *b"ajCO"), None);
    }

    #[test]
    fn encodes_join_leave_approve_and_refresh_dmap() {
        let join = build_join_collaboration_dmap(100, 7, "pl.u-ABC", "invite-token-123");
        assert_eq!(&join[0..4], b"ajPj");
        let parsed_join = parse_collaboration_response(&join);
        assert_eq!(parsed_join.playlist_global_id, "pl.u-ABC");
        assert_eq!(parsed_join.invite_link, "invite-token-123");

        let leave = build_leave_collaboration_dmap(100, 7, "pl.u-ABC", &["sp.user1"]);
        assert_eq!(&leave[0..4], b"ajPL");
        let parsed_leave = parse_collaboration_response(&leave);
        assert_eq!(parsed_leave.playlist_global_id, "pl.u-ABC");
        assert_eq!(parsed_leave.social_profile_id, "sp.user1");

        let approve = build_approve_collaborator_dmap(100, 7, "pl.u-ABC", "sp.pending", true);
        assert_eq!(&approve[0..4], b"ajPA");
        assert!(approve.windows(4).any(|w| w == b"ajPP"));
        let ajpp_pos = approve.windows(4).position(|w| w == b"ajPP").unwrap();
        assert_eq!(approve[ajpp_pos + 8], 1u8);

        let decline = build_approve_collaborator_dmap(100, 7, "pl.u-ABC", "sp.pending", false);
        let ajpp_pos = decline.windows(4).position(|w| w == b"ajPP").unwrap();
        assert_eq!(decline[ajpp_pos + 8], 2u8);

        let refresh = build_refresh_invite_link_dmap(100, 7, "pl.u-ABC");
        assert_eq!(&refresh[0..4], b"ajPr");
        let parsed_refresh = parse_collaboration_response(&refresh);
        assert_eq!(parsed_refresh.playlist_global_id, "pl.u-ABC");
    }

    #[test]
    fn encodes_collaborative_edit_commands_and_metadata() {
        let cmds = vec![
            CollaborativeEditCommand::Add {
                adam_id: 1440857780,
                position: CollaborativePosition::After("REF-UUID".into()),
                item_uuid: "NEW-ITEM-UUID".into(),
                position_uuid: "NEW-POS-UUID".into(),
            },
            CollaborativeEditCommand::Remove {
                item_uuid: "OLD-ITEM-UUID".into(),
            },
            CollaborativeEditCommand::Move {
                item_uuid: "MOVE-ITEM-UUID".into(),
                position: CollaborativePosition::Start,
                position_uuid: "MOVE-POS-UUID".into(),
            },
        ];
        let meta = CollaborativeMetadataUpdate {
            name: Some("Road Trip".into()),
            description: Some("Shared tunes".into()),
            cover_artwork_recipe: Some(r#"{"version":"0.1"}"#.into()),
            invite_type: Some(CollaboratorInviteType::Open),
        };
        let dmap = build_collaborative_edit_dmap(
            1_700_000_000,
            55,
            99,
            202,
            Some("SESSION-UUID"),
            &cmds,
            Some(&meta),
        );
        assert_eq!(&dmap[0..4], b"ajPe");
        assert_eq!(dmap::parse_u32_recursive(&dmap, *b"musr"), Some(55));
        assert_eq!(dmap::parse_u32_recursive(&dmap, *b"mlid"), Some(99));
        assert_eq!(dmap::parse_u32_recursive(&dmap, *b"miid"), Some(202));
        assert!(dmap.windows(4).any(|w| w == b"ajES"));
        assert!(dmap.windows(4).any(|w| w == b"mbcl"));
        assert!(dmap.windows(4).any(|w| w == b"ajCa"));
        assert!(dmap.windows(4).any(|w| w == b"ajCr"));
        assert!(dmap.windows(4).any(|w| w == b"ajCm"));
        assert!(dmap.windows(4).any(|w| w == b"ajMU"));
        assert!(dmap.windows(4).any(|w| w == b"ajRi"));
        assert!(dmap.windows(4).any(|w| w == b"aeAi"));
        assert!(dmap.windows(4).any(|w| w == b"aepd"));
        assert!(dmap.windows(4).any(|w| w == b"ajAR"));
        assert_eq!(dmap::parse_u32_recursive(&dmap, *b"ajCO"), Some(1));
    }

    #[test]
    fn parses_collaboration_response_and_tracks() {
        let mut inner = Vec::new();
        inner.extend_from_slice(&atom(b"mstt", &200u32.to_be_bytes()));
        inner.extend_from_slice(&atom(b"musr", &88u32.to_be_bytes()));
        inner.extend_from_slice(&atom(b"mupr", &[1u8]));
        inner.extend_from_slice(&atom(b"miid", &303u32.to_be_bytes()));
        inner.extend_from_slice(&atom(b"ajPG", b"pl.u-XYZ"));
        inner.extend_from_slice(&atom(b"ajCi", b"invite-link-xyz"));
        inner.extend_from_slice(&atom(b"ajCx", &1_800_000_000u64.to_be_bytes()));
        inner.extend_from_slice(&atom(b"ajCO", &2u32.to_be_bytes()));
        inner.extend_from_slice(&atom(b"ajCh", &[1u8]));
        let raw = atom(b"ajcr", &inner);

        let resp = parse_collaboration_response(&raw);
        assert_eq!(resp.status, 200);
        assert_eq!(resp.revision, 88);
        assert!(resp.update_required);
        assert_eq!(resp.container_id, 303);
        assert_eq!(resp.playlist_global_id, "pl.u-XYZ");
        assert_eq!(resp.invite_link, "invite-link-xyz");
        assert_eq!(resp.invite_link_expiration, 1_800_000_000);
        assert_eq!(resp.invite_type, 2);
        assert!(resp.is_host);

        let mut mlit = Vec::new();
        mlit.extend_from_slice(&atom(b"miid", &11u32.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"mcti", &22u32.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"aeS2", &1440857780u64.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"ajCU", b"ITEM-UUID-1"));
        mlit.extend_from_slice(&atom(b"ajPu", b"POS-UUID-1"));
        mlit.extend_from_slice(&atom(b"minm", b"Track One"));
        let apso = atom(b"apso", &atom(b"mlcl", &atom(b"mlit", &mlit)));

        let tracks = parse_collaborative_tracks_response(&apso);
        assert_eq!(tracks.len(), 1);
        assert_eq!(tracks[0].item_id, 11);
        assert_eq!(tracks[0].container_item_id, 22);
        assert_eq!(tracks[0].adam_id, 1440857780);
        assert_eq!(tracks[0].item_uuid, "ITEM-UUID-1");
        assert_eq!(tracks[0].position_uuid, "POS-UUID-1");
        assert_eq!(tracks[0].title, "Track One");
    }

    #[test]
    fn computes_diff_commands_for_reorder_remove_and_add() {
        let current = vec![
            CollaborativeTrackEntry {
                adam_id: 100,
                item_uuid: "U1".into(),
                ..Default::default()
            },
            CollaborativeTrackEntry {
                adam_id: 200,
                item_uuid: "U2".into(),
                ..Default::default()
            },
            CollaborativeTrackEntry {
                adam_id: 300,
                item_uuid: "U3".into(),
                ..Default::default()
            },
        ];

        let cmds = compute_collaborative_diff_commands(&current, &[300, 100, 400]);
        assert!(matches!(
            &cmds[0],
            CollaborativeEditCommand::Remove { item_uuid } if item_uuid == "U2"
        ));
        assert!(matches!(
            &cmds[1],
            CollaborativeEditCommand::Move {
                item_uuid,
                position: CollaborativePosition::Start,
                ..
            } if item_uuid == "U3"
        ));
        assert!(matches!(
            &cmds[2],
            CollaborativeEditCommand::Add {
                adam_id: 400,
                position: CollaborativePosition::After(r),
                ..
            } if r == "U1"
        ));
        assert_eq!(cmds.len(), 3);
    }

    #[test]
    fn encodes_playlist_item_reaction_add_and_remove() {
        let add = build_playlist_item_reaction_dmap(
            1_700_000_000,
            15,
            88,
            303,
            "ITEM-UUID-9",
            Some("🔥"),
            None,
            1_700_000_123,
        );
        assert_eq!(&add[0..4], b"ajPe");
        assert_eq!(dmap::parse_u32_recursive(&add, *b"musr"), Some(15));
        assert_eq!(dmap::parse_u32_recursive(&add, *b"mlid"), Some(88));
        assert_eq!(dmap::parse_u32_recursive(&add, *b"miid"), Some(303));
        assert!(add.windows(4).any(|w| w == b"ajRs"));
        assert!(!add.windows(4).any(|w| w == b"ajRu"));
        assert!(add.windows(4).any(|w| w == b"ajCU"));
        assert!(add.windows(4).any(|w| w == b"ajRU"));
        assert!(add.windows(4).any(|w| w == b"ajRD"));

        let remove = build_playlist_item_reaction_dmap(
            1_700_000_005,
            16,
            88,
            303,
            "ITEM-UUID-9",
            None,
            Some("🔥"),
            0,
        );
        assert_eq!(&remove[0..4], b"ajPe");
        assert!(remove.windows(4).any(|w| w == b"ajRu"));
        assert!(!remove.windows(4).any(|w| w == b"ajRs"));
        assert!(remove.windows(4).any(|w| w == b"ajCU"));
        assert!(remove.windows(4).any(|w| w == b"ajRU"));
        assert!(!remove.windows(4).any(|w| w == b"ajRD"));
    }

    #[test]
    fn finds_container_id_via_ulid() {
        let mut mlit = Vec::new();
        mlit.extend_from_slice(&atom(b"miid", &777u32.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"ulid", b"p.ULID123"));
        mlit.extend_from_slice(&atom(b"minm", b"My Mix"));
        let raw = atom(b"aply", &atom(b"mlcl", &atom(b"mlit", &mlit)));
        assert_eq!(find_container_id(&raw, "p.ULID123", ""), Some(777));
    }

    #[test]
    fn change_invite_type_without_edit_session_omits_ajes() {
        let dmap = build_change_invite_type_dmap(
            1_700_000_000,
            12,
            34,
            56,
            None,
            CollaboratorInviteType::ApprovalRequired,
        );
        assert_eq!(&dmap[0..4], b"ajPe");
        assert!(!dmap.windows(4).any(|w| w == b"ajES"));
        assert_eq!(dmap::parse_u32_recursive(&dmap, *b"ajCO"), Some(2));
    }

    #[test]
    fn resolves_playlist_global_id_from_ulid() {
        let mut mlit = Vec::new();
        mlit.extend_from_slice(&atom(b"miid", &888u32.to_be_bytes()));
        mlit.extend_from_slice(&atom(b"ulid", b"p.ADUH1"));
        mlit.extend_from_slice(&atom(b"ajPG", b"pl.u-ADUH999"));
        mlit.extend_from_slice(&atom(b"minm", b"aduh"));
        let raw = atom(b"aply", &atom(b"mlcl", &atom(b"mlit", &mlit)));
        assert_eq!(
            find_playlist_global_id(&raw, "p.ADUH1", "").as_deref(),
            Some("pl.u-ADUH999")
        );
        assert_eq!(
            find_playlist_global_id(&raw, "", "ADUH").as_deref(),
            Some("pl.u-ADUH999")
        );
    }
}
