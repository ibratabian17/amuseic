use super::dmap;
use crate::client::{AppleStoreError, store_request_raw};
use crate::ffi::{aauth_client, aauth_store_session};

pub(crate) const DAAP_SUPPORTED_FEATURES: &str = "1643";

pub(crate) const DAAP_HEADERS: [(&str, &str); 8] = [
    ("Client-DAAP-Version", "3.9"),
    ("Client-Cloud-DAAP-Version", "1.6/UnknownAndroid"),
    ("Client-Cloud-DAAP-Request-Reason", "1"),
    ("X-DAAP-Supported-Features", DAAP_SUPPORTED_FEATURES),
    ("X-Apple-Private-Listening", "false"),
    ("Accept-Language", "en-us"),
    ("Connection", "keep-alive"),
    ("Accept-Encoding", "identity"),
];

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq)]
pub(crate) struct DaapUpdateInfo {
    pub(crate) server_revision: u32,
    pub(crate) reset_sync_required: bool,
    pub(crate) reconnect_interval: u32,
}

pub(crate) fn parse_update_response(body: &[u8]) -> Result<DaapUpdateInfo, AppleStoreError> {
    let mut info = DaapUpdateInfo::default();
    let mut found_rev = false;

    fn walk(buf: &[u8], info: &mut DaapUpdateInfo, found_rev: &mut bool) {
        for (tag, payload) in dmap::iter_atoms(buf) {
            match &tag {
                b"musr" => {
                    if let Some(v) = dmap::decode_uint(payload) {
                        info.server_revision = v as u32;
                        *found_rev = true;
                    }
                }
                b"ajRS" => {
                    if let Some(v) = dmap::decode_uint(payload) {
                        info.reset_sync_required = v != 0;
                    }
                }
                b"aeRC" => {
                    if let Some(v) = dmap::decode_uint(payload) {
                        info.reconnect_interval = v as u32;
                    }
                }
                _ if dmap::is_container(tag) => walk(payload, info, found_rev),
                _ => {}
            }
        }
    }

    walk(body, &mut info, &mut found_rev);
    if !found_rev {
        return Err(AppleStoreError::Store(
            "DAAP update response missing revision (musr)".into(),
        ));
    }
    Ok(info)
}

pub(crate) struct DaapSession {
    client: *mut aauth_client,
    session: *mut aauth_store_session,
    base_url: String,
    session_id: u32,
}

impl DaapSession {
    pub(crate) fn open(
        client: *mut aauth_client,
        session: *mut aauth_store_session,
        daap_base_url: &str,
    ) -> Result<Self, AppleStoreError> {
        let base_url = daap_base_url.trim_end_matches('/').to_owned();
        let url = format!("{base_url}/login");
        let (status, body) = store_request_raw(client, session, &url, "GET", &DAAP_HEADERS, &[])?;
        if !(200..300).contains(&status) {
            return Err(AppleStoreError::Store(format!(
                "DAAP login returned HTTP {status}{}",
                dmap::format_body_snippet(&body)
            )));
        }
        let session_id = dmap::parse_u32_recursive(&body, *b"mlid").ok_or_else(|| {
            AppleStoreError::Store("DAAP login response missing session-id (mlid)".into())
        })?;
        Ok(Self {
            client,
            session,
            base_url,
            session_id,
        })
    }

    /// The same login, after the store was unlocked and its pointers may have changed.
    pub(crate) fn for_session(
        &self,
        client: *mut aauth_client,
        session: *mut aauth_store_session,
    ) -> Self {
        Self {
            client,
            session,
            base_url: self.base_url.clone(),
            session_id: self.session_id,
        }
    }

    pub(crate) fn session_id(&self) -> u32 {
        self.session_id
    }

    pub(crate) fn base_url(&self) -> &str {
        &self.base_url
    }

    pub(crate) fn update_revision(&self) -> Result<u32, AppleStoreError> {
        self.update_revision_since(1)
            .map(|info| info.server_revision)
    }

    pub(crate) fn update_revision_since(
        &self,
        since_revision: u32,
    ) -> Result<DaapUpdateInfo, AppleStoreError> {
        let rev = since_revision.max(1);
        let url = format!(
            "{}/update?session-id={}&revision-number={rev}",
            self.base_url, self.session_id
        );
        let body = self.request("GET", &url, None, "DAAP update")?;
        parse_update_response(&body)
    }

    pub(crate) fn database_id(&self, revision: u32) -> Result<u32, AppleStoreError> {
        self.database_id_for_delta(revision, 0)
    }

    pub(crate) fn database_id_for_delta(
        &self,
        revision: u32,
        delta: u32,
    ) -> Result<u32, AppleStoreError> {
        let url = format!(
            "{}/databases?session-id={}&revision-number={revision}&delta={delta}",
            self.base_url, self.session_id
        );
        let body = self.request("GET", &url, None, "DAAP databases")?;
        dmap::parse_u32_recursive(&body, *b"miid").ok_or_else(|| {
            AppleStoreError::Store("DAAP databases response missing database id (miid)".into())
        })
    }

    pub(crate) fn get(&self, url: &str, label: &str) -> Result<Vec<u8>, AppleStoreError> {
        self.request("GET", url, None, label)
    }

    pub(crate) fn post_empty(&self, url: &str, label: &str) -> Result<Vec<u8>, AppleStoreError> {
        self.request("POST", url, None, label)
    }

    pub(crate) fn post_dmap(
        &self,
        url: &str,
        dmap_body: &[u8],
        label: &str,
    ) -> Result<Vec<u8>, AppleStoreError> {
        self.request("POST", url, Some(dmap_body), label)
    }

    pub(crate) fn post_dmap_raw(
        &self,
        url: &str,
        dmap_body: &[u8],
    ) -> Result<(u16, Vec<u8>), AppleStoreError> {
        let mut headers: Vec<(&str, &str)> = DAAP_HEADERS.to_vec();
        headers.push(("Content-Type", "application/x-dmap-tagged"));
        store_request_raw(self.client, self.session, url, "POST", &headers, dmap_body)
    }

    fn request(
        &self,
        method: &str,
        url: &str,
        dmap_body: Option<&[u8]>,
        label: &str,
    ) -> Result<Vec<u8>, AppleStoreError> {
        let mut headers: Vec<(&str, &str)> = DAAP_HEADERS.to_vec();
        if dmap_body.is_some() {
            headers.push(("Content-Type", "application/x-dmap-tagged"));
        }
        let (status, body) = store_request_raw(
            self.client,
            self.session,
            url,
            method,
            &headers,
            dmap_body.unwrap_or(&[]),
        )?;
        if !(200..300).contains(&status) {
            return Err(AppleStoreError::Store(format!(
                "{label} returned HTTP {status}{}",
                dmap::format_body_snippet(&body)
            )));
        }
        Ok(body)
    }
}

impl Drop for DaapSession {
    fn drop(&mut self) {
        let url = format!("{}/logout?session-id={}", self.base_url, self.session_id);
        let _ = store_request_raw(self.client, self.session, &url, "GET", &DAAP_HEADERS, &[]);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn atom(code: &[u8; 4], payload: &[u8]) -> Vec<u8> {
        let mut out = Vec::with_capacity(8 + payload.len());
        dmap::push_atom(&mut out, code, payload);
        out
    }

    #[test]
    fn parses_daap_update_response_with_reset_sync_and_reconnect_interval() {
        let mut inner = Vec::new();
        inner.extend_from_slice(&atom(b"mstt", &200u32.to_be_bytes()));
        inner.extend_from_slice(&atom(b"musr", &4242u32.to_be_bytes()));
        inner.extend_from_slice(&atom(b"ajRS", &[1u8]));
        inner.extend_from_slice(&atom(b"aeRC", &300u32.to_be_bytes()));
        let mupd = atom(b"mupd", &inner);

        let info = parse_update_response(&mupd).expect("parsed mupd");
        assert_eq!(info.server_revision, 4242);
        assert!(info.reset_sync_required);
        assert_eq!(info.reconnect_interval, 300);
    }

    #[test]
    fn daap_headers_match_android_mlcore_defaults() {
        let has = |k: &str, v: &str| DAAP_HEADERS.iter().any(|&(hk, hv)| hk == k && hv == v);
        assert!(has("Client-DAAP-Version", "3.9"));
        assert!(has("Client-Cloud-DAAP-Version", "1.6/UnknownAndroid"));
        assert!(has("Client-Cloud-DAAP-Request-Reason", "1"));
        assert!(has("X-DAAP-Supported-Features", "1643"));
        assert!(has("X-Apple-Private-Listening", "false"));
        assert!(has("Accept-Language", "en-us"));
        assert!(has("Connection", "keep-alive"));
    }
}
