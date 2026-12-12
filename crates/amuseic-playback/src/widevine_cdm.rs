use crate::traits::PlaybackError;
use base64::Engine as _;
use base64::engine::general_purpose::STANDARD as B64;
use reqwest::Client;
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::HashMap;
use std::io::Cursor;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};
use widevine::{Cdm, Device, KeyType, LicenseType, Pssh, ServiceCertificate};

pub const DEFAULT_WIDEVINE_CERT_URL: &str =
    "https://play.itunes.apple.com/WebObjects/MZPlay.woa/wa/widevineCert";
const BUNDLED_DEFAULT_WVD_B64: &str = include_str!("../../../assets/key/aosp");

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct WvdDeviceInfo {
    pub security_level: u8,
    pub model_name: String,
    pub company_name: String,
    pub device_name: String,
    pub source_label: String,
}

#[derive(Default)]
struct CdmState {
    cdm: Option<Arc<Cdm>>,
    info: Option<WvdDeviceInfo>,
    cert_cache: HashMap<String, Vec<u8>>,
}

#[derive(Default)]
pub struct WidevineCdmManager {
    state: Mutex<CdmState>,
}

impl WidevineCdmManager {
    pub fn new() -> Self {
        Self::default()
    }

    pub fn is_loaded(&self) -> bool {
        self.state.lock().map(|g| g.cdm.is_some()).unwrap_or(false)
    }

    pub fn device_info(&self) -> Option<WvdDeviceInfo> {
        self.state.lock().ok().and_then(|g| g.info.clone())
    }

    pub fn clear(&self) {
        if let Ok(mut g) = self.state.lock() {
            g.cdm = None;
            g.info = None;
        }
    }

    pub fn auto_load_default(&self) -> Option<WvdDeviceInfo> {
        if std::env::var("AMUSEIC_NO_CDM").is_ok_and(|v| v == "1") {
            return None;
        }
        if let Ok(p) = std::env::var("AMUSEIC_WVD_PATH") {
            let trimmed = p.trim();
            if !trimmed.is_empty()
                && let Ok(info) = self.load_wvd_file(Path::new(trimmed))
            {
                return Some(info);
            }
        }
        if let Some(cfg_path) = default_wvd_config_path()
            && cfg_path.is_file()
            && let Ok(info) = self.load_wvd_file(&cfg_path)
        {
            return Some(info);
        }
        if let Ok(info) = self
            .load_wvd_bytes_with_label(BUNDLED_DEFAULT_WVD_B64.as_bytes(), "bundled-default".into())
        {
            return Some(info);
        }
        None
    }

    pub fn load_wvd_file(&self, path: &Path) -> Result<WvdDeviceInfo, PlaybackError> {
        let bytes = std::fs::read(path)
            .map_err(|e| PlaybackError::Io(format!("read wvd {}: {e}", path.display())))?;
        self.load_wvd_bytes_with_label(bytes.as_slice(), path.display().to_string())
    }

    pub fn load_wvd_bytes(&self, bytes: &[u8]) -> Result<WvdDeviceInfo, PlaybackError> {
        self.load_wvd_bytes_with_label(bytes, "memory".into())
    }

    fn load_wvd_bytes_with_label(
        &self,
        bytes: &[u8],
        source_label: String,
    ) -> Result<WvdDeviceInfo, PlaybackError> {
        let decoded;
        let effective_bytes = if bytes.starts_with(b"WVD") {
            bytes
        } else if let Ok(text) = std::str::from_utf8(bytes) {
            if let Ok(raw) = B64.decode(text.trim()) {
                if raw.starts_with(b"WVD") {
                    decoded = raw;
                    decoded.as_slice()
                } else {
                    bytes
                }
            } else {
                bytes
            }
        } else {
            bytes
        };
        let device = Device::read_wvd(Cursor::new(effective_bytes))
            .map_err(|e| PlaybackError::DrmRequired(format!("invalid .wvd file: {e}")))?;
        let meta = device.metadata();
        let sec_level = match device.security_level() {
            widevine::device::SecurityLevel::L1 => 1,
            widevine::device::SecurityLevel::L2 => 2,
            widevine::device::SecurityLevel::L3 => 3,
        };
        let info = WvdDeviceInfo {
            security_level: sec_level,
            model_name: meta
                .client_info
                .get("model_name")
                .cloned()
                .unwrap_or_default(),
            company_name: meta
                .client_info
                .get("company_name")
                .cloned()
                .unwrap_or_default(),
            device_name: meta
                .client_info
                .get("device_name")
                .cloned()
                .unwrap_or_default(),
            source_label,
        };
        let cdm = Arc::new(Cdm::new(device));
        if let Ok(mut g) = self.state.lock() {
            g.cdm = Some(cdm);
            g.info = Some(info.clone());
        }
        Ok(info)
    }

    pub async fn acquire_content_keys(
        &self,
        http: &Client,
        pssh_candidates: &[Vec<u8>],
        key_uri: &str,
        key_server_url: &str,
        cert_url: Option<&str>,
        adam_id: Option<&str>,
        is_library: bool,
        bearer_token: Option<&str>,
        user_token: Option<&str>,
    ) -> Result<HashMap<[u8; 16], [u8; 16]>, PlaybackError> {
        let cdm = self
            .state
            .lock()
            .ok()
            .and_then(|g| g.cdm.clone())
            .ok_or_else(|| PlaybackError::DrmRequired("no Widevine .wvd CDM loaded".into()))?;

        let pssh = pssh_candidates
            .iter()
            .find_map(|raw| Pssh::from_bytes(raw).ok())
            .ok_or_else(|| {
                PlaybackError::DrmRequired("missing valid Widevine PSSH in stream".into())
            })?;

        let cert_endpoint = cert_url
            .filter(|s| !s.is_empty())
            .unwrap_or(DEFAULT_WIDEVINE_CERT_URL);
        let cert_bytes = self.fetch_service_cert(http, cert_endpoint).await?;

        let mut session = cdm.open();
        if let Ok(cert) = ServiceCertificate::try_from(cert_bytes.as_slice()) {
            session = session
                .set_service_certificate(cert)
                .map_err(|e| PlaybackError::DrmRequired(format!("Widevine cert error: {e}")))?;
        } else {
            let _ = ServiceCertificate::try_from(&cert_bytes);
        }

        let req = session
            .get_license_request(pssh, LicenseType::STREAMING)
            .map_err(|e| PlaybackError::DrmRequired(format!("Widevine challenge failed: {e}")))?;

        let challenge_bytes = req.challenge().map_err(|e| {
            PlaybackError::DrmRequired(format!("Widevine challenge encode failed: {e}"))
        })?;
        let challenge_b64 = B64.encode(challenge_bytes);
        let primary_adam = adam_id.unwrap_or("-1");
        let send_license = |id_val: &str, lib_flag: bool| {
            let body =
                build_apple_license_body(key_server_url, &challenge_b64, key_uri, id_val, lib_flag);
            let mut http_req = http
                .post(key_server_url)
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("Origin", "https://music.apple.com")
                .header("Referer", "https://music.apple.com/")
                .json(&body);

            if let Some(dev) = bearer_token.filter(|s| !s.is_empty()) {
                http_req = http_req.header("Authorization", format!("Bearer {dev}"));
            }
            if let Some(ut) = user_token.filter(|s| !s.is_empty()) {
                http_req = http_req
                    .header("X-Apple-Music-User-Token", ut)
                    .header("Media-User-Token", ut);
            }

            let id_owned = id_val.to_owned();
            async move {
                let resp = http_req.send().await.map_err(|e| {
                    PlaybackError::Io(format!("Widevine license request failed: {e}"))
                })?;
                let status_code = resp.status();
                let raw_body = resp.text().await.map_err(|e| {
                    PlaybackError::DrmRequired(format!("license read ({status_code}): {e}"))
                })?;
                let json: Value = serde_json::from_str(&raw_body).map_err(|e| {
                    let snip: String = raw_body.chars().take(180).collect();
                    PlaybackError::DrmRequired(format!(
                        "invalid license response ({status_code}): {e} | {snip}"
                    ))
                })?;
                extract_apple_license_b64(&json).map_err(|err| {
                    PlaybackError::DrmRequired(format!(
                        "Apple license rejected (HTTP {status_code}, adamId={id_owned}, isLibrary={lib_flag}): {err}"
                    ))
                })
            }
        };

        let license_b64 = match send_license(primary_adam, is_library).await {
            Ok(b64) => b64,
            Err(first_err) if is_library && first_err.to_string().contains("status=-1003") => {
                send_license(primary_adam, false).await.or(Err(first_err))?
            }
            Err(e) => return Err(e),
        };
        let license_bytes = B64
            .decode(license_b64.trim())
            .map_err(|e| PlaybackError::DrmRequired(format!("invalid license base64: {e}")))?;

        let key_set = req
            .get_keys(&license_bytes)
            .map_err(|e| PlaybackError::DrmRequired(format!("Widevine key decrypt failed: {e}")))?;

        let mut map = HashMap::new();
        for k in key_set.of_type(KeyType::CONTENT) {
            if let Ok(k16) = <[u8; 16]>::try_from(k.key.as_slice()) {
                map.insert(k.kid, k16);
            }
        }
        if map.is_empty() {
            return Err(PlaybackError::DrmRequired(
                "Widevine license contained zero content keys".into(),
            ));
        }
        Ok(map)
    }

    async fn fetch_service_cert(&self, http: &Client, url: &str) -> Result<Vec<u8>, PlaybackError> {
        if let Ok(g) = self.state.lock()
            && let Some(cached) = g.cert_cache.get(url)
        {
            return Ok(cached.clone());
        }
        let resp = http
            .get(url)
            .send()
            .await
            .map_err(|e| PlaybackError::Io(format!("GET {url}: {e}")))?;
        if !resp.status().is_success() {
            return Err(PlaybackError::DrmRequired(format!(
                "Widevine cert HTTP {}",
                resp.status()
            )));
        }
        let raw = resp
            .bytes()
            .await
            .map_err(|e| PlaybackError::Io(e.to_string()))?
            .to_vec();

        if let Ok(mut g) = self.state.lock() {
            g.cert_cache.insert(url.to_owned(), raw.clone());
        }
        Ok(raw)
    }
}

pub fn default_wvd_config_path() -> Option<PathBuf> {
    #[cfg(target_os = "windows")]
    {
        if let Some(appdata) = std::env::var_os("APPDATA").filter(|v| !v.is_empty()) {
            return Some(PathBuf::from(appdata).join("amuseic").join("device.wvd"));
        }
        if let Some(profile) = std::env::var_os("USERPROFILE").filter(|v| !v.is_empty()) {
            return Some(
                PathBuf::from(profile)
                    .join(".config")
                    .join("amuseic")
                    .join("device.wvd"),
            );
        }
    }
    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
    {
        if let Some(xdg) = std::env::var_os("XDG_CONFIG_HOME").filter(|v| !v.is_empty()) {
            return Some(PathBuf::from(xdg).join("amuseic").join("device.wvd"));
        }
    }
    std::env::var_os("HOME").map(|h| {
        PathBuf::from(h)
            .join(".config")
            .join("amuseic")
            .join("device.wvd")
    })
}

pub fn build_pssh_box_from_kid(kid: &[u8; 16]) -> Vec<u8> {
    let mut init_data = Vec::with_capacity(18);
    init_data.push(0x12);
    init_data.push(16);
    init_data.extend_from_slice(kid);

    let total_size = (52 + init_data.len()) as u32;
    let mut b = Vec::with_capacity(total_size as usize);
    b.extend_from_slice(&total_size.to_be_bytes());
    b.extend_from_slice(b"pssh");
    b.extend_from_slice(&0x0100_0000u32.to_be_bytes());
    b.extend_from_slice(&crate::cenc::WIDEVINE_SYSTEM_ID);
    b.extend_from_slice(&1u32.to_be_bytes());
    b.extend_from_slice(kid);
    b.extend_from_slice(&(init_data.len() as u32).to_be_bytes());
    b.extend_from_slice(&init_data);
    b
}

pub fn build_apple_license_body(
    key_server_url: &str,
    challenge_b64: &str,
    key_uri: &str,
    adam_id: &str,
    is_library: bool,
) -> Value {
    build_apple_license_body_for(
        "com.widevine.alpha",
        key_server_url,
        challenge_b64,
        key_uri,
        adam_id,
        is_library,
    )
}

pub fn build_apple_license_body_for(
    key_system: &str,
    key_server_url: &str,
    challenge_b64: &str,
    key_uri: &str,
    adam_id: &str,
    is_library: bool,
) -> Value {
    let key_server_path = key_server_url
        .split(['?', '#'])
        .next()
        .unwrap_or(key_server_url);
    if !key_server_path.contains("/radio/")
        && (key_server_path.ends_with("/v1/hls/streaming-key-delivery")
            || key_server_path.ends_with("/v1/hls/anonymous/streaming-key-delivery")
            || key_server_path.ends_with("/fpsRequest")
            || key_server_path.contains("/hls/"))
    {
        serde_json::json!({
            "streaming-request": {
                "version": 1,
                "streaming-keys": [{
                    "lease-action": "start",
                    "id": 1,
                    "challenge": challenge_b64,
                    "uri": key_uri,
                    "key-system": key_system
                }]
            }
        })
    } else if key_server_path.ends_with("/podcast/hls/license/streaming/start") {
        serde_json::json!({
            "version": 1,
            "license-requests": [{
                "id": 1,
                "adam-id": adam_id,
                "challenge": challenge_b64,
                "uri": key_uri,
                "key-system": key_system
            }]
        })
    } else {
        serde_json::json!({
            "adamId": adam_id,
            "isLibrary": is_library,
            "user-initiated": true,
            "challenge": challenge_b64,
            "uri": key_uri,
            "key-system": key_system
        })
    }
}

pub fn extract_apple_license_b64(json: &Value) -> Result<String, String> {
    let entry = json
        .pointer("/streaming-response/streaming-keys/0")
        .or_else(|| json.pointer("/license-responses/0"))
        .unwrap_or(json);

    if entry.get("customerMessage").and_then(Value::as_str)
        == Some("MZFinance.NoFairplayTokenFailureKey_message")
        || entry.get("errorMessageKey").and_then(Value::as_str)
            == Some("MZFinance.NoFairplayTokenFailureKey")
    {
        return Err("missing FairPlay token (MZFinance.NoFairplayTokenFailureKey)".into());
    }
    if entry.get("m-allowed").and_then(Value::as_bool) == Some(false) {
        return Err("store declined the request (m-allowed=false)".into());
    }

    let status = entry
        .get("status")
        .or_else(|| entry.get("errorCode"))
        .and_then(|v| {
            v.as_i64()
                .or_else(|| v.as_str().and_then(|s| s.trim().parse::<i64>().ok()))
        })
        .unwrap_or(0);
    if status != 0 {
        let msg = entry
            .get("message")
            .or_else(|| entry.get("customerMessage"))
            .or_else(|| entry.get("errorMessage"))
            .and_then(Value::as_str)
            .unwrap_or(match status {
                -1004 => "device limit reached",
                -1017 => "geo-blocked",
                -1021 => "subscription or entitlement invalid",
                _ => "license error",
            });
        return Err(format!("status={status}: {msg}"));
    }

    if let Some(failure_type) = entry.get("failureType").and_then(|v| match v {
        Value::String(s) if !s.trim().is_empty() && s.trim() != "0" => Some(s.trim().to_owned()),
        Value::Number(n) if n.as_i64() != Some(0) => Some(n.to_string()),
        _ => None,
    }) {
        let msg = entry
            .get("customerMessage")
            .or_else(|| entry.get("message"))
            .and_then(Value::as_str)
            .unwrap_or("store failure");
        return Err(format!("failureType={failure_type}: {msg}"));
    }

    entry
        .get("license")
        .or_else(|| entry.get("ckc"))
        .and_then(Value::as_str)
        .filter(|s| !s.is_empty())
        .map(ToOwned::to_owned)
        .ok_or_else(|| "missing license in response".into())
}

#[cfg(test)]
mod tests {
    use super::build_apple_license_body;

    #[test]
    fn radio_streaming_key_delivery_uses_webplayback_license_body() {
        let radio = build_apple_license_body(
            "https://linear.tv.apple.com/v1/radio/streaming-key-delivery",
            "CHALLENGE",
            "skd://key",
            "ra.978194965",
            false,
        );
        assert!(radio.get("streaming-request").is_none());
        assert_eq!(radio["adamId"], "ra.978194965");
        assert_eq!(radio["key-system"], "com.widevine.alpha");

        let hls = build_apple_license_body(
            "https://play.itunes.apple.com/WebObjects/MZPlay.woa/hls/streaming-key-delivery",
            "CHALLENGE",
            "skd://key",
            "123",
            false,
        );
        assert!(hls.get("streaming-request").is_some());
    }

    #[test]
    fn loads_bundled_default_wvd_key() {
        let mgr = super::WidevineCdmManager::new();
        let info = mgr
            .load_wvd_bytes(super::BUNDLED_DEFAULT_WVD_B64.as_bytes())
            .expect("bundled default key must parse as WVD");
        assert_eq!(info.security_level, 3);
        assert!(mgr.is_loaded());
    }
}
