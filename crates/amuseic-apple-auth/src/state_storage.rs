use base64::Engine as _;
use base64::engine::general_purpose::STANDARD as B64;
use ring::aead::{AES_256_GCM, Aad, LessSafeKey, Nonce, UnboundKey};
use ring::rand::{SecureRandom, SystemRandom};
use std::fs::{self, OpenOptions};
use std::io::Write as _;
use std::path::{Path, PathBuf};

const STATE_MAGIC: &[u8; 5] = b"AAST1";
const KEY_MODE_KEYCHAIN: u8 = 1;
const KEY_MODE_KEYFILE: u8 = 2;
const KEYRING_SERVICE: &str = "com.amuseic.app";
const KEYRING_ACCOUNT: &str = "amuseic-apple-store-state-key";
const KEYFILE_NAME: &str = ".apple_store_key";

fn use_os_keyring() -> bool {
    if std::env::var_os("AMUSEIC_NO_KEYCHAIN").is_some()
        || std::env::args().any(|a| a.starts_with("--grab=") || a == "--no-keychain")
    {
        return false;
    }
    if std::env::var_os("AMUSEIC_USE_KEYCHAIN").is_some() {
        return true;
    }
    #[cfg(target_os = "macos")]
    {
        let is_bundled = std::env::current_exe()
            .ok()
            .and_then(|p| p.to_str().map(|s| s.contains(".app/Contents/MacOS/")))
            .unwrap_or(false);
        if cfg!(debug_assertions) && !is_bundled {
            return false;
        }
    }
    true
}

/// Maps the signed app's session path to this process's own. A macOS build that stays out of
/// the Keychain cannot decrypt the signed app's session, so it uses an `amuseic-dev` sibling.
pub fn session_path_for(shared: PathBuf) -> PathBuf {
    if cfg!(target_os = "macos")
        && !use_os_keyring()
        && let (Some(dir), Some(name)) = (shared.parent(), shared.file_name())
    {
        return dir.with_file_name("amuseic-dev").join(name);
    }
    shared
}

fn keyfile_path(state_path: &Path) -> PathBuf {
    state_path.with_file_name(KEYFILE_NAME)
}

fn create_parent_dir_restricted(path: &Path) -> Result<(), String> {
    let Some(parent) = path.parent() else {
        return Ok(());
    };
    if parent.as_os_str().is_empty() || parent.exists() {
        return Ok(());
    }
    #[cfg(unix)]
    {
        use std::os::unix::fs::DirBuilderExt;
        fs::DirBuilder::new()
            .recursive(true)
            .mode(0o700)
            .create(parent)
            .map_err(|e| format!("create dir {}: {e}", parent.display()))?;
    }
    #[cfg(not(unix))]
    {
        fs::create_dir_all(parent).map_err(|e| format!("create dir {}: {e}", parent.display()))?;
    }
    Ok(())
}

fn write_restricted_atomic(path: &Path, data: &[u8]) -> Result<(), String> {
    static TMP_SEQ: std::sync::atomic::AtomicU64 = std::sync::atomic::AtomicU64::new(0);
    create_parent_dir_restricted(path)?;
    let seq = TMP_SEQ.fetch_add(1, std::sync::atomic::Ordering::Relaxed);
    let tmp_name = format!(
        ".{}.tmp.{}.{seq}",
        path.file_name()
            .and_then(|n| n.to_str())
            .unwrap_or("apple_store"),
        std::process::id()
    );
    let tmp_path = path.with_file_name(tmp_name);

    let mut opts = OpenOptions::new();
    opts.write(true).create(true).truncate(true);
    #[cfg(unix)]
    {
        use std::os::unix::fs::OpenOptionsExt;
        opts.mode(0o600);
    }

    let write_res = (|| -> Result<(), String> {
        let mut file = opts
            .open(&tmp_path)
            .map_err(|e| format!("open temp state {}: {e}", tmp_path.display()))?;
        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let _ = file.set_permissions(fs::Permissions::from_mode(0o600));
        }
        file.write_all(data)
            .map_err(|e| format!("write temp state {}: {e}", tmp_path.display()))?;
        file.sync_all()
            .map_err(|e| format!("sync temp state {}: {e}", tmp_path.display()))?;
        Ok(())
    })();

    if let Err(err) = write_res {
        let _ = fs::remove_file(&tmp_path);
        return Err(err);
    }

    if let Err(err) = fs::rename(&tmp_path, path) {
        let _ = fs::remove_file(&tmp_path);
        return Err(format!("rename state {}: {err}", path.display()));
    }
    Ok(())
}

fn decode_key_b64(encoded: &str) -> Option<[u8; 32]> {
    let decoded = B64.decode(encoded.trim()).ok()?;
    decoded.try_into().ok()
}

fn read_keychain_key() -> Option<[u8; 32]> {
    let entry = keyring::Entry::new(KEYRING_SERVICE, KEYRING_ACCOUNT).ok()?;
    let encoded = entry.get_password().ok()?;
    decode_key_b64(&encoded)
}

fn write_keychain_key(key: &[u8; 32]) -> bool {
    let Ok(entry) = keyring::Entry::new(KEYRING_SERVICE, KEYRING_ACCOUNT) else {
        return false;
    };
    entry.set_password(&B64.encode(key)).is_ok()
}

fn read_keyfile_key(state_path: &Path) -> Option<[u8; 32]> {
    let raw = fs::read_to_string(keyfile_path(state_path)).ok()?;
    decode_key_b64(&raw)
}

fn load_or_create_key(state_path: &Path, allow_keyring: bool) -> Result<([u8; 32], u8), String> {
    let try_kc = allow_keyring && use_os_keyring();
    if try_kc && let Some(key) = read_keychain_key() {
        return Ok((key, KEY_MODE_KEYCHAIN));
    }
    if let Some(key) = read_keyfile_key(state_path) {
        return Ok((key, KEY_MODE_KEYFILE));
    }

    let rng = SystemRandom::new();
    let mut key = [0u8; 32];
    rng.fill(&mut key)
        .map_err(|_| "failed to generate Apple Store state encryption key".to_owned())?;

    if try_kc && write_keychain_key(&key) {
        let _ = fs::remove_file(keyfile_path(state_path));
        return Ok((key, KEY_MODE_KEYCHAIN));
    }

    let encoded = B64.encode(key);
    write_restricted_atomic(&keyfile_path(state_path), encoded.as_bytes())?;
    Ok((key, KEY_MODE_KEYFILE))
}

fn load_key_for_mode(state_path: &Path, mode: u8, allow_keyring: bool) -> Result<[u8; 32], String> {
    match mode {
        KEY_MODE_KEYCHAIN => {
            if !allow_keyring || !use_os_keyring() {
                return Err("OS Keychain disabled for Apple Store state".into());
            }
            read_keychain_key().ok_or_else(|| "missing Apple Store state key in OS Keychain".into())
        }
        KEY_MODE_KEYFILE => {
            read_keyfile_key(state_path).ok_or_else(|| "missing Apple Store state keyfile".into())
        }
        _ => Err(format!("unsupported Apple Store state key mode {mode}")),
    }
}

fn build_aad(mode: u8) -> [u8; 6] {
    [
        STATE_MAGIC[0],
        STATE_MAGIC[1],
        STATE_MAGIC[2],
        STATE_MAGIC[3],
        STATE_MAGIC[4],
        mode,
    ]
}

fn write_state_with_keyring(
    state_path: &Path,
    plaintext: &[u8],
    allow_keyring: bool,
) -> Result<(), String> {
    let (raw_key, mode) = load_or_create_key(state_path, allow_keyring)?;
    let rng = SystemRandom::new();
    let mut nonce_bytes = [0u8; 12];
    rng.fill(&mut nonce_bytes)
        .map_err(|_| "failed to generate Apple Store state nonce".to_owned())?;

    let unbound = UnboundKey::new(&AES_256_GCM, &raw_key)
        .map_err(|_| "failed to initialize AES-256-GCM key".to_owned())?;
    let aead = LessSafeKey::new(unbound);
    let nonce = Nonce::assume_unique_for_key(nonce_bytes);
    let aad = build_aad(mode);

    let mut in_out = plaintext.to_vec();
    aead.seal_in_place_append_tag(nonce, Aad::from(&aad), &mut in_out)
        .map_err(|_| "failed to encrypt Apple Store state".to_owned())?;

    let mut out = Vec::with_capacity(STATE_MAGIC.len() + 1 + 12 + in_out.len());
    out.extend_from_slice(STATE_MAGIC);
    out.push(mode);
    out.extend_from_slice(&nonce_bytes);
    out.extend_from_slice(&in_out);
    write_restricted_atomic(state_path, &out)
}

fn read_state_with_keyring(
    state_path: &Path,
    allow_keyring: bool,
) -> Result<Option<Vec<u8>>, String> {
    let raw = match fs::read(state_path) {
        Ok(bytes) if !bytes.is_empty() => bytes,
        Ok(_) => return Ok(None),
        Err(e) if e.kind() == std::io::ErrorKind::NotFound => return Ok(None),
        Err(e) => return Err(format!("read state: {e}")),
    };

    if !raw.starts_with(STATE_MAGIC) {
        return Ok(Some(raw));
    }

    if raw.len() < STATE_MAGIC.len() + 1 + 12 + 16 {
        return Err("encrypted Apple Store state is truncated".into());
    }

    let mode = raw[STATE_MAGIC.len()];
    let mut nonce_bytes = [0u8; 12];
    nonce_bytes.copy_from_slice(&raw[STATE_MAGIC.len() + 1..STATE_MAGIC.len() + 13]);
    let raw_key = load_key_for_mode(state_path, mode, allow_keyring)?;

    let unbound = UnboundKey::new(&AES_256_GCM, &raw_key)
        .map_err(|_| "failed to initialize AES-256-GCM key".to_owned())?;
    let aead = LessSafeKey::new(unbound);
    let nonce = Nonce::assume_unique_for_key(nonce_bytes);
    let aad = build_aad(mode);

    let mut buf = raw[STATE_MAGIC.len() + 13..].to_vec();
    let plain = aead
        .open_in_place(nonce, Aad::from(&aad), &mut buf)
        .map_err(|_| "encrypted Apple Store state authentication failed".to_owned())?;
    Ok(Some(plain.to_vec()))
}

pub(crate) fn write_state(state_path: &Path, plaintext: &[u8]) -> Result<(), String> {
    write_state_with_keyring(state_path, plaintext, true)
}

pub(crate) fn read_state(state_path: &Path) -> Result<Option<Vec<u8>>, String> {
    read_state_with_keyring(state_path, true)
}

pub(crate) fn remove_state_files(state_path: &Path) -> Result<(), String> {
    if state_path.exists() {
        fs::remove_file(state_path).map_err(|e| format!("remove state: {e}"))?;
    }
    let kf = keyfile_path(state_path);
    if kf.exists() {
        let _ = fs::remove_file(kf);
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn temp_state_dir(tag: &str) -> PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap_or_default()
            .as_nanos();
        std::env::temp_dir().join(format!("amuseic_apple_store_sec_{tag}_{nanos}"))
    }

    #[test]
    fn encrypted_state_roundtrip_and_tamper_detection() {
        let dir = temp_state_dir("roundtrip");
        let path = dir.join("apple_store.json");
        let secret_blob = br#"{"passwordToken":"super-secret-token","dsPersonId":"123456"}"#;

        write_state_with_keyring(&path, secret_blob, false).expect("write encrypted state");

        let on_disk = fs::read(&path).expect("read raw file");
        assert!(on_disk.starts_with(STATE_MAGIC));
        assert!(
            !String::from_utf8_lossy(&on_disk).contains("super-secret-token"),
            "plaintext secret must not appear on disk"
        );

        #[cfg(unix)]
        {
            use std::os::unix::fs::PermissionsExt;
            let state_mode = fs::metadata(&path).unwrap().permissions().mode() & 0o777;
            let key_mode = fs::metadata(keyfile_path(&path))
                .unwrap()
                .permissions()
                .mode()
                & 0o777;
            assert_eq!(state_mode, 0o600);
            assert_eq!(key_mode, 0o600);
        }

        let loaded = read_state_with_keyring(&path, false)
            .expect("decrypt state")
            .expect("state exists");
        assert_eq!(loaded, secret_blob);

        let mut tampered = on_disk.clone();
        let last = tampered.len() - 1;
        tampered[last] ^= 0x01;
        fs::write(&path, &tampered).unwrap();
        assert!(
            read_state_with_keyring(&path, false).is_err(),
            "tampered ciphertext must be rejected"
        );

        let _ = fs::remove_dir_all(&dir);
    }

    #[cfg(target_os = "macos")]
    #[test]
    fn unbundled_debug_build_never_uses_the_signed_apps_keychain_session() {
        let dir = temp_state_dir("keychain_mode");
        fs::create_dir_all(&dir).unwrap();
        let path = dir.join("apple_store.json");
        let mut state = b"AAST1\x01".to_vec();
        state.extend_from_slice(&[0u8; 28]);
        fs::write(&path, state).unwrap();

        assert_eq!(
            read_state(&path).unwrap_err(),
            "OS Keychain disabled for Apple Store state"
        );
        assert_eq!(
            session_path_for(PathBuf::from("/home/.config/amuseic/apple_store.json")),
            PathBuf::from("/home/.config/amuseic-dev/apple_store.json")
        );

        let _ = fs::remove_dir_all(&dir);
    }

    #[test]
    fn legacy_plaintext_state_reads_for_migration_and_reencrypts() {
        let dir = temp_state_dir("legacy");
        fs::create_dir_all(&dir).unwrap();
        let path = dir.join("apple_store.json");
        let legacy = br#"{"legacy":"plaintext-session"}"#;
        fs::write(&path, legacy).unwrap();

        let loaded = read_state_with_keyring(&path, false)
            .expect("read legacy")
            .expect("legacy exists");
        assert_eq!(loaded, legacy);

        write_state_with_keyring(&path, &loaded, false).expect("migrate to encrypted");
        let on_disk = fs::read(&path).unwrap();
        assert!(on_disk.starts_with(STATE_MAGIC));
        assert!(!String::from_utf8_lossy(&on_disk).contains("plaintext-session"));

        let reloaded = read_state_with_keyring(&path, false)
            .expect("read migrated")
            .expect("migrated exists");
        assert_eq!(reloaded, legacy);

        let _ = fs::remove_dir_all(&dir);
    }
}
