use amuseic_core::artwork::{ArtworkFormat, format_artwork_url};
use amuseic_core::is_restricted_storefront;
use amuseic_core::models::AccountSummary;
use base64::Engine;
use reqwest::{Client, StatusCode};
use serde::{Deserialize, Serialize};
use serde_json::Value;
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};
use thiserror::Error;
use tokio::sync::RwLock;

pub const DEFAULT_API_BASE: &str = "https://amp-api.music.apple.com/v1";
pub const DEFAULT_ITUNES_BUY_BASE: &str = "https://buy.itunes.apple.com";
pub const DEFAULT_PLAY_BASE: &str = "https://play.itunes.apple.com/WebObjects/MZPlay.woa/wa";
pub const SUBSCRIPTION_CACHE_TTL: Duration = Duration::from_secs(15 * 60);

pub const REFLECTOR_DOMAINS: &[&str] = &[
    "music.apple.com",
    "podcasts.apple.com",
    "tv.apple.com",
    "apps.apple.com",
];

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum StorageKey {
    DefaultCid,
    TvCid,
    RestrictionsEnabled,
    StorefrontCountryCode,
    UserToken,
}

impl StorageKey {
    pub const ALL: [StorageKey; 5] = [
        Self::DefaultCid,
        Self::TvCid,
        Self::RestrictionsEnabled,
        Self::StorefrontCountryCode,
        Self::UserToken,
    ];

    pub fn as_str(self) -> &'static str {
        match self {
            Self::DefaultCid => "pldfltcid",
            Self::TvCid => "pltvcid",
            Self::RestrictionsEnabled => "itre",
            Self::StorefrontCountryCode => "itua",
            Self::UserToken => "media-user-token",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Serialize, Deserialize)]
#[repr(i32)]
pub enum AuthorizationStatus {
    Unavailable = -1,
    NotDetermined = 0,
    Denied = 1,
    Restricted = 2,
    Authorized = 3,
}

impl AuthorizationStatus {
    pub fn is_authorized(self) -> bool {
        matches!(self, Self::Restricted | Self::Authorized)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ReflectAction {
    SignIn,
    SignOut,
    Refresh,
}

impl ReflectAction {
    pub fn path(self) -> &'static str {
        match self {
            Self::SignIn => "/auth/v2/web",
            Self::SignOut => "/auth/v2/web/logout",
            Self::Refresh => "/auth/v2/web/refresh",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq, Serialize, Deserialize)]
pub struct HashAuthPayload {
    #[serde(default)]
    pub itre: Option<String>,
    #[serde(rename = "musicUserToken")]
    pub music_user_token: String,
    #[serde(default)]
    pub cid: Option<String>,
}

#[derive(Debug, Error)]
pub enum StoreKitError {
    #[error("not authorized (status {0:?})")]
    NotAuthorized(AuthorizationStatus),
    #[error("HTTP request failed: {0}")]
    Http(String),
    #[error("JSON parse error: {0}")]
    Json(#[from] serde_json::Error),
    #[error("renewMusicToken returned 401; user token revoked")]
    TokenRevokedOn401,
    #[error("account endpoint returned status {0}")]
    AccountError(u16),
    #[error("invalid user token or hash payload: {0}")]
    InvalidToken(String),
}

impl From<reqwest::Error> for StoreKitError {
    fn from(err: reqwest::Error) -> Self {
        let url = err.url().map(ToString::to_string);
        StoreKitError::Http(amuseic_api::client::http_error_detail(&err, url.as_deref()))
    }
}

/// Read a JSON body, keeping the request URL in the error message: `reqwest`
/// decode failures carry no URL and hide their cause behind `source()`.
async fn decode_json(resp: reqwest::Response) -> Result<Value, StoreKitError> {
    let url = resp.url().to_string();
    resp.json()
        .await
        .map_err(|e| StoreKitError::Http(amuseic_api::client::http_error_detail(&e, Some(&url))))
}

pub trait CredentialStore: Send + Sync {
    fn get(&self, key: StorageKey) -> Option<String>;
    fn set(&self, key: StorageKey, value: &str);
    fn remove(&self, key: StorageKey);
}

#[derive(Debug, Default)]
pub struct InMemoryCredentialStore {
    inner: Mutex<HashMap<StorageKey, String>>,
}

impl InMemoryCredentialStore {
    pub fn new() -> Self {
        Self::default()
    }
}

impl CredentialStore for InMemoryCredentialStore {
    fn get(&self, key: StorageKey) -> Option<String> {
        self.inner.lock().ok()?.get(&key).cloned()
    }

    fn set(&self, key: StorageKey, value: &str) {
        if let Ok(mut g) = self.inner.lock() {
            g.insert(key, value.to_owned());
        }
    }

    fn remove(&self, key: StorageKey) {
        if let Ok(mut g) = self.inner.lock() {
            g.remove(&key);
        }
    }
}

trait KeychainBackend: Send + Sync {
    fn get_password(&self, service: &str, key: &str) -> Result<Option<String>, ()>;
    fn set_password(&self, service: &str, key: &str, value: &str) -> Result<(), ()>;
    fn delete_credential(&self, service: &str, key: &str) -> Result<(), ()>;
}

struct SystemKeychainBackend;

impl KeychainBackend for SystemKeychainBackend {
    fn get_password(&self, service: &str, key: &str) -> Result<Option<String>, ()> {
        let entry = keyring::Entry::new(service, key).map_err(|_| ())?;
        match entry.get_password() {
            Ok(v) if !v.is_empty() => Ok(Some(v)),
            Ok(_) => Ok(None),
            Err(keyring::Error::NoEntry) => Ok(None),
            Err(_) => Err(()),
        }
    }

    fn set_password(&self, service: &str, key: &str, value: &str) -> Result<(), ()> {
        let entry = keyring::Entry::new(service, key).map_err(|_| ())?;
        entry.set_password(value).map_err(|_| ())
    }

    fn delete_credential(&self, service: &str, key: &str) -> Result<(), ()> {
        let entry = keyring::Entry::new(service, key).map_err(|_| ())?;
        match entry.delete_credential() {
            Ok(()) | Err(keyring::Error::NoEntry) => Ok(()),
            Err(_) => Err(()),
        }
    }
}

pub struct KeychainWithFallbackStore {
    service: String,
    fallback_path: PathBuf,
    io_lock: Mutex<()>,
    keychain_enabled: Option<bool>,
    keychain: Arc<dyn KeychainBackend>,
}

impl Default for KeychainWithFallbackStore {
    fn default() -> Self {
        Self::new("com.amuseic.app")
    }
}

impl KeychainWithFallbackStore {
    fn use_keychain(&self) -> bool {
        if let Some(enabled) = self.keychain_enabled {
            return enabled;
        }
        if std::env::var_os("AMUSEIC_NO_KEYCHAIN").is_some()
            || std::env::args().any(|a| a.starts_with("--grab=") || a == "--no-keychain")
        {
            return false;
        }
        if std::env::var_os("AMUSEIC_USE_KEYCHAIN").is_some() {
            return true;
        }
        // Unbundled ad-hoc macOS debug builds change CDHash each rebuild and prompt Keychain;
        // only query it from release builds, `.app` bundles, or explicit opt-in.
        !crate::offline::is_unbundled_macos_debug_build()
    }

    fn default_config_dir() -> PathBuf {
        #[cfg(target_os = "windows")]
        {
            if let Some(appdata) = std::env::var_os("APPDATA") {
                if !appdata.is_empty() {
                    return PathBuf::from(appdata).join("amuseic");
                }
            }
            if let Some(profile) = std::env::var_os("USERPROFILE") {
                if !profile.is_empty() {
                    return PathBuf::from(profile).join(".config").join("amuseic");
                }
            }
        }
        #[cfg(not(any(target_os = "macos", target_os = "windows")))]
        {
            if let Some(xdg) = std::env::var_os("XDG_CONFIG_HOME")
                && !xdg.is_empty()
            {
                return PathBuf::from(xdg).join("amuseic");
            }
        }
        let home = std::env::var_os("HOME")
            .map(PathBuf::from)
            .unwrap_or_else(|| PathBuf::from("."));
        home.join(".config").join("amuseic")
    }

    pub fn new(service: impl Into<String>) -> Self {
        Self {
            service: service.into(),
            fallback_path: Self::default_config_dir().join("credentials.enc"),
            io_lock: Mutex::new(()),
            keychain_enabled: None,
            keychain: Arc::new(SystemKeychainBackend),
        }
    }

    fn derive_aead_key(&self, salt: &[u8]) -> [u8; 32] {
        let user = std::env::var("USER")
            .or_else(|_| std::env::var("USERNAME"))
            .unwrap_or_else(|_| "amuseic".into());
        let mut ctx = ring::digest::Context::new(&ring::digest::SHA256);
        ctx.update(self.service.as_bytes());
        ctx.update(b":");
        ctx.update(user.as_bytes());
        ctx.update(b":amuseic-storekit-v2:");
        ctx.update(salt);
        let d = ctx.finish();
        let mut key = [0u8; 32];
        key.copy_from_slice(d.as_ref());
        key
    }

    fn seal_map(&self, map: &HashMap<String, String>) -> Option<Vec<u8>> {
        use ring::aead::{AES_256_GCM, Aad, LessSafeKey, Nonce, UnboundKey};
        use ring::rand::{SecureRandom, SystemRandom};

        let json = serde_json::to_vec(map).ok()?;
        let rng = SystemRandom::new();
        let mut salt = [0u8; 16];
        let mut nonce_bytes = [0u8; 12];
        rng.fill(&mut salt).ok()?;
        rng.fill(&mut nonce_bytes).ok()?;

        let raw_key = self.derive_aead_key(&salt);
        let unbound = UnboundKey::new(&AES_256_GCM, &raw_key).ok()?;
        let key = LessSafeKey::new(unbound);
        let nonce = Nonce::assume_unique_for_key(nonce_bytes);

        let mut in_out = json;
        key.seal_in_place_append_tag(nonce, Aad::from(b"AMS2"), &mut in_out)
            .ok()?;

        let mut out = Vec::with_capacity(4 + 16 + 12 + in_out.len());
        out.extend_from_slice(b"AMS2");
        out.extend_from_slice(&salt);
        out.extend_from_slice(&nonce_bytes);
        out.extend_from_slice(&in_out);
        Some(out)
    }

    fn unseal_map_checked(&self, bytes: &[u8]) -> Option<HashMap<String, String>> {
        use ring::aead::{AES_256_GCM, Aad, LessSafeKey, Nonce, UnboundKey};

        if bytes.len() < 32 || &bytes[..4] != b"AMS2" {
            return None;
        }
        let salt = &bytes[4..20];
        let mut nonce_bytes = [0u8; 12];
        nonce_bytes.copy_from_slice(&bytes[20..32]);

        let raw_key = self.derive_aead_key(salt);
        let unbound = UnboundKey::new(&AES_256_GCM, &raw_key).ok()?;
        let key = LessSafeKey::new(unbound);
        let nonce = Nonce::assume_unique_for_key(nonce_bytes);

        let mut buf = bytes[32..].to_vec();
        let plain = key.open_in_place(nonce, Aad::from(b"AMS2"), &mut buf).ok()?;
        serde_json::from_slice(plain).ok()
    }

    #[cfg(test)]
    fn unseal_map(&self, bytes: &[u8]) -> HashMap<String, String> {
        self.unseal_map_checked(bytes).unwrap_or_default()
    }

    /// Reads the fallback file. Returns `Err(())` if a non-empty file exists on disk
    /// but could not be decrypted/parsed, so incidental writes do not clobber it.
    fn read_fallback_checked(&self) -> Result<HashMap<String, String>, ()> {
        let bytes = match std::fs::read(&self.fallback_path) {
            Ok(b) if !b.is_empty() => b,
            Ok(_) => return Ok(HashMap::new()),
            Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(HashMap::new()),
            Err(_) => return Err(()),
        };
        self.unseal_map_checked(&bytes).ok_or(())
    }

    fn read_fallback(&self) -> HashMap<String, String> {
        self.read_fallback_checked().unwrap_or_default()
    }

    fn write_fallback(&self, map: &HashMap<String, String>) {
        static TMP_SEQ: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
        if let Some(parent) = self.fallback_path.parent() {
            let _ = std::fs::create_dir_all(parent);
        }
        let Some(sealed) = self.seal_map(map) else {
            return;
        };
        let seq = TMP_SEQ.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
        let tmp_name = format!(
            ".{}.tmp.{}.{seq}",
            self.fallback_path
                .file_name()
                .and_then(|n| n.to_str())
                .unwrap_or("credentials.enc"),
            std::process::id()
        );
        let tmp_path = self.fallback_path.with_file_name(tmp_name);
        let write_ok = (|| -> std::io::Result<()> {
            use std::io::Write as _;
            let mut opts = std::fs::OpenOptions::new();
            opts.write(true).create(true).truncate(true);
            #[cfg(unix)]
            {
                use std::os::unix::fs::OpenOptionsExt;
                opts.mode(0o600);
            }
            let mut file = opts.open(&tmp_path)?;
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                let _ = file.set_permissions(std::fs::Permissions::from_mode(0o600));
            }
            file.write_all(&sealed)?;
            file.sync_all()?;
            Ok(())
        })();
        if write_ok.is_err() {
            let _ = std::fs::remove_file(&tmp_path);
            return;
        }
        if std::fs::rename(&tmp_path, &self.fallback_path).is_err() {
            #[cfg(windows)]
            {
                let _ = std::fs::remove_file(&self.fallback_path);
                if std::fs::rename(&tmp_path, &self.fallback_path).is_ok() {
                    return;
                }
            }
            let _ = std::fs::remove_file(&tmp_path);
        }
    }
}

impl CredentialStore for KeychainWithFallbackStore {
    fn get(&self, key: StorageKey) -> Option<String> {
        if self.use_keychain()
            && let Ok(Some(val)) = self.keychain.get_password(&self.service, key.as_str())
            && !val.is_empty()
        {
            return Some(val);
        }
        if let Ok(_guard) = self.io_lock.lock()
            && let Some(val) = self
                .read_fallback()
                .get(key.as_str())
                .filter(|v| !v.is_empty())
                .cloned()
        {
            return Some(val);
        }
        None
    }

    fn set(&self, key: StorageKey, value: &str) {
        if self.use_keychain()
            && self
                .keychain
                .set_password(&self.service, key.as_str(), value)
                .is_ok()
        {
            return;
        }
        if let Ok(_guard) = self.io_lock.lock() {
            let mut map = match self.read_fallback_checked() {
                Ok(m) => m,
                Err(()) if key == StorageKey::UserToken && !value.trim().is_empty() => {
                    // Explicit fresh login: safe to replace an unreadable fallback file.
                    HashMap::new()
                }
                Err(()) => {
                    // Avoid clobbering an unreadable fallback file with incidental keys.
                    return;
                }
            };
            map.insert(key.as_str().to_owned(), value.to_owned());
            self.write_fallback(&map);
        }
    }

    fn remove(&self, key: StorageKey) {
        if self.use_keychain() {
            let _ = self.keychain.delete_credential(&self.service, key.as_str());
        }
        if let Ok(_guard) = self.io_lock.lock() {
            if let Ok(mut map) = self.read_fallback_checked()
                && map.remove(key.as_str()).is_some()
            {
                self.write_fallback(&map);
            } else if key == StorageKey::UserToken {
                // Explicit sign-out should clear an unreadable fallback file.
                let _ = std::fs::remove_file(&self.fallback_path);
            }
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct ReflectOutcome {
    pub domain: String,
    pub url: String,
    pub status: Option<u16>,
    pub ok: bool,
}

#[derive(Clone)]
pub struct Reflector {
    http: Client,
    domain_urls: Vec<(String, String)>,
}

impl Reflector {
    pub fn new(http: Client) -> Self {
        let domain_urls = REFLECTOR_DOMAINS
            .iter()
            .map(|&d| (d.to_owned(), format!("https://auth.{d}")))
            .collect();
        Self { http, domain_urls }
    }

    pub fn with_domain_bases(http: Client, domain_urls: Vec<(String, String)>) -> Self {
        Self { http, domain_urls }
    }

    pub async fn send_requests(
        &self,
        action: ReflectAction,
        developer_token: &str,
        _user_token: Option<&str>,
    ) -> Vec<ReflectOutcome> {
        let path = action.path();
        let futs = self.domain_urls.iter().map(|(domain, base)| {
            let domain = domain.clone();
            let url = format!("{}{}", base.trim_end_matches('/'), path);
            let req = self
                .http
                .post(&url)
                .header("Authorization", format!("Bearer {developer_token}"))
                .header("Origin", "https://music.apple.com")
                .header("Referer", "https://music.apple.com/");
            async move {
                match req.send().await {
                    Ok(resp) => {
                        let code = resp.status().as_u16();
                        ReflectOutcome {
                            domain,
                            url,
                            status: Some(code),
                            ok: resp.status().is_success(),
                        }
                    }
                    Err(_) => ReflectOutcome {
                        domain,
                        url,
                        status: None,
                        ok: false,
                    },
                }
            }
        });
        futures::future::join_all(futs).await
    }
}

#[derive(Debug, Clone)]
struct SubscriptionCacheEntry {
    active: bool,
    cached_at: Instant,
}

#[derive(Debug, Clone)]
pub struct StoreKitEndpoints {
    pub api_base: String,
    pub itunes_buy_base: String,
    pub play_base: String,
}

impl Default for StoreKitEndpoints {
    fn default() -> Self {
        Self {
            api_base: DEFAULT_API_BASE.to_owned(),
            itunes_buy_base: DEFAULT_ITUNES_BUY_BASE.to_owned(),
            play_base: DEFAULT_PLAY_BASE.to_owned(),
        }
    }
}

#[derive(Debug, Default)]
struct StoreKitState {
    user_token: Option<String>,
    storefront_country_code: Option<String>,
    restricted_enabled: Option<bool>,
    default_cid: Option<String>,
    tv_cid: Option<String>,
    authorization_status: Option<AuthorizationStatus>,
    is_u13: bool,
    parental_controls_enabled: bool,
    needs_gdpr: bool,
    subscription_cache: Option<SubscriptionCacheEntry>,
    account_summary: Option<AccountSummary>,
}

pub struct StoreKit {
    http: Client,
    store: Arc<dyn CredentialStore>,
    reflector: Reflector,
    endpoints: StoreKitEndpoints,
    developer_token: RwLock<String>,
    state: RwLock<StoreKitState>,
}

impl StoreKit {
    pub fn new(developer_token: impl Into<String>, store: Arc<dyn CredentialStore>) -> Self {
        let http = Client::builder()
            .cookie_store(true)
            .user_agent("Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15")
            .timeout(Duration::from_secs(20))
            .build()
            .expect("reqwest client must build");
        Self::with_dependencies(
            developer_token,
            store,
            Reflector::new(http.clone()),
            http,
            StoreKitEndpoints::default(),
        )
    }

    pub fn with_dependencies(
        developer_token: impl Into<String>,
        store: Arc<dyn CredentialStore>,
        reflector: Reflector,
        http: Client,
        endpoints: StoreKitEndpoints,
    ) -> Self {
        let sk = Self {
            http,
            store,
            reflector,
            endpoints,
            developer_token: RwLock::new(developer_token.into()),
            state: RwLock::new(StoreKitState::default()),
        };
        sk.hydrate_from_store_sync();
        sk
    }

    fn hydrate_from_store_sync(&self) {
        let user_token = self
            .store
            .get(StorageKey::UserToken)
            .filter(|t| is_valid_user_token(t));
        let itua = self
            .store
            .get(StorageKey::StorefrontCountryCode)
            .map(|s| s.to_ascii_lowercase());
        let itre = self.store.get(StorageKey::RestrictionsEnabled);
        let default_cid = self.store.get(StorageKey::DefaultCid);
        let tv_cid = self.store.get(StorageKey::TvCid);

        let restricted_enabled = match itre.as_deref() {
            Some("0") => Some(false),
            Some(_) => Some(true),
            None => itua
                .as_deref()
                .filter(|sf| is_restricted_storefront(sf))
                .map(|_| true),
        };

        let status = if user_token.is_some() {
            if restricted_enabled == Some(true) {
                AuthorizationStatus::Restricted
            } else {
                AuthorizationStatus::Authorized
            }
        } else {
            AuthorizationStatus::NotDetermined
        };

        if let Ok(mut st) = self.state.try_write() {
            st.user_token = user_token;
            st.storefront_country_code = itua;
            st.restricted_enabled = restricted_enabled;
            st.default_cid = default_cid;
            st.tv_cid = tv_cid;
            st.authorization_status = Some(status);
        }
    }

    /// Reads the credentials hydrated from disk without waiting on the async state lock.
    pub fn cached_session(&self) -> (Option<String>, AuthorizationStatus, Option<String>) {
        match self.state.try_read() {
            Ok(st) => (
                st.user_token.clone(),
                st.authorization_status
                    .unwrap_or(AuthorizationStatus::NotDetermined),
                st.storefront_country_code.clone(),
            ),
            Err(_) => (None, AuthorizationStatus::NotDetermined, None),
        }
    }

    /// Opaque per-account key for on-disk caches. Never exposes the raw token.
    pub fn cached_account_key(&self) -> String {
        let (token, status, _) = self.cached_session();
        match token.filter(|t| !t.trim().is_empty() && status.is_authorized()) {
            Some(tok) => account_key_for_token(&tok),
            None => "signed-out".to_owned(),
        }
    }

    pub async fn set_developer_token(&self, token: impl Into<String>) {
        *self.developer_token.write().await = token.into();
    }

    pub async fn developer_token(&self) -> String {
        self.developer_token.read().await.clone()
    }

    pub async fn user_token(&self) -> Option<String> {
        self.state.read().await.user_token.clone()
    }

    pub async fn authorization_status(&self) -> AuthorizationStatus {
        self.state
            .read()
            .await
            .authorization_status
            .unwrap_or(AuthorizationStatus::NotDetermined)
    }

    pub async fn storefront_country_code(&self) -> String {
        self.state
            .read()
            .await
            .storefront_country_code
            .clone()
            .unwrap_or_else(|| amuseic_core::DEFAULT_STOREFRONT.to_owned())
    }

    pub async fn set_storefront_country_code(&self, sf: &str) {
        let lower = sf.trim().to_ascii_lowercase();
        if lower.is_empty() {
            return;
        }
        let mut st = self.state.write().await;
        if st.user_token.is_some() {
            self.store.set(StorageKey::StorefrontCountryCode, &lower);
        }
        st.storefront_country_code = Some(lower);
    }

    pub async fn is_restricted_enabled(&self) -> bool {
        let st = self.state.read().await;
        if let Some(flag) = st.restricted_enabled {
            return flag;
        }
        if let Some(ref sf) = st.storefront_country_code {
            return is_restricted_storefront(sf);
        }
        false
    }

    pub async fn account_summary(&self) -> Option<AccountSummary> {
        self.state.read().await.account_summary.clone()
    }

    pub async fn authorize_url(&self) -> String {
        let dev_token = self.developer_token().await;
        let third_party = serde_json::json!({
            "thirdPartyIconURL": "",
            "thirdPartyName": "amuseic",
            "thirdPartyParameters": {},
            "thirdPartyToken": dev_token,
        });
        let a =
            base64::engine::general_purpose::STANDARD.encode(third_party.to_string().as_bytes());
        let mut ser = url::form_urlencoded::Serializer::new(String::new());
        ser.append_pair("app", "music");
        ser.append_pair("p", "subscribe");
        ser.append_pair("a", &a);
        ser.append_pair("referrer", "https://music.apple.com/");
        format!("https://authorize.music.apple.com/woa?{}", ser.finish())
    }

    pub async fn process_location_hash(
        &self,
        hash: &str,
    ) -> Result<HashAuthPayload, StoreKitError> {
        let payload = parse_location_hash(hash)?;
        let restricted = payload.itre.as_deref() == Some("1");
        self.apply_credentials(
            &payload.music_user_token,
            Some(restricted),
            payload.cid.as_deref(),
            None,
        )
        .await?;
        Ok(payload)
    }

    pub async fn apply_credentials(
        &self,
        user_token: &str,
        restricted: Option<bool>,
        cid: Option<&str>,
        storefront: Option<&str>,
    ) -> Result<AuthorizationStatus, StoreKitError> {
        let trimmed = user_token.trim();
        if !is_valid_user_token(trimmed) {
            return Err(StoreKitError::InvalidToken(
                "empty or invalid media-user-token".into(),
            ));
        }

        self.store.set(StorageKey::UserToken, trimmed);
        if let Some(c) = cid.filter(|c| !c.is_empty()) {
            self.store.set(StorageKey::DefaultCid, c);
        }
        if let Some(sf) = storefront.filter(|s| !s.trim().is_empty()) {
            self.store.set(
                StorageKey::StorefrontCountryCode,
                &sf.trim().to_ascii_lowercase(),
            );
        }

        let effective_restricted = match restricted {
            Some(r) => {
                self.store
                    .set(StorageKey::RestrictionsEnabled, if r { "1" } else { "0" });
                r
            }
            None => {
                if let Some(stored) = self.store.get(StorageKey::RestrictionsEnabled) {
                    stored != "0"
                } else {
                    let sf_check = storefront
                        .map(|s| s.to_ascii_lowercase())
                        .or_else(|| self.store.get(StorageKey::StorefrontCountryCode));
                    sf_check.as_deref().is_some_and(is_restricted_storefront)
                }
            }
        };

        let status = if effective_restricted {
            AuthorizationStatus::Restricted
        } else {
            AuthorizationStatus::Authorized
        };

        {
            let mut st = self.state.write().await;
            st.user_token = Some(trimmed.to_owned());
            st.restricted_enabled = Some(effective_restricted);
            if let Some(c) = cid.filter(|c| !c.is_empty()) {
                st.default_cid = Some(c.to_owned());
            }
            if let Some(sf) = storefront.filter(|s| !s.trim().is_empty()) {
                st.storefront_country_code = Some(sf.trim().to_ascii_lowercase());
            }
            st.authorization_status = Some(status);
            st.subscription_cache = None;
        }

        let dev = self.developer_token().await;
        if !dev.is_empty() {
            let _ = self
                .reflector
                .send_requests(ReflectAction::SignIn, &dev, Some(trimmed))
                .await;
        }

        Ok(status)
    }

    pub async fn cached_subscription_active(&self) -> Option<bool> {
        let st = self.state.read().await;
        let entry = st.subscription_cache.as_ref()?;
        if entry.cached_at.elapsed() < SUBSCRIPTION_CACHE_TTL {
            Some(entry.active)
        } else {
            None
        }
    }

    pub async fn has_music_subscription(&self) -> Result<bool, StoreKitError> {
        if !self.authorization_status().await.is_authorized() {
            return Ok(false);
        }
        if let Some(active) = self.cached_subscription_active().await {
            return Ok(active);
        }
        let summary = self.me().await?;
        Ok(summary.subscription_active)
    }

    pub async fn me(&self) -> Result<AccountSummary, StoreKitError> {
        let status = self.authorization_status().await;
        if status <= AuthorizationStatus::Denied {
            return Err(StoreKitError::NotAuthorized(status));
        }

        let dev = self.developer_token().await;
        if dev.trim().is_empty() {
            return Err(StoreKitError::Http(
                "developer token unavailable".to_owned(),
            ));
        }
        let ut = self
            .user_token()
            .await
            .ok_or(StoreKitError::NotAuthorized(status))?;

        let account_url = format!(
            "{}/me/account?meta=subscription&challenge%5BsubscriptionCapabilities%5D=voice%2Cpremium",
            self.endpoints.api_base.trim_end_matches('/')
        );
        let resp = self
            .http
            .get(&account_url)
            .header("Authorization", format!("Bearer {dev}"))
            .header("Media-User-Token", &ut)
            .header("Origin", "https://music.apple.com")
            .header("Referer", "https://music.apple.com/")
            .send()
            .await?;

        let code = resp.status();
        if !code.is_success() {
            // Do not wipe stored credentials on a single /me/account failure
            // (including 401, which can happen when the developer token is stale
            // or during transient Apple API errors).
            return Err(StoreKitError::AccountError(code.as_u16()));
        }

        let body: Value = decode_json(resp).await?;
        let storefront = body
            .pointer("/meta/subscription/storefront")
            .and_then(Value::as_str)
            .unwrap_or("us")
            .to_ascii_lowercase();
        let subscription_active = body
            .pointer("/meta/subscription/active")
            .and_then(Value::as_bool)
            .unwrap_or(false);
        let subscriber_type = body
            .pointer("/meta/subscription/subscriberType")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned();
        let mut display_name = body
            .pointer("/data/0/attributes/name")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned();
        let mut handle = body
            .pointer("/data/0/attributes/handle")
            .and_then(Value::as_str)
            .unwrap_or("")
            .to_owned();
        let mut avatar_url = String::new();

        self.set_storefront_country_code(&storefront).await;

        let social_url = format!(
            "{}/me/social/profile?art%5Burl%5D=f&format%5Bresources%5D=map&include=social-profile&platform=web",
            self.endpoints.api_base.trim_end_matches('/')
        );
        if let Ok(social_resp) = self
            .http
            .get(&social_url)
            .header("Authorization", format!("Bearer {dev}"))
            .header("Media-User-Token", &ut)
            .header("Origin", "https://music.apple.com")
            .header("Referer", "https://music.apple.com/")
            .send()
            .await
            && social_resp.status().is_success()
            && let Ok(social) = social_resp.json::<Value>().await
        {
            let profile_attrs = social
                .pointer("/resources/personal-social-profiles/me/attributes")
                .or_else(|| {
                    social
                        .pointer("/resources/personal-social-profiles")
                        .and_then(Value::as_object)
                        .and_then(|m| m.values().next())
                        .and_then(|v| v.get("attributes"))
                })
                .or_else(|| {
                    social
                        .pointer("/resources/social-profiles")
                        .and_then(Value::as_object)
                        .and_then(|m| m.values().next())
                        .and_then(|v| v.get("attributes"))
                });
            if let Some(attrs) = profile_attrs {
                if let Some(n) = attrs
                    .get("name")
                    .and_then(Value::as_str)
                    .filter(|s| !s.is_empty())
                {
                    display_name = n.to_owned();
                }
                if let Some(h) = attrs
                    .get("handle")
                    .and_then(Value::as_str)
                    .filter(|s| !s.is_empty())
                {
                    handle = h.to_owned();
                }
                if let Some(art) = attrs.pointer("/artwork/url").and_then(Value::as_str) {
                    avatar_url = format_artwork_url(
                        art,
                        120,
                        120,
                        Some("bb"),
                        None,
                        ArtworkFormat::Jpeg,
                        1.0,
                    );
                }
            }
        }

        let mut is_u13 = false;
        let mut parental_controls_enabled = false;
        let mut needs_gdpr = false;

        let info_url = format!(
            "{}/account/web/info",
            self.endpoints.itunes_buy_base.trim_end_matches('/')
        );
        if let Ok(info_resp) = self
            .http
            .get(&info_url)
            .header("Authorization", format!("Bearer {dev}"))
            .header("Media-User-Token", &ut)
            .header("Origin", "https://music.apple.com")
            .header("Referer", "https://music.apple.com/")
            .send()
            .await
            && info_resp.status().is_success()
            && let Ok(mut info) = info_resp.json::<Value>().await
        {
            let empty_priv = info
                .get("privacyAcknowledgement")
                .and_then(Value::as_object)
                .is_some_and(|m| m.is_empty());
            if empty_priv {
                let refresh_url = format!(
                    "{}/account/web/infoRefresh",
                    self.endpoints.itunes_buy_base.trim_end_matches('/')
                );
                match self
                    .http
                    .get(&refresh_url)
                    .header("Authorization", format!("Bearer {dev}"))
                    .header("Media-User-Token", &ut)
                    .header("Origin", "https://music.apple.com")
                    .header("Referer", "https://music.apple.com/")
                    .send()
                    .await
                {
                    Ok(ref_resp) if ref_resp.status().is_success() => {
                        if let Ok(cids) = ref_resp.json::<Value>().await {
                            self.apply_cids(&cids).await;
                        }
                    }
                    _ => {}
                }
                if let Ok(info2_resp) = self
                    .http
                    .get(&info_url)
                    .header("Authorization", format!("Bearer {dev}"))
                    .header("Media-User-Token", &ut)
                    .header("Origin", "https://music.apple.com")
                    .header("Referer", "https://music.apple.com/")
                    .send()
                    .await
                    && let Ok(info2) = info2_resp.json::<Value>().await
                {
                    info = info2;
                }
            }

            is_u13 = info.get("isU13").and_then(Value::as_bool).unwrap_or(false);
            parental_controls_enabled = info
                .pointer("/parentalControlsData/musicParentalControlsEnabled")
                .and_then(Value::as_bool)
                .unwrap_or(false);
            let gdpr_ver = info
                .pointer("/privacyAcknowledgement/com.apple.onboarding.musicappweb")
                .and_then(Value::as_i64)
                .unwrap_or(0);
            needs_gdpr = gdpr_ver < 1;
        }

        let summary = AccountSummary {
            storefront: storefront.clone(),
            subscription_active,
            subscriber_type: subscriber_type.clone(),
            is_u13,
            parental_controls_enabled,
            needs_gdpr,
            display_name,
            handle,
            avatar_url,
        };

        {
            let mut st = self.state.write().await;
            st.is_u13 = is_u13;
            st.parental_controls_enabled = parental_controls_enabled;
            st.needs_gdpr = needs_gdpr;
            if parental_controls_enabled {
                st.restricted_enabled = Some(true);
                st.authorization_status = Some(AuthorizationStatus::Restricted);
                self.store.set(StorageKey::RestrictionsEnabled, "1");
            }
            st.subscription_cache = Some(SubscriptionCacheEntry {
                active: subscription_active,
                cached_at: Instant::now(),
            });
            st.account_summary = Some(summary.clone());
        }

        Ok(summary)
    }

    async fn apply_cids(&self, cids: &Value) {
        let Some(obj) = cids.as_object() else {
            return;
        };
        let mut st = self.state.write().await;
        if let Some(v) = obj.get("pldfltcid").and_then(Value::as_str) {
            self.store.set(StorageKey::DefaultCid, v);
            st.default_cid = Some(v.to_owned());
        }
        if let Some(v) = obj.get("pltvcid").and_then(Value::as_str) {
            self.store.set(StorageKey::TvCid, v);
            st.tv_cid = Some(v.to_owned());
        }
    }

    pub async fn renew_user_token(&self) -> Result<String, StoreKitError> {
        let ut = self.user_token().await.ok_or(StoreKitError::NotAuthorized(
            AuthorizationStatus::NotDetermined,
        ))?;
        let dev = self.developer_token().await;
        if dev.trim().is_empty() {
            return Err(StoreKitError::Http(
                "developer token unavailable".to_owned(),
            ));
        }
        let url = format!(
            "{}/renewMusicToken",
            self.endpoints.play_base.trim_end_matches('/')
        );

        let resp = self
            .http
            .post(&url)
            .header("Authorization", format!("Bearer {dev}"))
            .header("Accept", "application/json")
            .header("Content-Type", "application/json")
            .header("X-Apple-Music-User-Token", &ut)
            .send()
            .await?;

        if resp.status() == StatusCode::UNAUTHORIZED {
            self.revoke_user_token().await;
            return Err(StoreKitError::TokenRevokedOn401);
        }
        if !resp.status().is_success() {
            return Err(StoreKitError::AccountError(resp.status().as_u16()));
        }

        let body: Value = decode_json(resp).await?;
        let new_token = body
            .get("music-token")
            .and_then(Value::as_str)
            .filter(|s| is_valid_user_token(s))
            .unwrap_or(&ut)
            .to_owned();

        if new_token != ut {
            self.store.set(StorageKey::UserToken, &new_token);
            self.state.write().await.user_token = Some(new_token.clone());
            let _ = self
                .reflector
                .send_requests(ReflectAction::Refresh, &dev, Some(&new_token))
                .await;
        }

        Ok(new_token)
    }

    pub async fn revoke_user_token(&self) {
        let dev = self.developer_token().await;
        let ut = self.user_token().await;

        if let Some(ref tok) = ut {
            let logout_url = format!(
                "{}/account/web/logout",
                self.endpoints.itunes_buy_base.trim_end_matches('/')
            );
            let _ = self
                .http
                .post(&logout_url)
                .header("Authorization", format!("Bearer {dev}"))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .header("Media-User-Token", tok.as_str())
                .send()
                .await;
        }

        if !dev.is_empty() {
            let _ = self
                .reflector
                .send_requests(ReflectAction::SignOut, &dev, ut.as_deref())
                .await;
        }

        self.reset_state().await;
    }

    pub async fn refresh_reflection_if_needed(
        &self,
        has_mut_refresh_cookie: bool,
    ) -> Vec<ReflectOutcome> {
        if has_mut_refresh_cookie {
            return Vec::new();
        }
        let Some(ut) = self.user_token().await else {
            return Vec::new();
        };
        let dev = self.developer_token().await;
        if dev.is_empty() {
            return Vec::new();
        }
        self.reflector
            .send_requests(ReflectAction::Refresh, &dev, Some(&ut))
            .await
    }

    pub async fn request_storefront_country_code(&self) -> Result<String, StoreKitError> {
        let status = self.authorization_status().await;
        if status <= AuthorizationStatus::Denied {
            return Err(StoreKitError::NotAuthorized(status));
        }
        let dev = self.developer_token().await;
        if dev.trim().is_empty() {
            return Err(StoreKitError::Http(
                "developer token unavailable".to_owned(),
            ));
        }
        let ut = self
            .user_token()
            .await
            .ok_or(StoreKitError::NotAuthorized(status))?;
        let url = format!(
            "{}/me/storefront",
            self.endpoints.api_base.trim_end_matches('/')
        );
        let resp = self
            .http
            .get(&url)
            .header("Authorization", format!("Bearer {dev}"))
            .header("Media-User-Token", &ut)
            .header("Origin", "https://music.apple.com")
            .header("Referer", "https://music.apple.com/")
            .send()
            .await?;
        if !resp.status().is_success() {
            return Err(StoreKitError::AccountError(resp.status().as_u16()));
        }
        let body: Value = decode_json(resp).await?;
        let sf = body
            .pointer("/data/0/id")
            .and_then(Value::as_str)
            .unwrap_or("us")
            .to_ascii_lowercase();
        self.set_storefront_country_code(&sf).await;
        Ok(sf)
    }

    pub async fn reset_state(&self) {
        for key in StorageKey::ALL {
            self.store.remove(key);
        }
        let mut st = self.state.write().await;
        st.user_token = None;
        st.storefront_country_code = None;
        st.restricted_enabled = None;
        st.default_cid = None;
        st.tv_cid = None;
        st.authorization_status = Some(AuthorizationStatus::NotDetermined);
        st.is_u13 = false;
        st.parental_controls_enabled = false;
        st.needs_gdpr = false;
        st.subscription_cache = None;
        st.account_summary = None;
    }
}

pub fn is_valid_user_token(token: &str) -> bool {
    !token.trim().is_empty()
}

fn account_key_for_token(token: &str) -> String {
    let digest = ring::digest::digest(&ring::digest::SHA256, token.as_bytes());
    let mut key = String::with_capacity(digest.as_ref().len() * 2);
    for byte in digest.as_ref() {
        use std::fmt::Write;
        let _ = write!(key, "{byte:02x}");
    }
    key
}

pub fn parse_location_hash(hash: &str) -> Result<HashAuthPayload, StoreKitError> {
    let trimmed = hash.trim();
    let Some(b64) = trimmed.strip_prefix('#') else {
        return Err(StoreKitError::InvalidToken("missing leading '#'".into()));
    };
    if b64.len() < 200 {
        return Err(StoreKitError::InvalidToken(
            "hash payload shorter than 200 chars".into(),
        ));
    }
    let body = b64.trim_end_matches('=');
    let eq_count = b64.len() - body.len();
    if eq_count > 2
        || !body
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'+' || b == b'/')
    {
        return Err(StoreKitError::InvalidToken(
            "invalid base64 hash characters".into(),
        ));
    }

    let decoded = base64::engine::general_purpose::STANDARD
        .decode(b64)
        .map_err(|e| StoreKitError::InvalidToken(format!("base64 decode failed: {e}")))?;
    let payload: HashAuthPayload = serde_json::from_slice(&decoded)
        .map_err(|e| StoreKitError::InvalidToken(format!("JSON decode failed: {e}")))?;
    if !is_valid_user_token(&payload.music_user_token) {
        return Err(StoreKitError::InvalidToken("empty musicUserToken".into()));
    }
    Ok(payload)
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;
    use std::sync::atomic::{AtomicUsize, Ordering};
    use tokio::io::{AsyncReadExt, AsyncWriteExt};
    use tokio::net::TcpListener;

    async fn spawn_http_mock<F>(handler: F) -> String
    where
        F: Fn(&str, &str) -> (u16, String) + Send + Sync + 'static,
    {
        let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let handler = Arc::new(handler);

        tokio::spawn(async move {
            loop {
                let Ok((mut stream, _)) = listener.accept().await else {
                    break;
                };
                let handler = Arc::clone(&handler);
                tokio::spawn(async move {
                    let mut buf = [0u8; 4096];
                    let n = stream.read(&mut buf).await.unwrap_or(0);
                    let req = String::from_utf8_lossy(&buf[..n]);
                    let first = req.lines().next().unwrap_or("");
                    let mut parts = first.split_whitespace();
                    let method = parts.next().unwrap_or("GET");
                    let path = parts.next().unwrap_or("/");
                    let (status, body) = handler(method, path);
                    let resp = format!(
                        "HTTP/1.1 {status} OK\r\nContent-Type: application/json\r\nContent-Length: {}\r\nConnection: close\r\n\r\n{}",
                        body.len(),
                        body
                    );
                    let _ = stream.write_all(resp.as_bytes()).await;
                });
            }
        });

        format!("http://{addr}")
    }

    #[test]
    fn validates_location_hash_regex_and_decodes_json() {
        assert!(parse_location_hash("#short").is_err());
        assert!(parse_location_hash("nohash").is_err());

        let payload_json = json!({
            "itre": "1",
            "musicUserToken": "A".repeat(180),
            "cid": "cid-123"
        })
        .to_string();
        let b64 = base64::engine::general_purpose::STANDARD.encode(payload_json.as_bytes());
        assert!(b64.len() >= 200);
        let parsed = parse_location_hash(&format!("#{b64}")).unwrap();
        assert_eq!(parsed.itre.as_deref(), Some("1"));
        assert_eq!(parsed.cid.as_deref(), Some("cid-123"));
        assert_eq!(parsed.music_user_token.len(), 180);
    }

    #[tokio::test]
    async fn restricted_storefront_defaults_when_itre_unset() {
        let store = Arc::new(InMemoryCredentialStore::new());
        let sk = StoreKit::new("dev-jwt", Arc::clone(&store) as Arc<dyn CredentialStore>);

        let status_id = sk
            .apply_credentials("user-token-id", None, None, Some("id"))
            .await
            .unwrap();
        assert_eq!(status_id, AuthorizationStatus::Restricted);
        assert!(sk.is_restricted_enabled().await);

        let store2 = Arc::new(InMemoryCredentialStore::new());
        let sk_us = StoreKit::new("dev-jwt", store2);
        let status_us = sk_us
            .apply_credentials("user-token-us", None, None, Some("us"))
            .await
            .unwrap();
        assert_eq!(status_us, AuthorizationStatus::Authorized);
        assert!(!sk_us.is_restricted_enabled().await);
    }

    #[tokio::test]
    async fn reflector_fans_out_concurrently_across_all_4_domains() {
        let hits = Arc::new(AtomicUsize::new(0));
        let hits_clone = Arc::clone(&hits);
        let base_ok = spawn_http_mock(move |method, path| {
            if method == "POST" && path == "/auth/v2/web" {
                hits_clone.fetch_add(1, Ordering::SeqCst);
                return (200, "{}".into());
            }
            (404, "{}".into())
        })
        .await;

        let reflector = Reflector::with_domain_bases(
            Client::new(),
            vec![
                ("music.apple.com".into(), base_ok.clone()),
                ("podcasts.apple.com".into(), base_ok.clone()),
                ("tv.apple.com".into(), base_ok.clone()),
                ("apps.apple.com".into(), "http://127.0.0.1:1".into()),
            ],
        );

        let outcomes = reflector
            .send_requests(ReflectAction::SignIn, "dev", Some("user"))
            .await;
        assert_eq!(outcomes.len(), 4);
        assert_eq!(hits.load(Ordering::SeqCst), 3);
        assert_eq!(outcomes.iter().filter(|o| o.ok).count(), 3);
        assert!(!outcomes[3].ok);
    }

    #[tokio::test]
    async fn renew_music_token_401_immediately_revokes_and_clears_storage() {
        let logout_hits = Arc::new(AtomicUsize::new(0));
        let logout_clone = Arc::clone(&logout_hits);

        let base = spawn_http_mock(move |method, path| {
            if method == "POST" && path == "/renewMusicToken" {
                return (401, "{}".into());
            }
            if method == "POST" && path == "/account/web/logout" {
                logout_clone.fetch_add(1, Ordering::SeqCst);
                return (200, "{}".into());
            }
            (200, "{}".into())
        })
        .await;

        let store = Arc::new(InMemoryCredentialStore::new());
        let http = Client::new();
        let reflector = Reflector::with_domain_bases(
            http.clone(),
            vec![("music.apple.com".into(), base.clone())],
        );
        let endpoints = StoreKitEndpoints {
            api_base: base.clone(),
            itunes_buy_base: base.clone(),
            play_base: base,
        };
        let sk = StoreKit::with_dependencies(
            "dev-jwt",
            Arc::clone(&store) as Arc<dyn CredentialStore>,
            reflector,
            http,
            endpoints,
        );

        sk.apply_credentials("valid-tok", Some(false), Some("cid-1"), Some("us"))
            .await
            .unwrap();
        assert_eq!(
            sk.authorization_status().await,
            AuthorizationStatus::Authorized
        );

        let err = sk.renew_user_token().await.unwrap_err();
        assert!(matches!(err, StoreKitError::TokenRevokedOn401));
        assert_eq!(
            sk.authorization_status().await,
            AuthorizationStatus::NotDetermined
        );
        assert!(sk.user_token().await.is_none());
        assert!(store.get(StorageKey::UserToken).is_none());
        assert!(store.get(StorageKey::DefaultCid).is_none());
        assert_eq!(logout_hits.load(Ordering::SeqCst), 1);
    }

    #[tokio::test]
    async fn empty_developer_token_does_not_revoke_session_on_me_or_renew() {
        let store = Arc::new(InMemoryCredentialStore::new());
        let http = Client::new();
        let reflector = Reflector::with_domain_bases(http.clone(), vec![]);
        let endpoints = StoreKitEndpoints {
            api_base: "http://127.0.0.1:1".into(),
            itunes_buy_base: "http://127.0.0.1:1".into(),
            play_base: "http://127.0.0.1:1".into(),
        };
        let sk = StoreKit::with_dependencies(
            "",
            Arc::clone(&store) as Arc<dyn CredentialStore>,
            reflector,
            http,
            endpoints,
        );

        sk.apply_credentials("valid-tok", Some(false), Some("cid-1"), Some("us"))
            .await
            .unwrap();

        let me_err = sk.me().await.unwrap_err();
        assert!(matches!(me_err, StoreKitError::Http(_)));

        let renew_err = sk.renew_user_token().await.unwrap_err();
        assert!(matches!(renew_err, StoreKitError::Http(_)));

        assert_eq!(
            sk.authorization_status().await,
            AuthorizationStatus::Authorized
        );
        assert_eq!(sk.user_token().await.as_deref(), Some("valid-tok"));
        assert_eq!(store.get(StorageKey::UserToken).as_deref(), Some("valid-tok"));
    }

    #[tokio::test]
    async fn me_hydrates_account_and_caches_subscription_for_15_minutes() {
        let me_calls = Arc::new(AtomicUsize::new(0));
        let me_calls_clone = Arc::clone(&me_calls);

        let base = spawn_http_mock(move |method, path| {
            if method == "GET" && path.starts_with("/me/account") {
                me_calls_clone.fetch_add(1, Ordering::SeqCst);
                return (
                    200,
                    json!({
                        "meta": {
                            "subscription": {
                                "active": true,
                                "storefront": "id",
                                "subscriberType": "individual"
                            }
                        }
                    })
                    .to_string(),
                );
            }
            if method == "GET" && path.starts_with("/me/social/profile") {
                return (
                    200,
                    json!({
                        "resources": {
                            "personal-social-profiles": {
                                "me": {
                                    "attributes": {
                                        "name": "Amuseic Listener",
                                        "handle": "exampleuser",
                                        "artwork": {
                                            "url": "https://is1-ssl.mzstatic.com/image/thumb/vJ-FAXn5A8y33QNcOF80wg/{w}x{h}{c}.{f}"
                                        }
                                    }
                                }
                            }
                        }
                    })
                    .to_string(),
                );
            }
            if method == "GET" && path == "/account/web/info" {
                return (
                    200,
                    json!({
                        "isU13": false,
                        "parentalControlsData": { "musicParentalControlsEnabled": false },
                        "privacyAcknowledgement": { "com.apple.onboarding.musicappweb": 1 }
                    })
                    .to_string(),
                );
            }
            (200, "{}".into())
        })
        .await;

        let store = Arc::new(InMemoryCredentialStore::new());
        let http = Client::new();
        let reflector = Reflector::with_domain_bases(http.clone(), Vec::new());
        let endpoints = StoreKitEndpoints {
            api_base: base.clone(),
            itunes_buy_base: base.clone(),
            play_base: base,
        };
        let sk = StoreKit::with_dependencies(
            "dev-jwt",
            Arc::clone(&store) as Arc<dyn CredentialStore>,
            reflector,
            http,
            endpoints,
        );
        sk.apply_credentials("tok-123", Some(false), None, Some("us"))
            .await
            .unwrap();

        assert!(sk.has_music_subscription().await.unwrap());
        assert!(sk.has_music_subscription().await.unwrap());
        assert_eq!(me_calls.load(Ordering::SeqCst), 1);
        assert_eq!(sk.storefront_country_code().await, "id");
        let summary = sk.account_summary().await.expect("account summary cached");
        assert_eq!(summary.display_name, "Amuseic Listener");
        assert_eq!(summary.handle, "exampleuser");
        assert!(summary.avatar_url.contains("120x120bb"));
    }

    #[tokio::test]
    async fn me_does_not_wipe_credentials_on_http_403() {
        let base = spawn_http_mock(|_, _| (403, "{}".to_string())).await;
        let store = Arc::new(InMemoryCredentialStore::new());
        let http = Client::new();
        let reflector = Reflector::with_domain_bases(http.clone(), Vec::new());
        let endpoints = StoreKitEndpoints {
            api_base: base.clone(),
            itunes_buy_base: base.clone(),
            play_base: base,
        };
        let sk = StoreKit::with_dependencies(
            "dev-jwt",
            Arc::clone(&store) as Arc<dyn CredentialStore>,
            reflector,
            http,
            endpoints,
        );
        sk.apply_credentials("tok-403", Some(false), None, Some("us"))
            .await
            .unwrap();

        let err = sk.me().await.unwrap_err();
        assert!(matches!(err, StoreKitError::AccountError(403)));
        assert_eq!(sk.user_token().await.as_deref(), Some("tok-403"));
        assert!(sk.authorization_status().await.is_authorized());
    }

    #[test]
    fn keychain_fallback_does_not_use_static_xor_obfuscation() {
        let store = KeychainWithFallbackStore::new("com.amuseic.test.f008");
        let mut map = HashMap::new();
        map.insert("media-user-token".to_owned(), "tok-secret-123".to_owned());

        let s1 = store.seal_map(&map).expect("seal_map");
        let s2 = store.seal_map(&map).expect("seal_map");
        assert!(
            !s1.starts_with(b"AMS1"),
            "seal_map must not use static-key AMS1 XOR obfuscation"
        );
        assert_ne!(s1, s2, "seal_map must use a random nonce per write");

        let mut tampered = s1.clone();
        let last = tampered.len() - 1;
        tampered[last] ^= 0x01;
        assert!(
            store.unseal_map(&tampered).is_empty(),
            "unseal_map must reject tampered ciphertext"
        );
    }

    #[test]
    fn keychain_with_fallback_reads_keychain_first_and_skips_fallback_write() {
        use std::sync::Mutex as StdMutex;
        struct MockKeychain {
            entries: StdMutex<HashMap<String, String>>,
        }
        impl KeychainBackend for MockKeychain {
            fn get_password(&self, _service: &str, key: &str) -> Result<Option<String>, ()> {
                Ok(self.entries.lock().unwrap().get(key).cloned())
            }
            fn set_password(&self, _service: &str, key: &str, value: &str) -> Result<(), ()> {
                self.entries
                    .lock()
                    .unwrap()
                    .insert(key.to_owned(), value.to_owned());
                Ok(())
            }
            fn delete_credential(&self, _service: &str, key: &str) -> Result<(), ()> {
                self.entries.lock().unwrap().remove(key);
                Ok(())
            }
        }

        let tmp_dir = std::env::temp_dir().join(format!(
            "amuseic_f008_{}",
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        let fallback_path = tmp_dir.join("credentials.enc");
        let mock = Arc::new(MockKeychain {
            entries: StdMutex::new(HashMap::new()),
        });
        let store = KeychainWithFallbackStore {
            service: "com.amuseic.test.f008".into(),
            fallback_path: fallback_path.clone(),
            io_lock: Mutex::new(()),
            keychain_enabled: Some(true),
            keychain: mock.clone(),
        };

        store.set(StorageKey::UserToken, "kc-token");
        assert!(
            !fallback_path.exists(),
            "credentials.enc must not be written when Keychain succeeds"
        );

        let mut stale = HashMap::new();
        stale.insert(
            "media-user-token".to_owned(),
            "stale-fallback-token".to_owned(),
        );
        store.write_fallback(&stale);
        assert_eq!(
            store.get(StorageKey::UserToken).as_deref(),
            Some("kc-token")
        );

        let _ = std::fs::remove_dir_all(tmp_dir);
    }

    #[test]
    fn legacy_ams1_credentials_enc_is_discarded_cleanly_without_panic() {
        let tmp_dir = std::env::temp_dir().join(format!(
            "amuseic_f008_ams1_{}",
            std::time::SystemTime::now()
                .duration_since(std::time::UNIX_EPOCH)
                .unwrap()
                .as_nanos()
        ));
        std::fs::create_dir_all(&tmp_dir).unwrap();
        let fallback_path = tmp_dir.join("credentials.enc");
        std::fs::write(&fallback_path, b"AMS1legacy-obfuscated-payload").unwrap();

        let store = KeychainWithFallbackStore {
            service: "com.amuseic.test.f008.ams1".into(),
            fallback_path: fallback_path.clone(),
            io_lock: Mutex::new(()),
            keychain_enabled: Some(false),
            keychain: Arc::new(SystemKeychainBackend),
        };

        assert_eq!(store.get(StorageKey::UserToken), None);

        store.set(StorageKey::UserToken, "fresh-tok");
        let bytes = std::fs::read(&fallback_path).unwrap();
        assert!(bytes.starts_with(b"AMS2"));
        assert_eq!(
            store.get(StorageKey::UserToken).as_deref(),
            Some("fresh-tok")
        );

        let _ = std::fs::remove_dir_all(tmp_dir);
    }

    #[tokio::test]
    async fn reflector_send_requests_runs_concurrently() {
        use tokio::io::{AsyncReadExt, AsyncWriteExt};
        use tokio::net::TcpListener;
        use tokio::sync::Barrier;

        let barrier = Arc::new(Barrier::new(2));
        let mut bases = Vec::new();
        for domain in ["music", "podcasts"] {
            let listener = TcpListener::bind("127.0.0.1:0").await.unwrap();
            let addr = listener.local_addr().unwrap();
            let b = barrier.clone();
            tokio::spawn(async move {
                if let Ok((mut sock, _)) = listener.accept().await {
                    let mut buf = [0u8; 1024];
                    let _ = sock.read(&mut buf).await;
                    let _ =
                        tokio::time::timeout(std::time::Duration::from_millis(250), b.wait()).await;
                    let _ = sock
                        .write_all(
                            b"HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}",
                        )
                        .await;
                }
            });
            bases.push((domain.to_owned(), format!("http://{addr}")));
        }

        let reflector = Reflector::with_domain_bases(Client::new(), bases);
        let outcomes = tokio::time::timeout(
            std::time::Duration::from_millis(200),
            reflector.send_requests(ReflectAction::SignIn, "dev-jwt", None),
        )
        .await
        .expect(
            "Reflector::send_requests must run concurrently (timed out waiting for serial barrier)",
        );
        assert_eq!(outcomes.len(), 2);
        assert!(outcomes.iter().all(|o| o.ok));
    }

    #[test]
    fn account_key_is_stable_and_does_not_reveal_the_token() {
        let first = account_key_for_token("tok-account-one");
        assert_eq!(first, account_key_for_token("tok-account-one"));
        assert_ne!(first, account_key_for_token("tok-account-two"));
        assert_eq!(first.len(), 64);
        assert!(!first.contains("tok-account-one"));
    }

    #[test]
    fn cached_account_key_is_signed_out_without_credentials() {
        let store = Arc::new(InMemoryCredentialStore::new());
        let sk = StoreKit::new("dev-jwt", store as Arc<dyn CredentialStore>);
        assert_eq!(sk.cached_account_key(), "signed-out");
    }
}
