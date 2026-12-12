use aes::Aes128;
use aes::cipher::{BlockEncrypt, KeyInit, generic_array::GenericArray};
use base64::Engine as _;
use base64::engine::general_purpose::STANDARD as B64;
use hmac::{Hmac, Mac};
use sha1::{Digest, Sha1};
use sha2::Sha256;
use std::collections::HashMap;
use std::time::{SystemTime, UNIX_EPOCH};

pub const TRACK_SYNC: u32 = 302;
pub const LEASE_SYNC: u32 = 308;

const HEADER: [u8; 4] = [4, 2, 0, 1];
const MAC_MASK: [u8; 20] = [
    0x29, 0x8b, 0x81, 0xfb, 0xf2, 0x21, 0x8c, 0xfd, 0xf4, 0xda, 0xfd, 0x4f, 0x09, 0x99, 0x0e, 0xa5,
    0xc6, 0x7a, 0x26, 0xc1,
];
const WRAPPING_KEY: [u8; 16] = [
    0x7a, 0x95, 0x7c, 0x7b, 0xca, 0x06, 0xe4, 0x62, 0x2d, 0x6c, 0xea, 0xaa, 0xc9, 0x39, 0xc6, 0x90,
];
const IV: [u8; 16] = [
    0x26, 0xec, 0x5a, 0xf1, 0x2f, 0x71, 0xab, 0x6a, 0xd2, 0x94, 0x3e, 0xae, 0x68, 0x4d, 0xd8, 0xc3,
];

#[derive(Clone)]
pub struct StorePlayback {
    pub guid: String,
    pub account_id: u64,
    pub machine: [u8; 18],
    pub profile: [u8; 60],
}

impl StorePlayback {
    pub fn from_device(
        snapshot_json: &[u8],
        store_guid: &str,
        account_id: &str,
        store_headers: &HashMap<String, String>,
    ) -> Result<Self, String> {
        let snapshot: serde_json::Value =
            serde_json::from_slice(snapshot_json).map_err(|e| format!("invalid snapshot: {e}"))?;
        let files = snapshot
            .get("files")
            .and_then(|v| v.as_object())
            .ok_or_else(|| "snapshot missing files".to_string())?;
        let has_adi = files
            .get("store/adi.pb")
            .and_then(|v| v.as_str())
            .is_some_and(|s| !s.is_empty());
        if !has_adi {
            return Err("saved Store profile (store/adi.pb) is missing".into());
        }
        let identity_b64 = files
            .get("store/identity.json")
            .and_then(|v| v.as_str())
            .ok_or_else(|| "saved Store identity.json is missing".to_string())?;
        let identity_bytes = B64
            .decode(identity_b64.trim())
            .map_err(|e| format!("invalid identity.json base64: {e}"))?;
        let identity: serde_json::Value = serde_json::from_slice(&identity_bytes)
            .map_err(|e| format!("invalid identity.json: {e}"))?;
        if identity.get("version").and_then(|v| v.as_u64()) != Some(1)
            || identity.get("guid").and_then(|v| v.as_str()) != Some(store_guid)
        {
            return Err("Store identity does not match the saved login".into());
        }
        let hw_hex = identity
            .get("hardware_hash")
            .and_then(|v| v.as_str())
            .ok_or_else(|| "missing hardware_hash".to_string())?;
        let hardware = hex::decode(hw_hex).map_err(|e| format!("invalid hardware_hash: {e}"))?;
        if hardware.len() != 20 {
            return Err("invalid Store hardware binding".into());
        }
        let dsid: u64 = account_id
            .trim()
            .parse()
            .map_err(|_| "invalid Store account identifier".to_string())?;
        if dsid == 0 {
            return Err("Store account identifier must be non-zero".into());
        }
        let mut hasher = Sha256::new();
        hasher.update(b"amuseic:store-playback:v1\0");
        hasher.update(&hardware);
        let digest = hasher.finalize();
        let mut machine = [0u8; 18];
        machine.copy_from_slice(&digest[..18]);
        let zeros = "0".repeat(14);
        let guid = format!(
            "{}.{zeros}.{zeros}.{zeros}.{zeros}.{zeros}",
            hex::encode(machine)
        );

        let amd_m = store_headers
            .iter()
            .find(|(k, _)| k.eq_ignore_ascii_case("X-Apple-AMD-M"))
            .map(|(_, v)| v.as_str())
            .ok_or_else(|| "missing X-Apple-AMD-M Store machine header".to_string())?;
        let profile_bytes = B64
            .decode(amd_m.trim())
            .map_err(|e| format!("invalid X-Apple-AMD-M header: {e}"))?;
        if profile_bytes.len() != 60 {
            return Err(format!(
                "unexpected Store machine header length {}",
                profile_bytes.len()
            ));
        }
        let mut profile = [0u8; 60];
        profile.copy_from_slice(&profile_bytes);
        Ok(Self {
            guid,
            account_id: dsid,
            machine,
            profile,
        })
    }

    pub fn packet_b64(&self, sync_type: u32) -> Result<String, String> {
        if sync_type != TRACK_SYNC && sync_type != LEASE_SYNC {
            return Err("expected a track (302) or lease (308) sync type".into());
        }
        let now = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .map_err(|_| "system clock before UNIX epoch".to_string())?
            .as_secs();
        let entropy_vec = kotone::tllv::os_rand_bytes(684)
            .map_err(|e| format!("failed to generate OS entropy: {e}"))?;
        let entropy: [u8; 684] = entropy_vec
            .try_into()
            .map_err(|_| "unexpected entropy length".to_string())?;
        let packet = proof(
            self.account_id,
            &self.machine,
            &self.profile,
            sync_type,
            now,
            &entropy,
        );
        Ok(B64.encode(packet))
    }
}

fn proof(
    dsid: u64,
    machine: &[u8; 18],
    profile: &[u8; 60],
    kind: u32,
    now: u64,
    entropy: &[u8; 684],
) -> [u8; 708] {
    let mut packet = [0u8; 708];
    packet[..4].copy_from_slice(&HEADER);
    packet[4..16].copy_from_slice(&entropy[..12]);
    let mut plain = [0u8; 672];
    plain.copy_from_slice(&entropy[12..]);
    let mut offset = 0;
    let mut field = |tag: u64, size: usize, value: Option<&[u8]>| {
        let padded = (size / 16 + 1) * 16;
        plain[offset..offset + 8].copy_from_slice(&tag.to_be_bytes());
        plain[offset + 8..offset + 12].copy_from_slice(&(padded as u32).to_be_bytes());
        plain[offset + 12..offset + 16].copy_from_slice(&(size as u32).to_be_bytes());
        if let Some(value) = value {
            plain[offset + 16..offset + 16 + size].copy_from_slice(value);
        }
        offset += 16 + padded;
    };
    field(0x0fce6514f2ff4860, 4, Some(&kind.to_be_bytes()));
    field(0x8e338ed8f25c1ca1, 8, Some(&dsid.to_be_bytes()));
    field(0x5fcac2ce0b03ac4a, 4, Some(&0x42u32.to_be_bytes()));
    field(0x31aec49c4e24b122, 4, Some(&[0; 4]));
    field(0x991cf04adddb793e, 4, Some(&[1, 0x49, 0, 0]));
    field(0x191244a82046603d, 8, Some(&now.to_be_bytes()));
    field(0x7cec558d741cf3f5, 60, Some(profile));
    field(0x2c23cac3ac541d05, 4, None);
    field(0x9c89d589224c9b38, 48, None);
    let mut created = [0u8; 16];
    created[8..].copy_from_slice(&now.to_be_bytes());
    field(0x5581caa1d0a845b3, 16, Some(&created));
    field(0x8ae076c3bcdfd5d8, 103, None);
    field(
        0x38ed5984ca76529d,
        8,
        Some(&(now + 30 * 86400).to_be_bytes()),
    );
    field(
        0xc48273000e5f4895,
        16,
        Some(&[0, 0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0]),
    );
    field(
        0xbdc367843cf56853,
        12,
        Some(&[0, 0, 0, 1, 0, 0, 0, 0, 5, 0, 0, 2]),
    );
    debug_assert_eq!(offset, plain.len());

    let mut hash = Sha1::new();
    hash.update(HEADER);
    hash.update(machine);
    hash.update(dsid.to_be_bytes());
    hash.update(&packet[4..16]);
    let hash = hash.finalize();
    let mut key = GenericArray::clone_from_slice(&hash[..16]);
    Aes128::new(&WRAPPING_KEY.into()).encrypt_block(&mut key);
    let cipher = Aes128::new(&key);
    let mut previous = IV;
    for (source, destination) in plain
        .as_chunks::<16>()
        .0
        .iter()
        .zip(packet[16..688].as_chunks_mut::<16>().0.iter_mut())
    {
        let mut block = GenericArray::clone_from_slice(source);
        for (value, previous) in block.iter_mut().zip(previous) {
            *value ^= previous;
        }
        cipher.encrypt_block(&mut block);
        destination.copy_from_slice(&block);
        previous.copy_from_slice(&block);
    }
    let mut mac_key = MAC_MASK;
    for (value, hash) in mac_key.iter_mut().zip(hash) {
        *value ^= hash;
    }
    let mut mac =
        <Hmac<Sha1> as Mac>::new_from_slice(&mac_key).expect("HMAC accepts any key length");
    mac.update(&packet[..688]);
    packet[688..].copy_from_slice(&mac.finalize().into_bytes());
    packet
}
