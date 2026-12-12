#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct AlacConfig {
    pub frame_length: u32,
    pub bit_depth: u8,
    pub history_mult: u8,
    pub initial_history: u8,
    pub rice_limit: u8,
    pub channels: u8,
    pub sample_rate: u32,
}

impl AlacConfig {
    pub fn from_alac_box_payload(payload: &[u8]) -> Option<Self> {
        if payload.len() < 28 || payload[..4] != [0; 4] || payload[8] != 0 {
            return None;
        }
        let frame_length = u32::from_be_bytes(payload[4..8].try_into().ok()?);
        let bit_depth = payload[9];
        let history_mult = payload[10];
        let initial_history = payload[11];
        let rice_limit = payload[12];
        let channels = payload[13];
        let sample_rate = u32::from_be_bytes(payload[24..28].try_into().ok()?);

        if frame_length == 0
            || frame_length > 65536
            || !matches!(bit_depth, 16 | 20 | 24 | 32)
            || rice_limit > 31
            || !(1..=8).contains(&channels)
        {
            return None;
        }

        Some(Self {
            frame_length,
            bit_depth,
            history_mult,
            initial_history,
            rice_limit,
            channels,
            sample_rate,
        })
    }
}

pub fn extract_alac_config_from_init(init_bytes: &[u8]) -> Option<AlacConfig> {
    let mut pos = 0usize;
    while pos + 8 <= init_bytes.len() {
        let size = u32::from_be_bytes([
            init_bytes[pos],
            init_bytes[pos + 1],
            init_bytes[pos + 2],
            init_bytes[pos + 3],
        ]) as usize;
        let fourcc = &init_bytes[pos + 4..pos + 8];
        if size < 8 || pos + size > init_bytes.len() {
            break;
        }
        if fourcc == b"alac"
            && size >= 36
            && let Some(cfg) = AlacConfig::from_alac_box_payload(&init_bytes[pos + 8..pos + size])
        {
            return Some(cfg);
        }
        if matches!(
            fourcc,
            b"moov" | b"trak" | b"mdia" | b"minf" | b"stbl" | b"stsd" | b"enca" | b"alac"
        ) {
            let start = if fourcc == b"stsd" {
                pos + 16
            } else if fourcc == b"enca" || fourcc == b"alac" {
                pos + 36
            } else {
                pos + 8
            };
            if start < pos + size
                && let Some(cfg) = extract_alac_config_from_init(&init_bytes[start..pos + size])
            {
                return Some(cfg);
            }
        }
        pos += size;
    }
    None
}
