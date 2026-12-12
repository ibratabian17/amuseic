use crate::traits::PlaybackError;
use std::f32::consts::PI;

const BLOCK_SAMPLES: usize = 256;
const MAX_CHANNELS: usize = 6;
const MAX_BINS: usize = 256;

const SAMPLE_RATES: [u32; 3] = [48_000, 44_100, 32_000];

#[rustfmt::skip]
const AC3_FRAME_SIZE_WORDS: [[u16; 38]; 3] = [
    [64, 64, 80, 80, 96, 96, 112, 112, 128, 128, 160, 160, 192, 192, 224, 224, 256, 256, 320, 320, 384, 384, 448, 448, 512, 512, 640, 640, 768, 768, 896, 896, 1024, 1024, 1152, 1152, 1280, 1280],
    [69, 70, 87, 88, 104, 105, 121, 122, 139, 140, 174, 175, 208, 209, 243, 244, 278, 279, 348, 349, 417, 418, 487, 488, 557, 558, 696, 697, 835, 836, 975, 976, 1114, 1115, 1253, 1254, 1393, 1394],
    [96, 96, 120, 120, 144, 144, 168, 168, 192, 192, 240, 240, 288, 288, 336, 336, 384, 384, 480, 480, 576, 576, 672, 672, 768, 768, 960, 960, 1152, 1152, 1344, 1344, 1536, 1536, 1728, 1728, 1920, 1920],
];

const ACMOD_FBW_CHANNELS: [usize; 8] = [2, 1, 2, 3, 3, 4, 4, 5];

const CMIX_LEVELS: [f32; 4] = [0.70710677, 0.59460354, 0.5, 0.70710677];
const SURMIX_LEVELS: [f32; 4] = [0.70710677, 0.5, 0.0, 0.5];
const EAC3_MIX_LEVELS: [f32; 8] = [
    std::f32::consts::SQRT_2,
    1.1892071,
    1.0,
    0.8408964,
    0.70710677,
    0.59460354,
    0.5,
    0.0,
];

const SLOW_DECAY: [i32; 4] = [0x0f, 0x11, 0x13, 0x15];
const FAST_DECAY: [i32; 4] = [0x3f, 0x53, 0x67, 0x7b];
const SLOW_GAIN: [i32; 4] = [0x540, 0x4d8, 0x478, 0x410];
const DB_PER_BIT: [i32; 4] = [0x000, 0x700, 0x900, 0xb00];
const FLOOR_VAL: [i32; 8] = [0x2f0, 0x2b0, 0x270, 0x230, 0x1f0, 0x170, 0x0f0, 0x000];

const FAST_GAIN: [i32; 8] = [0x080, 0x100, 0x180, 0x200, 0x280, 0x300, 0x380, 0x400];

#[rustfmt::skip]
const HTH_TAB: [[i32; 50]; 3] = [
    [0x4d0,0x4f0,0x580,0x5e0,0x660,0x6a0,0x6e0,0x730,0x770,0x7a0,0x7c0,0x7e0,0x810,0x840,0x860,0x880,0x8a0,0x8d0,0x8f0,0x910,0x930,0x950,0x970,0x980,0x990,0x9b0,0x9c0,0x9e0,0x9f0,0xa00,0xa10,0xa20,0xa30,0xa40,0xa50,0xa60,0xa70,0xa80,0xa90,0xaa0,0xab0,0xac0,0xad0,0xae0,0xaf0,0xb00,0xb10,0xb20,0xb30,0xb40],
    [0x4d0,0x4f0,0x580,0x5e0,0x660,0x6a0,0x6e0,0x730,0x770,0x7a0,0x7c0,0x7e0,0x810,0x840,0x860,0x880,0x8a0,0x8d0,0x8f0,0x910,0x930,0x950,0x970,0x980,0x990,0x9b0,0x9c0,0x9e0,0x9f0,0xa00,0xa10,0xa20,0xa30,0xa40,0xa50,0xa60,0xa70,0xa80,0xa90,0xaa0,0xab0,0xac0,0xad0,0xae0,0xaf0,0xb00,0xb10,0xb20,0xb30,0xb40],
    [0x4d0,0x4f0,0x580,0x5e0,0x660,0x6a0,0x6e0,0x730,0x770,0x7a0,0x7c0,0x7e0,0x810,0x840,0x860,0x880,0x8a0,0x8d0,0x8f0,0x910,0x930,0x950,0x970,0x980,0x990,0x9b0,0x9c0,0x9e0,0x9f0,0xa00,0xa10,0xa20,0xa30,0xa40,0xa50,0xa60,0xa70,0xa80,0xa90,0xaa0,0xab0,0xac0,0xad0,0xae0,0xaf0,0xb00,0xb10,0xb20,0xb30,0xb40],
];

const BND_TAB: [usize; 50] = [
    1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2,
    2, 2, 2, 3, 3, 3, 3, 3, 4, 4, 4, 4, 5, 6, 7, 8, 9, 12,
];

#[rustfmt::skip]
const BAP_TAB: [u8; 64] = [
    0, 1, 1, 1, 1, 1, 2, 2, 3, 3, 3, 4, 4, 5, 5, 6,
    6, 6, 6, 7, 7, 7, 7, 8, 8, 8, 8, 9, 9, 9, 9, 10,
    10, 10, 10, 11, 11, 11, 11, 12, 12, 12, 12, 13, 13, 13, 13, 14,
    14, 14, 14, 14, 14, 14, 14, 15, 15, 15, 15, 15, 15, 15, 15, 15,
];

const QUANT_BITS: [u8; 16] = [0, 0, 0, 3, 0, 4, 5, 6, 7, 8, 9, 10, 11, 12, 14, 16];

fn symmetric_dequant(bap: u8, code: i32) -> f32 {
    match bap {
        3 => {
            const T7: [f32; 7] = [-0.75, -0.5, -0.25, 0.0, 0.25, 0.5, 0.75];
            T7.get(code as usize).copied().unwrap_or(0.0)
        }
        5 => ((code as f32) - 7.0) * (1.0 / 8.0),
        6..=15 => {
            let bits = QUANT_BITS[bap as usize] as i32;
            let sign_ext = (code << (32 - bits)) >> (32 - bits);
            let denom = (1 << (bits - 1)) as f32;
            (sign_ext as f32) / denom
        }
        _ => 0.0,
    }
}

fn ungroup_3(code: u32) -> [f32; 3] {
    const MAP: [f32; 3] = [-2.0 / 3.0, 0.0, 2.0 / 3.0];
    let c = code.min(26) as usize;
    let m0 = c / 9;
    let m1 = (c % 9) / 3;
    let m2 = c % 3;
    [MAP[m0], MAP[m1], MAP[m2]]
}

fn ungroup_5(code: u32) -> [f32; 3] {
    const MAP: [f32; 5] = [-4.0 / 5.0, -2.0 / 5.0, 0.0, 2.0 / 5.0, 4.0 / 5.0];
    let c = code.min(124) as usize;
    let m0 = c / 25;
    let m1 = (c % 25) / 5;
    let m2 = c % 5;
    [MAP[m0], MAP[m1], MAP[m2]]
}

fn ungroup_11(code: u32) -> [f32; 2] {
    let c = code.min(120) as usize;
    let m0 = ((c / 11) as f32 - 5.0) * (2.0 / 11.0);
    let m1 = ((c % 11) as f32 - 5.0) * (2.0 / 11.0);
    [m0, m1]
}

const CPL_BAND_SIZES: [usize; 18] = [12; 18];

#[derive(Debug, Clone)]
pub struct DecodedEac3Frame {
    pub sample_rate: u32,
    pub channels: usize,
    pub samples: Vec<f32>,
}

struct BitReader<'a> {
    data: &'a [u8],
    bit_pos: usize,
}

impl<'a> BitReader<'a> {
    fn new(data: &'a [u8]) -> Self {
        Self { data, bit_pos: 0 }
    }

    fn bits_left(&self) -> usize {
        (self.data.len() * 8).saturating_sub(self.bit_pos)
    }

    fn read(&mut self, n: usize) -> Option<u32> {
        if n == 0 {
            return Some(0);
        }
        if n > 32 || n > self.bits_left() {
            return None;
        }
        let mut val = 0u32;
        let mut rem = n;
        while rem > 0 {
            let byte_idx = self.bit_pos >> 3;
            let bit_off = self.bit_pos & 7;
            let take = rem.min(8 - bit_off);
            let shift = 8 - bit_off - take;
            let mask = ((1u32 << take) - 1) as u8;
            let chunk = ((self.data[byte_idx] >> shift) & mask) as u32;
            val = (val << take) | chunk;
            self.bit_pos += take;
            rem -= take;
        }
        Some(val)
    }

    fn read_bool(&mut self) -> Option<bool> {
        self.read(1).map(|v| v != 0)
    }

    fn read_signed(&mut self, n: usize) -> Option<i32> {
        let raw = self.read(n)? as i32;
        let shift = 32 - n;
        Some((raw << shift) >> shift)
    }

    fn skip(&mut self, n: usize) -> Option<()> {
        if n > self.bits_left() {
            return None;
        }
        self.bit_pos += n;
        Some(())
    }
}

pub struct Eac3Decoder {
    #[cfg(target_os = "macos")]
    os_decoder: Option<macos_dolby::AudioToolboxDolbyDecoder>,
    #[cfg(windows)]
    mf_decoder: Option<crate::eac3_windows::MfDolbyDecoder>,
    #[cfg(windows)]
    mf_unavailable: bool,
    overlap: [[f32; BLOCK_SAMPLES]; MAX_CHANNELS],
    block_out: [[f32; BLOCK_SAMPLES]; MAX_CHANNELS],
    window: [f32; 512],
    cos_twiddle: [f32; 128],
    sin_twiddle: [f32; 128],
    prng_state: u32,
    exponents: [[i32; MAX_BINS]; MAX_CHANNELS],
    exp_strategy: [[u8; MAX_CHANNELS]; 6],
    bap: [[u8; MAX_BINS]; MAX_CHANNELS],
    cpl_exponents: [i32; MAX_BINS],
    cpl_bap: [u8; MAX_BINS],
    cpl_coords: [[f32; 18]; MAX_CHANNELS],
    cpl_in_use: bool,
    cpl_start_bin: usize,
    cpl_end_bin: usize,
    ch_in_cpl: [bool; MAX_CHANNELS],
    cpl_bnd_struct: [bool; 18],
    phase_flags: [bool; 18],
    ch_end_bin: [usize; MAX_CHANNELS],
    remat_flags: [bool; 4],
    dith_flags: [bool; MAX_CHANNELS],
    blk_sw: [bool; MAX_CHANNELS],
    snr_offset: [i32; MAX_CHANNELS],
    cpl_snr_offset: i32,
    lfe_snr_offset: i32,
    fgain: [i32; MAX_CHANNELS],
    cpl_fgain: i32,
    lfe_fgain: i32,
    sdcy: i32,
    fdcy: i32,
    sgain: i32,
    dbpb: i32,
    floor: i32,
}

impl Default for Eac3Decoder {
    fn default() -> Self {
        Self::new()
    }
}

impl Eac3Decoder {
    pub fn new() -> Self {
        let mut window = [0.0f32; 512];
        let alpha = 5.0 * PI;
        let mut kbd = [0.0f64; 257];
        let mut sum = 0.0f64;
        for i in 0..=256 {
            let x = (2.0 * (i as f64) / 256.0) - 1.0;
            let v = bessel_i0(alpha as f64 * (1.0 - x * x).max(0.0).sqrt());
            sum += v;
            kbd[i] = sum;
        }
        let total = kbd[256].max(1e-12);
        for i in 0..256 {
            let w = (kbd[i] / total).sqrt() as f32;
            window[i] = w;
            window[511 - i] = w;
        }

        let mut cos_twiddle = [0.0f32; 128];
        let mut sin_twiddle = [0.0f32; 128];
        for i in 0..128 {
            let angle = (2.0 * PI * (i as f32 + 0.125)) / 512.0;
            cos_twiddle[i] = angle.cos();
            sin_twiddle[i] = angle.sin();
        }

        Self {
            #[cfg(target_os = "macos")]
            os_decoder: None,
            #[cfg(windows)]
            mf_decoder: None,
            #[cfg(windows)]
            mf_unavailable: false,
            overlap: [[0.0; BLOCK_SAMPLES]; MAX_CHANNELS],
            block_out: [[0.0; BLOCK_SAMPLES]; MAX_CHANNELS],
            window,
            cos_twiddle,
            sin_twiddle,
            prng_state: 0x1357_9BDF,
            exponents: [[24; MAX_BINS]; MAX_CHANNELS],
            exp_strategy: [[0; MAX_CHANNELS]; 6],
            bap: [[0; MAX_BINS]; MAX_CHANNELS],
            cpl_exponents: [24; MAX_BINS],
            cpl_bap: [0; MAX_BINS],
            cpl_coords: [[0.0; 18]; MAX_CHANNELS],
            cpl_in_use: false,
            cpl_start_bin: 0,
            cpl_end_bin: 0,
            ch_in_cpl: [false; MAX_CHANNELS],
            cpl_bnd_struct: [false; 18],
            phase_flags: [false; 18],
            ch_end_bin: [253; MAX_CHANNELS],
            remat_flags: [false; 4],
            dith_flags: [true; MAX_CHANNELS],
            blk_sw: [false; MAX_CHANNELS],
            snr_offset: [0; MAX_CHANNELS],
            cpl_snr_offset: 0,
            lfe_snr_offset: 0,
            fgain: [FAST_GAIN[4]; MAX_CHANNELS],
            cpl_fgain: FAST_GAIN[4],
            lfe_fgain: FAST_GAIN[4],
            sdcy: SLOW_DECAY[2],
            fdcy: FAST_DECAY[1],
            sgain: SLOW_GAIN[1],
            dbpb: DB_PER_BIT[2],
            floor: FLOOR_VAL[7],
        }
    }

    pub fn reset(&mut self) {
        self.overlap = [[0.0; BLOCK_SAMPLES]; MAX_CHANNELS];
        #[cfg(target_os = "macos")]
        if let Some(dec) = self.os_decoder.as_mut() {
            dec.reset();
        }
        #[cfg(windows)]
        if let Some(dec) = self.mf_decoder.as_mut() {
            dec.reset();
        }
    }

    pub fn probe_frame_bytes(data: &[u8]) -> Option<usize> {
        if data.len() < 6 || data[0] != 0x0B || data[1] != 0x77 {
            return None;
        }
        let bsid = (data[5] >> 3) & 0x1F;
        if bsid <= 10 {
            let fscod = (data[4] >> 6) & 0x03;
            let frmsizecod = data[4] & 0x3F;
            if fscod >= 3 || frmsizecod >= 38 {
                return None;
            }
            Some(usize::from(AC3_FRAME_SIZE_WORDS[fscod as usize][frmsizecod as usize]) * 2)
        } else if bsid <= 16 {
            let frmsiz = (((data[2] & 0x07) as usize) << 8) | (data[3] as usize);
            Some((frmsiz + 1) * 2)
        } else {
            None
        }
    }

    pub fn decode_sample(&mut self, data: &[u8]) -> Result<DecodedEac3Frame, PlaybackError> {
        self.decode_sample_inner(data, true)
    }

    pub fn decode_sample_software(
        &mut self,
        data: &[u8],
    ) -> Result<DecodedEac3Frame, PlaybackError> {
        self.decode_sample_inner(data, false)
    }

    fn decode_sample_inner(
        &mut self,
        data: &[u8],
        allow_os_decoder: bool,
    ) -> Result<DecodedEac3Frame, PlaybackError> {
        let mut pos = 0usize;
        let mut all_samples = Vec::new();
        let mut out_rate = 48_000u32;

        while pos + 6 <= data.len() {
            if data[pos] != 0x0B || data[pos + 1] != 0x77 {
                pos += 1;
                continue;
            }
            let Some(frame_len) = Self::probe_frame_bytes(&data[pos..]) else {
                break;
            };
            let end = (pos + frame_len).min(data.len());
            let frame_slice = &data[pos..end];
            let bsid = (frame_slice[5] >> 3) & 0x1F;
            let strmtyp = if bsid > 10 {
                (frame_slice[2] >> 6) & 0x03
            } else {
                0
            };
            if strmtyp == 0 || strmtyp == 2 {
                let res = if allow_os_decoder {
                    self.decode_frame(frame_slice)
                } else {
                    self.decode_frame_software(frame_slice)
                };
                if let Ok(decoded) = res {
                    out_rate = decoded.sample_rate;
                    all_samples.extend_from_slice(&decoded.samples);
                }
            }
            pos += frame_len;
        }

        if all_samples.is_empty() {
            return Err(PlaybackError::Decode(
                "no decodable AC-3/E-AC-3 syncframe found in sample".into(),
            ));
        }

        Ok(DecodedEac3Frame {
            sample_rate: out_rate,
            channels: 2,
            samples: all_samples,
        })
    }

    pub fn decode_frame(&mut self, frame: &[u8]) -> Result<DecodedEac3Frame, PlaybackError> {
        if frame.len() < 6 || frame[0] != 0x0B || frame[1] != 0x77 {
            return Err(PlaybackError::Decode(
                "missing AC-3/E-AC-3 syncword 0x0B77".into(),
            ));
        }
        #[cfg(target_os = "macos")]
        {
            let bsid = (frame[5] >> 3) & 0x1F;
            let is_eac3 = bsid > 10;
            let fscod = (frame[4] >> 6) & 0x03;
            let sample_rate = if is_eac3 && fscod == 3 {
                let fscod2 = (frame[4] >> 4) & 0x03;
                SAMPLE_RATES.get(fscod2 as usize).copied().unwrap_or(48_000) / 2
            } else {
                SAMPLE_RATES.get(fscod as usize).copied().unwrap_or(48_000)
            };
            let frames_per_packet = if is_eac3 && fscod != 3 {
                match (frame[4] >> 4) & 0x03 {
                    0 => 256,
                    1 => 512,
                    2 => 768,
                    _ => 1536,
                }
            } else {
                1536
            };
            let acmod = if is_eac3 {
                (frame[4] >> 1) & 0x07
            } else {
                (frame[6] >> 5) & 0x07
            } as usize;
            let lfe = if is_eac3 {
                (frame[4] & 0x01) != 0
            } else {
                false
            };
            let in_channels = (ACMOD_FBW_CHANNELS[acmod] + usize::from(lfe)) as u32;
            macos_dolby::decode_frame(
                &mut self.os_decoder,
                frame,
                is_eac3,
                sample_rate,
                in_channels.max(2),
                frames_per_packet,
            )
            .map(|samples| DecodedEac3Frame {
                sample_rate,
                channels: 2,
                samples,
            })
        }
        #[cfg(windows)]
        {
            if !self.mf_unavailable {
                let bsid = (frame[5] >> 3) & 0x1F;
                let is_eac3 = bsid > 10;
                let fscod = (frame[4] >> 6) & 0x03;
                let sample_rate = if is_eac3 && fscod == 3 {
                    SAMPLE_RATES
                        .get(((frame[4] >> 4) & 0x03) as usize)
                        .copied()
                        .unwrap_or(48_000)
                        / 2
                } else {
                    SAMPLE_RATES.get(fscod as usize).copied().unwrap_or(48_000)
                };
                let acmod = if is_eac3 {
                    (frame[4] >> 1) & 0x07
                } else {
                    (frame[6] >> 5) & 0x07
                } as usize;
                let lfe = is_eac3 && (frame[4] & 0x01) != 0;
                let in_channels = (ACMOD_FBW_CHANNELS[acmod] + usize::from(lfe)) as u32;
                match crate::eac3_windows::decode_frame(
                    &mut self.mf_decoder,
                    frame,
                    is_eac3,
                    sample_rate,
                    in_channels,
                ) {
                    Ok(samples) if !samples.is_empty() => {
                        return Ok(DecodedEac3Frame {
                            sample_rate,
                            channels: 2,
                            samples,
                        });
                    }
                    Ok(_) => {}
                    Err(e) => {
                        if self.mf_decoder.is_none() {
                            eprintln!(
                                "[amuseic-audio] Windows Dolby MFT unavailable ({e}); using software decoder"
                            );
                            self.mf_unavailable = true;
                        }
                    }
                }
            }
            self.decode_frame_software(frame)
        }
        #[cfg(not(any(target_os = "macos", windows)))]
        {
            self.decode_frame_software(frame)
        }
    }

    pub fn decode_frame_software(
        &mut self,
        frame: &[u8],
    ) -> Result<DecodedEac3Frame, PlaybackError> {
        if frame.len() < 6 || frame[0] != 0x0B || frame[1] != 0x77 {
            return Err(PlaybackError::Decode(
                "missing AC-3/E-AC-3 syncword 0x0B77".into(),
            ));
        }
        let bsid = (frame[5] >> 3) & 0x1F;
        if bsid <= 10 {
            self.decode_ac3_frame(frame, bsid)
        } else if bsid <= 16 {
            self.decode_eac3_frame(frame, bsid)
        } else {
            Err(PlaybackError::Decode(format!(
                "unsupported AC-3/E-AC-3 bsid {bsid}"
            )))
        }
    }

    fn decode_ac3_frame(
        &mut self,
        frame: &[u8],
        bsid: u8,
    ) -> Result<DecodedEac3Frame, PlaybackError> {
        let mut r = BitReader::new(frame);
        let _sync = r
            .read(16)
            .ok_or_else(|| PlaybackError::Decode("truncated ac3".into()))?;
        let _crc1 = r
            .read(16)
            .ok_or_else(|| PlaybackError::Decode("truncated ac3".into()))?;
        let fscod = r.read(2).unwrap_or(0) as usize;
        let _frmsizecod = r.read(6).unwrap_or(0);
        if fscod >= 3 {
            return Err(PlaybackError::Decode("invalid AC-3 fscod".into()));
        }
        let base_rate = SAMPLE_RATES[fscod];
        let sample_rate = if bsid == 9 {
            base_rate / 2
        } else if bsid == 10 {
            base_rate / 4
        } else {
            base_rate
        };

        let _bsid = r.read(5);
        let _bsmod = r.read(3);
        let acmod = r.read(3).unwrap_or(2) as usize;
        let fbw_ch = ACMOD_FBW_CHANNELS[acmod];

        let mut cmixlev = CMIX_LEVELS[0];
        let mut surmixlev = SURMIX_LEVELS[0];
        if (acmod & 1) != 0 && acmod != 1 {
            let idx = r.read(2).unwrap_or(0) as usize;
            cmixlev = CMIX_LEVELS[idx];
        }
        if (acmod & 4) != 0 {
            let idx = r.read(2).unwrap_or(0) as usize;
            surmixlev = SURMIX_LEVELS[idx];
        }
        if acmod == 2 {
            let _dsurmod = r.read(2);
        }
        let lfeon = r.read_bool().unwrap_or(false);
        let _dialnorm = r.read(5);
        if r.read_bool().unwrap_or(false) {
            let _compr = r.read(8);
        }
        if r.read_bool().unwrap_or(false) {
            let _langcod = r.read(8);
        }
        if r.read_bool().unwrap_or(false) {
            let _mixlevel = r.read(5);
            let _roomtyp = r.read(2);
        }
        if acmod == 0 {
            let _dialnorm2 = r.read(5);
            if r.read_bool().unwrap_or(false) {
                let _compr2 = r.read(8);
            }
            if r.read_bool().unwrap_or(false) {
                let _langcod2 = r.read(8);
            }
            if r.read_bool().unwrap_or(false) {
                let _mixlevel2 = r.read(5);
                let _roomtyp2 = r.read(2);
            }
        }
        let _copyrightb = r.read(1);
        let _origbs = r.read(1);
        // xbsi1/xbsi2 (bsid 6) and timecode1/timecode2 share the same layout: two optional 14-bit fields.
        if r.read_bool().unwrap_or(false) {
            let _xbsi1_or_tc1 = r.read(14);
        }
        if r.read_bool().unwrap_or(false) {
            let _xbsi2_or_tc2 = r.read(14);
        }
        if r.read_bool().unwrap_or(false) {
            let addbsil = r.read(6).unwrap_or(0) as usize;
            let _ = r.skip((addbsil + 1) * 8);
        }

        self.reset_block_state();
        let mut out_pcm = Vec::with_capacity(6 * BLOCK_SAMPLES * 2);

        for blk in 0..6 {
            if self
                .decode_ac3_block(&mut r, blk, fscod, acmod, fbw_ch, lfeon)
                .is_err()
            {
                out_pcm.resize(6 * BLOCK_SAMPLES * 2, 0.0);
                break;
            }
            self.render_block_to_stereo(fbw_ch, acmod, cmixlev, surmixlev, &mut out_pcm);
        }

        Ok(DecodedEac3Frame {
            sample_rate,
            channels: 2,
            samples: out_pcm,
        })
    }

    fn decode_eac3_frame(
        &mut self,
        frame: &[u8],
        _bsid: u8,
    ) -> Result<DecodedEac3Frame, PlaybackError> {
        let mut r = BitReader::new(frame);
        let _sync = r
            .read(16)
            .ok_or_else(|| PlaybackError::Decode("truncated eac3".into()))?;
        let strmtyp = r.read(2).unwrap_or(0);
        let _substreamid = r.read(3);
        let _frmsiz = r.read(11);
        let fscod = r.read(2).unwrap_or(0) as usize;
        let (eff_fscod, sample_rate, numblks) = if fscod == 3 {
            let fscod2 = r.read(2).unwrap_or(0) as usize;
            if fscod2 >= 3 {
                return Err(PlaybackError::Decode("invalid E-AC-3 fscod2".into()));
            }
            (fscod2, SAMPLE_RATES[fscod2] / 2, 6usize)
        } else {
            let numblkscod = r.read(2).unwrap_or(3) as usize;
            let blks = match numblkscod {
                0 => 1,
                1 => 2,
                2 => 3,
                _ => 6,
            };
            (fscod, SAMPLE_RATES[fscod], blks)
        };

        let acmod = r.read(3).unwrap_or(2) as usize;
        let fbw_ch = ACMOD_FBW_CHANNELS[acmod];
        let lfeon = r.read_bool().unwrap_or(false);
        let _bsid = r.read(5);
        let _dialnorm = r.read(5);
        if r.read_bool().unwrap_or(false) {
            let _compr = r.read(8);
        }
        if acmod == 0 {
            let _dialnorm2 = r.read(5);
            if r.read_bool().unwrap_or(false) {
                let _compr2 = r.read(8);
            }
        }
        if strmtyp == 1 && r.read_bool().unwrap_or(false) {
            let _chanmap = r.read(16);
        }

        let mut cmixlev = CMIX_LEVELS[0];
        let mut surmixlev = SURMIX_LEVELS[0];
        if r.read_bool().unwrap_or(false) {
            if acmod > 2 {
                let _dmixmod = r.read(2);
            }
            if (acmod & 1) != 0 && acmod > 2 {
                let ltrt = r.read(3).unwrap_or(4) as usize;
                let loro = r.read(3).unwrap_or(4) as usize;
                cmixlev = 0.5 * (EAC3_MIX_LEVELS[ltrt] + EAC3_MIX_LEVELS[loro]);
            }
            if (acmod & 4) != 0 {
                let ltrt = r.read(3).unwrap_or(4) as usize;
                let loro = r.read(3).unwrap_or(4) as usize;
                surmixlev = 0.5 * (EAC3_MIX_LEVELS[ltrt] + EAC3_MIX_LEVELS[loro]);
            }
            if lfeon && r.read_bool().unwrap_or(false) {
                let _lfemixlevcod = r.read(5);
            }
            if strmtyp == 0 {
                if r.read_bool().unwrap_or(false) {
                    let _pgmscl = r.read(6);
                }
                if acmod == 0 && r.read_bool().unwrap_or(false) {
                    let _pgmscl2 = r.read(6);
                }
                if r.read_bool().unwrap_or(false) {
                    let _extpgmscl = r.read(6);
                }
                let mixdef = r.read(2).unwrap_or(0);
                if mixdef == 1 {
                    let _ = r.skip(5);
                } else if mixdef == 2 {
                    let _ = r.skip(12);
                } else if mixdef == 3 {
                    let mixdeflen = r.read(5).unwrap_or(0) as usize;
                    let _ = r.skip((mixdeflen + 2) * 8);
                }
                if acmod < 2 {
                    if r.read_bool().unwrap_or(false) {
                        let _ = r.skip(14);
                    }
                    if acmod == 0 && r.read_bool().unwrap_or(false) {
                        let _ = r.skip(14);
                    }
                }
                if r.read_bool().unwrap_or(false) {
                    if numblks == 1 {
                        let _ = r.skip(5);
                    } else {
                        for _ in 0..numblks {
                            if r.read_bool().unwrap_or(false) {
                                let _ = r.skip(5);
                            }
                        }
                    }
                }
            }
        }

        if r.read_bool().unwrap_or(false) {
            let _bsmod = r.read(3);
            let _copyrightb = r.read(1);
            let _origbs = r.read(1);
            if acmod == 2 {
                let _dsurmod = r.read(2);
                let _dheadphonmod = r.read(2);
            }
            if acmod >= 6 {
                let _dsurexmod = r.read(2);
            }
            if r.read_bool().unwrap_or(false) {
                let _ = r.skip(8);
            }
            if acmod == 0 && r.read_bool().unwrap_or(false) {
                let _ = r.skip(8);
            }
            if fscod < 3 {
                let _ = r.read(1);
            }
        }

        if strmtyp == 0 && numblks != 6 {
            let _convsnroffst = r.read(1);
        }
        if strmtyp == 2 {
            let blkid = if numblks == 6 {
                true
            } else {
                r.read_bool().unwrap_or(false)
            };
            if blkid {
                let _frmsizecod = r.read(6);
            }
        }
        if r.read_bool().unwrap_or(false) {
            let addbsil = r.read(6).unwrap_or(0) as usize;
            let _ = r.skip((addbsil + 1) * 8);
        }

        self.reset_block_state();
        const FRM_EXPSTR_BLOCKS: [[u8; 6]; 32] = [
            [1, 0, 0, 0, 0, 0],
            [1, 0, 0, 0, 0, 3],
            [1, 0, 0, 0, 2, 0],
            [1, 0, 0, 0, 3, 3],
            [2, 0, 0, 2, 0, 0],
            [2, 0, 0, 2, 0, 3],
            [2, 0, 0, 3, 2, 0],
            [2, 0, 0, 3, 3, 3],
            [2, 0, 1, 0, 0, 0],
            [2, 0, 2, 0, 0, 3],
            [2, 0, 2, 0, 2, 0],
            [2, 0, 2, 0, 3, 3],
            [2, 0, 3, 2, 0, 0],
            [2, 0, 3, 2, 0, 3],
            [2, 0, 3, 3, 2, 0],
            [2, 0, 3, 3, 3, 3],
            [3, 1, 0, 0, 0, 0],
            [3, 1, 0, 0, 0, 3],
            [3, 2, 0, 0, 2, 0],
            [3, 2, 0, 0, 3, 3],
            [3, 2, 0, 2, 0, 0],
            [3, 2, 0, 2, 0, 3],
            [3, 2, 0, 3, 2, 0],
            [3, 2, 0, 3, 3, 3],
            [3, 3, 1, 0, 0, 0],
            [3, 3, 2, 0, 0, 3],
            [3, 3, 2, 0, 2, 0],
            [3, 3, 2, 0, 3, 3],
            [3, 3, 3, 2, 0, 0],
            [3, 3, 3, 2, 0, 3],
            [3, 3, 3, 3, 2, 0],
            [3, 3, 3, 3, 3, 3],
        ];

        let (expstre, ahte) = if numblks == 6 {
            (
                r.read_bool().unwrap_or(true),
                r.read_bool().unwrap_or(false),
            )
        } else {
            (true, false)
        };
        let snroffststr = r.read(2).unwrap_or(0);
        let transproce = r.read_bool().unwrap_or(false);
        let blkswe = r.read_bool().unwrap_or(false);
        let dithflage = r.read_bool().unwrap_or(false);
        let bamode = r.read_bool().unwrap_or(false);
        let frmfgaincode = r.read_bool().unwrap_or(false);
        let _dbaflde = r.read_bool().unwrap_or(false);
        let _skipflde = r.read_bool().unwrap_or(false);
        let spxattene = r.read_bool().unwrap_or(false);

        let mut cplstre = [true; 6];
        let mut cplinu_blk = [false; 6];
        if fbw_ch > 1 {
            cplstre[0] = true;
            cplinu_blk[0] = r.read_bool().unwrap_or(false);
            for blk in 1..numblks {
                cplstre[blk] = r.read_bool().unwrap_or(false);
                cplinu_blk[blk] = if cplstre[blk] {
                    r.read_bool().unwrap_or(false)
                } else {
                    cplinu_blk[blk - 1]
                };
            }
        }

        let mut cpl_strats = [0u8; 6];
        let mut lfe_strats = [0u8; 6];
        if expstre {
            for blk in 0..numblks {
                if cplinu_blk[blk] {
                    cpl_strats[blk] = r.read(2).unwrap_or(0) as u8;
                }
                for ch in 0..fbw_ch {
                    self.exp_strategy[blk][ch] = r.read(2).unwrap_or(0) as u8;
                }
            }
        } else {
            if cplinu_blk.iter().any(|&c| c) {
                let code = r.read(5).unwrap_or(0) as usize;
                cpl_strats = FRM_EXPSTR_BLOCKS[code & 31];
            }
            for ch in 0..fbw_ch {
                let code = r.read(5).unwrap_or(0) as usize;
                let seq = FRM_EXPSTR_BLOCKS[code & 31];
                for blk in 0..6 {
                    self.exp_strategy[blk][ch] = seq[blk];
                }
            }
        }
        if lfeon {
            for blk in 0..numblks {
                lfe_strats[blk] = r.read(1).unwrap_or(0) as u8;
            }
        }
        if numblks == 6 || r.read_bool().unwrap_or(false) {
            let _ = r.skip(5 * fbw_ch);
        }
        if ahte {
            return Err(PlaybackError::Decode("E-AC-3 AHT frame".into()));
        }
        if snroffststr == 0 {
            let csnroffst = r.read(6).unwrap_or(15) as i32;
            let fsnroffst = r.read(4).unwrap_or(0) as i32;
            let off = (((csnroffst - 15) << 4) + fsnroffst) << 2;
            self.cpl_snr_offset = off;
            self.lfe_snr_offset = off;
            for ch in 0..fbw_ch {
                self.snr_offset[ch] = off;
            }
        }
        if transproce {
            for _ch in 0..fbw_ch {
                if r.read_bool().unwrap_or(false) {
                    let _ = r.skip(18);
                }
            }
        }
        if spxattene {
            for _ch in 0..fbw_ch {
                if r.read_bool().unwrap_or(false) {
                    let _ = r.skip(5);
                }
            }
        }
        if numblks > 1 && r.read_bool().unwrap_or(false) {
            let frame_words = (frame.len() / 2).max(1) as u32;
            let nbits = 4 + (32 - (frame_words - 1).leading_zeros()) as usize;
            let _ = r.skip((numblks - 1) * nbits);
        }
        if !bamode {
            self.sdcy = SLOW_DECAY[2];
            self.fdcy = FAST_DECAY[1];
            self.sgain = SLOW_GAIN[1];
            self.dbpb = DB_PER_BIT[2];
            self.floor = FLOOR_VAL[7];
        }
        if !frmfgaincode {
            self.cpl_fgain = 640;
            self.lfe_fgain = 640;
            for ch in 0..fbw_ch {
                self.fgain[ch] = 640;
            }
        }

        let mut out_pcm = Vec::with_capacity(numblks * BLOCK_SAMPLES * 2);
        for blk in 0..numblks {
            self.cpl_in_use = cplinu_blk[blk];
            if self
                .decode_eac3_block_v2(
                    &mut r,
                    blk,
                    eff_fscod,
                    acmod,
                    fbw_ch,
                    lfeon,
                    snroffststr,
                    blkswe,
                    dithflage,
                    bamode,
                    cplstre[blk],
                    cpl_strats[blk],
                    lfe_strats[blk],
                )
                .is_err()
            {
                out_pcm.resize(numblks * BLOCK_SAMPLES * 2, 0.0);
                break;
            }
            self.render_block_to_stereo(fbw_ch, acmod, cmixlev, surmixlev, &mut out_pcm);
        }

        Ok(DecodedEac3Frame {
            sample_rate,
            channels: 2,
            samples: out_pcm,
        })
    }

    fn reset_block_state(&mut self) {
        self.cpl_in_use = false;
        self.ch_in_cpl = [false; MAX_CHANNELS];
        self.ch_end_bin = [253; MAX_CHANNELS];
        self.remat_flags = [false; 4];
        self.dith_flags = [true; MAX_CHANNELS];
        self.blk_sw = [false; MAX_CHANNELS];
        self.sdcy = SLOW_DECAY[2];
        self.fdcy = FAST_DECAY[1];
        self.sgain = SLOW_GAIN[1];
        self.dbpb = DB_PER_BIT[2];
        self.floor = FLOOR_VAL[7];
    }

    fn decode_ac3_block(
        &mut self,
        r: &mut BitReader<'_>,
        _blk: usize,
        fscod: usize,
        acmod: usize,
        fbw_ch: usize,
        lfeon: bool,
    ) -> Result<(), ()> {
        for ch in 0..fbw_ch {
            self.blk_sw[ch] = r.read_bool().ok_or(())?;
        }
        for ch in 0..fbw_ch {
            self.dith_flags[ch] = r.read_bool().ok_or(())?;
        }
        if r.read_bool().ok_or(())? {
            let _dynrng = r.read(8).ok_or(())?;
        }
        if acmod == 0 && r.read_bool().ok_or(())? {
            let _dynrng2 = r.read(8).ok_or(())?;
        }

        if r.read_bool().ok_or(())? {
            self.cpl_in_use = r.read_bool().ok_or(())?;
            if self.cpl_in_use {
                for ch in 0..fbw_ch {
                    self.ch_in_cpl[ch] = r.read_bool().ok_or(())?;
                }
                let phs = if acmod == 2 {
                    r.read_bool().ok_or(())?
                } else {
                    false
                };
                let cplbegf = r.read(4).ok_or(())? as usize;
                let cplendf = r.read(4).ok_or(())? as usize;
                let ncplsubnd = (3 + cplendf).saturating_sub(cplbegf).min(18);
                self.cpl_start_bin = cplbegf * 12 + 37;
                self.cpl_end_bin = (cplbegf + ncplsubnd) * 12 + 37;
                for ch in 0..fbw_ch {
                    if self.ch_in_cpl[ch] {
                        self.ch_end_bin[ch] = self.cpl_start_bin.min(253);
                    }
                }
                let mut nbands = 0usize;
                for b in 0..ncplsubnd.saturating_sub(1) {
                    let combined = r.read_bool().ok_or(())?;
                    self.cpl_bnd_struct[b] = combined;
                    if !combined {
                        nbands += 1;
                    }
                }
                let _ = nbands;
                if phs {
                    for b in 0..ncplsubnd {
                        if !self.cpl_bnd_struct[b] {
                            self.phase_flags[b] = r.read_bool().ok_or(())?;
                        }
                    }
                }
            } else {
                self.ch_in_cpl = [false; MAX_CHANNELS];
            }
        }

        if self.cpl_in_use {
            let mut cplcoe = false;
            for ch in 0..fbw_ch {
                if self.ch_in_cpl[ch] && r.read_bool().ok_or(())? {
                    cplcoe = true;
                    let mstrcplco = r.read(2).ok_or(())? as i32;
                    let ncplbnd = ((self.cpl_end_bin - self.cpl_start_bin) / 12).min(18);
                    for b in 0..ncplbnd {
                        let exp = r.read(4).ok_or(())? as i32;
                        let mant = r.read(4).ok_or(())? as i32;
                        let scale = if exp == 15 {
                            (mant as f32) / 16.0
                        } else {
                            ((mant + 16) as f32) / 32.0
                        };
                        let shift = exp + 3 * mstrcplco;
                        self.cpl_coords[ch][b] = scale * 2.0f32.powi(-shift);
                    }
                }
            }
            if acmod == 2 && cplcoe && (self.ch_in_cpl[0] || self.ch_in_cpl[1]) {
                let ncplbnd = ((self.cpl_end_bin - self.cpl_start_bin) / 12).min(18);
                for b in 0..ncplbnd {
                    self.phase_flags[b] = r.read_bool().ok_or(())?;
                }
            }
        }

        if acmod == 2 && r.read_bool().ok_or(())? {
            let nrbnd = if self.cpl_in_use && self.cpl_start_bin <= 61 {
                2
            } else if self.cpl_in_use && self.cpl_start_bin <= 109 {
                3
            } else {
                4
            };
            for i in 0..nrbnd {
                self.remat_flags[i] = r.read_bool().ok_or(())?;
            }
        }

        let cplexpstr = if self.cpl_in_use {
            r.read(2).ok_or(())? as u8
        } else {
            0
        };
        let mut chexpstr = [0u8; MAX_CHANNELS];
        for ch in 0..fbw_ch {
            chexpstr[ch] = r.read(2).ok_or(())? as u8;
        }
        let lfeexpstr = if lfeon { r.read(1).ok_or(())? as u8 } else { 0 };

        for ch in 0..fbw_ch {
            if chexpstr[ch] != 0 && !self.ch_in_cpl[ch] {
                let chbwcod = r.read(6).ok_or(())? as usize;
                self.ch_end_bin[ch] = ((chbwcod + 12) * 3 + 37).min(253);
            }
        }

        if cplexpstr != 0 {
            let absexp = r.read(4).ok_or(())? as i32;
            let ngrps =
                (self.cpl_end_bin.saturating_sub(self.cpl_start_bin)) / (3 << (cplexpstr - 1));
            self.decode_exponents(r, cplexpstr, ngrps, absexp << 1, true, 0)?;
        }
        for ch in 0..fbw_ch {
            if chexpstr[ch] != 0 {
                let absexp = r.read(4).ok_or(())? as i32;
                let end = self.ch_end_bin[ch];
                let str_val = chexpstr[ch];
                let grp_size = 3usize << (str_val - 1);
                let ngrps = end.saturating_sub(1).div_ceil(grp_size);
                self.decode_exponents(r, str_val, ngrps, absexp, false, ch)?;
                let _gainrng = r.read(2).ok_or(())?;
            }
        }
        if lfeexpstr != 0 {
            let absexp = r.read(4).ok_or(())? as i32;
            self.decode_exponents(r, 1, 2, absexp, false, 5)?;
        }

        if r.read_bool().ok_or(())? {
            self.sdcy = SLOW_DECAY[r.read(2).ok_or(())? as usize];
            self.fdcy = FAST_DECAY[r.read(2).ok_or(())? as usize];
            self.sgain = SLOW_GAIN[r.read(2).ok_or(())? as usize];
            self.dbpb = DB_PER_BIT[r.read(2).ok_or(())? as usize];
            self.floor = FLOOR_VAL[r.read(3).ok_or(())? as usize];
        }
        if r.read_bool().ok_or(())? {
            let csnroffst = r.read(6).ok_or(())? as i32;
            if self.cpl_in_use {
                let fsnroffst = r.read(4).ok_or(())? as i32;
                self.cpl_snr_offset = ((csnroffst - 15) << 4) + fsnroffst;
                self.cpl_fgain = FAST_GAIN[r.read(3).ok_or(())? as usize];
            }
            for ch in 0..fbw_ch {
                let fsnroffst = r.read(4).ok_or(())? as i32;
                self.snr_offset[ch] = ((csnroffst - 15) << 4) + fsnroffst;
                self.fgain[ch] = FAST_GAIN[r.read(3).ok_or(())? as usize];
            }
            if lfeon {
                let fsnroffst = r.read(4).ok_or(())? as i32;
                self.lfe_snr_offset = ((csnroffst - 15) << 4) + fsnroffst;
                self.lfe_fgain = FAST_GAIN[r.read(3).ok_or(())? as usize];
            }
        }
        if self.cpl_in_use && r.read_bool().ok_or(())? {
            let _cplleake = r.read(6).ok_or(())?;
        }
        if r.read_bool().ok_or(())? {
            if self.cpl_in_use {
                let mode = r.read(2).ok_or(())?;
                if mode == 1 {
                    let n = r.read(3).ok_or(())? as usize + 1;
                    r.skip(n * 13).ok_or(())?;
                }
            }
            for _ in 0..fbw_ch {
                let mode = r.read(2).ok_or(())?;
                if mode == 1 {
                    let n = r.read(3).ok_or(())? as usize + 1;
                    r.skip(n * 13).ok_or(())?;
                }
            }
        }
        if r.read_bool().ok_or(())? {
            let skipl = r.read(9).ok_or(())? as usize;
            r.skip(skipl * 8).ok_or(())?;
        }

        self.run_bit_allocation(fscod, fbw_ch, lfeon);
        self.decode_mantissas(r, fbw_ch, lfeon)?;
        Ok(())
    }

    fn decode_eac3_block_v2(
        &mut self,
        r: &mut BitReader<'_>,
        blk: usize,
        fscod: usize,
        acmod: usize,
        fbw_ch: usize,
        lfeon: bool,
        snroffststr: u32,
        blkswe: bool,
        dithflage: bool,
        bamode: bool,
        cplstre: bool,
        cplexpstr: u8,
        lfeexpstr: u8,
    ) -> Result<(), ()> {
        if blkswe {
            for ch in 0..fbw_ch {
                self.blk_sw[ch] = r.read_bool().ok_or(())?;
            }
        } else {
            self.blk_sw = [false; MAX_CHANNELS];
        }
        if dithflage {
            for ch in 0..fbw_ch {
                self.dith_flags[ch] = r.read_bool().ok_or(())?;
            }
        } else {
            self.dith_flags = [true; MAX_CHANNELS];
        }
        if r.read_bool().ok_or(())? {
            let _dynrng = r.read(8).ok_or(())?;
        }
        if acmod == 0 && r.read_bool().ok_or(())? {
            let _dynrng2 = r.read(8).ok_or(())?;
        }

        let spxstre = if blk == 0 {
            true
        } else {
            r.read_bool().ok_or(())?
        };
        if spxstre && r.read_bool().ok_or(())? {
            return Err(());
        }

        if self.cpl_in_use && cplstre {
            let ecplinu = r.read_bool().ok_or(())?;
            if ecplinu {
                return Err(());
            }
            if acmod == 2 {
                self.ch_in_cpl[0] = true;
                self.ch_in_cpl[1] = true;
            } else {
                for ch in 0..fbw_ch {
                    self.ch_in_cpl[ch] = r.read_bool().ok_or(())?;
                }
            }
            let phs = if acmod == 2 {
                r.read_bool().ok_or(())?
            } else {
                false
            };
            let cplbegf = r.read(4).ok_or(())? as usize;
            let cplendf = r.read(4).ok_or(())? as usize;
            let ncplsubnd = (3 + cplendf).saturating_sub(cplbegf).min(18);
            self.cpl_start_bin = cplbegf * 12 + 37;
            self.cpl_end_bin = (cplbegf + ncplsubnd) * 12 + 37;
            for ch in 0..fbw_ch {
                if self.ch_in_cpl[ch] {
                    self.ch_end_bin[ch] = self.cpl_start_bin.min(253);
                }
            }
            let cplbndstrce = r.read_bool().ok_or(())?;
            const DEFAULT_CPL_BAND_STRUCT: [bool; 18] = [
                false, false, false, false, false, false, false, false, true, false, true, true,
                false, true, true, true, true, true,
            ];
            for b in 0..ncplsubnd {
                if b > 0 {
                    self.cpl_bnd_struct[b] = if cplbndstrce {
                        r.read_bool().ok_or(())?
                    } else {
                        DEFAULT_CPL_BAND_STRUCT[(cplbegf + b).min(17)]
                    };
                } else {
                    self.cpl_bnd_struct[0] = false;
                }
            }
            if phs {
                for b in 0..ncplsubnd {
                    if !self.cpl_bnd_struct[b] {
                        self.phase_flags[b] = r.read_bool().ok_or(())?;
                    }
                }
            }
        } else if !self.cpl_in_use {
            self.ch_in_cpl = [false; MAX_CHANNELS];
        }

        if self.cpl_in_use {
            let mut cplcoe = false;
            for ch in 0..fbw_ch {
                if self.ch_in_cpl[ch] && r.read_bool().ok_or(())? {
                    cplcoe = true;
                    let mstrcplco = r.read(2).ok_or(())? as i32;
                    let ncplbnd = ((self.cpl_end_bin - self.cpl_start_bin) / 12).min(18);
                    for b in 0..ncplbnd {
                        let exp = r.read(4).ok_or(())? as i32;
                        let mant = r.read(4).ok_or(())? as i32;
                        let scale = if exp == 15 {
                            (mant as f32) / 16.0
                        } else {
                            ((mant + 16) as f32) / 32.0
                        };
                        let shift = exp + 3 * mstrcplco;
                        self.cpl_coords[ch][b] = scale * 2.0f32.powi(-shift);
                    }
                }
            }
            if acmod == 2 && cplcoe && (self.ch_in_cpl[0] || self.ch_in_cpl[1]) {
                let ncplbnd = ((self.cpl_end_bin - self.cpl_start_bin) / 12).min(18);
                for b in 0..ncplbnd {
                    self.phase_flags[b] = r.read_bool().ok_or(())?;
                }
            }
        }

        if acmod == 2 && (blk == 0 || r.read_bool().ok_or(())?) {
            let nb = if self.cpl_in_use && self.cpl_start_bin <= 61 {
                if self.cpl_start_bin <= 37 { 2 } else { 3 }
            } else {
                4
            };
            for i in 0..nb {
                self.remat_flags[i] = r.read_bool().ok_or(())?;
            }
        }

        for ch in 0..fbw_ch {
            let str_val = self.exp_strategy[blk][ch];
            if str_val != 0 && !self.ch_in_cpl[ch] {
                let chbwcod = r.read(6).ok_or(())? as usize;
                self.ch_end_bin[ch] = ((chbwcod + 12) * 3 + 37).min(253);
            }
        }

        if self.cpl_in_use && cplexpstr != 0 {
            let absexp = r.read(4).ok_or(())? as i32;
            let grp_sz = 3usize << (cplexpstr - 1);
            let ngrps = self
                .cpl_end_bin
                .saturating_sub(self.cpl_start_bin)
                .div_ceil(grp_sz);
            self.decode_exponents(r, cplexpstr, ngrps, absexp << 1, true, 0)?;
        }

        for ch in 0..fbw_ch {
            let str_val = self.exp_strategy[blk][ch];
            if str_val != 0 {
                let absexp = r.read(4).ok_or(())? as i32;
                let end = self.ch_end_bin[ch];
                let grp_size = 3usize << (str_val - 1);
                let ngrps = end.saturating_sub(1).div_ceil(grp_size);
                self.decode_exponents(r, str_val, ngrps, absexp, false, ch)?;
                let _gainrng = r.read(2).ok_or(())?;
            }
        }

        if lfeon && lfeexpstr != 0 {
            let absexp = r.read(4).ok_or(())? as i32;
            self.decode_exponents(r, 1, 2, absexp, false, 5)?;
        }

        if bamode && r.read_bool().ok_or(())? {
            self.sdcy = SLOW_DECAY[r.read(2).ok_or(())? as usize];
            self.fdcy = FAST_DECAY[r.read(2).ok_or(())? as usize];
            self.sgain = SLOW_GAIN[r.read(2).ok_or(())? as usize];
            self.dbpb = DB_PER_BIT[r.read(2).ok_or(())? as usize];
            self.floor = FLOOR_VAL[r.read(3).ok_or(())? as usize];
        }

        if snroffststr != 0 && r.read_bool().ok_or(())? {
            let csnroffst = r.read(6).ok_or(())? as i32;
            if snroffststr == 1 {
                let fsnroffst = r.read(4).ok_or(())? as i32;
                let off = (((csnroffst - 15) << 4) + fsnroffst) << 2;
                self.cpl_snr_offset = off;
                self.lfe_snr_offset = off;
                for ch in 0..fbw_ch {
                    self.snr_offset[ch] = off;
                }
            } else {
                if self.cpl_in_use {
                    let fsnroffst = r.read(4).ok_or(())? as i32;
                    self.cpl_snr_offset = (((csnroffst - 15) << 4) + fsnroffst) << 2;
                }
                for ch in 0..fbw_ch {
                    let fsnroffst = r.read(4).ok_or(())? as i32;
                    self.snr_offset[ch] = (((csnroffst - 15) << 4) + fsnroffst) << 2;
                }
                if lfeon {
                    let fsnroffst = r.read(4).ok_or(())? as i32;
                    self.lfe_snr_offset = (((csnroffst - 15) << 4) + fsnroffst) << 2;
                }
            }
        }

        self.run_bit_allocation(fscod, fbw_ch, lfeon);
        self.decode_mantissas(r, fbw_ch, lfeon)?;
        Ok(())
    }

    fn decode_exponents(
        &mut self,
        r: &mut BitReader<'_>,
        expstr: u8,
        ngrps: usize,
        absexp: i32,
        is_cpl: bool,
        ch: usize,
    ) -> Result<(), ()> {
        let step = 1usize << (expstr - 1);
        let target = if is_cpl {
            &mut self.cpl_exponents
        } else {
            &mut self.exponents[ch]
        };
        let mut prev = absexp;
        let mut bin = if is_cpl { self.cpl_start_bin } else { 1 };
        if !is_cpl {
            target[0] = absexp;
        }
        for _ in 0..ngrps {
            let g = r.read(7).ok_or(())? as i32;
            let d0 = (g / 25) - 2;
            let d1 = ((g % 25) / 5) - 2;
            let d2 = (g % 5) - 2;
            for d in [d0, d1, d2] {
                prev = (prev + d).clamp(0, 24);
                for _ in 0..step {
                    if bin < MAX_BINS {
                        target[bin] = prev;
                        bin += 1;
                    }
                }
            }
        }
        Ok(())
    }

    fn run_bit_allocation(&mut self, fscod: usize, fbw_ch: usize, lfeon: bool) {
        for ch in 0..fbw_ch {
            let end = self.ch_end_bin[ch].min(MAX_BINS);
            compute_bap(
                &self.exponents[ch],
                0,
                end,
                fscod,
                self.snr_offset[ch],
                self.fgain[ch],
                self.sdcy,
                self.fdcy,
                self.sgain,
                self.dbpb,
                self.floor,
                &mut self.bap[ch],
            );
        }
        if self.cpl_in_use {
            compute_bap(
                &self.cpl_exponents,
                self.cpl_start_bin,
                self.cpl_end_bin.min(MAX_BINS),
                fscod,
                self.cpl_snr_offset,
                self.cpl_fgain,
                self.sdcy,
                self.fdcy,
                self.sgain,
                self.dbpb,
                self.floor,
                &mut self.cpl_bap,
            );
        }
        if lfeon {
            compute_bap(
                &self.exponents[5],
                0,
                7,
                fscod,
                self.lfe_snr_offset,
                self.lfe_fgain,
                self.sdcy,
                self.fdcy,
                self.sgain,
                self.dbpb,
                self.floor,
                &mut self.bap[5],
            );
        }
    }

    fn next_dither(&mut self) -> f32 {
        self.prng_state = self
            .prng_state
            .wrapping_mul(1664525)
            .wrapping_add(1013904223);
        let signed = (self.prng_state as i32) >> 16;
        (signed as f32) * (0.70710677 / 32768.0)
    }

    fn decode_mantissas(
        &mut self,
        r: &mut BitReader<'_>,
        fbw_ch: usize,
        _lfeon: bool,
    ) -> Result<(), ()> {
        let mut coeffs = [[0.0f32; MAX_BINS]; MAX_CHANNELS];
        let mut grp3 = [0.0f32; 3];
        let mut grp3_idx = 3usize;
        let mut grp5 = [0.0f32; 3];
        let mut grp5_idx = 3usize;
        let mut grp11 = [0.0f32; 2];
        let mut grp11_idx = 2usize;

        for ch in 0..fbw_ch {
            let end = self.ch_end_bin[ch].min(MAX_BINS);
            for bin in 0..end {
                let bap = self.bap[ch][bin];
                let mant = match bap {
                    0 => {
                        if self.dith_flags[ch] {
                            self.next_dither()
                        } else {
                            0.0
                        }
                    }
                    1 => {
                        if grp3_idx >= 3 {
                            let c = r.read(5).unwrap_or(13);
                            grp3 = ungroup_3(c);
                            grp3_idx = 0;
                        }
                        let v = grp3[grp3_idx];
                        grp3_idx += 1;
                        v
                    }
                    2 => {
                        if grp5_idx >= 3 {
                            let c = r.read(7).unwrap_or(62);
                            grp5 = ungroup_5(c);
                            grp5_idx = 0;
                        }
                        let v = grp5[grp5_idx];
                        grp5_idx += 1;
                        v
                    }
                    4 => {
                        if grp11_idx >= 2 {
                            let c = r.read(7).unwrap_or(60);
                            grp11 = ungroup_11(c);
                            grp11_idx = 0;
                        }
                        let v = grp11[grp11_idx];
                        grp11_idx += 1;
                        v
                    }
                    3 => {
                        let c = r.read(3).unwrap_or(3) as i32;
                        symmetric_dequant(3, c)
                    }
                    5 => {
                        let c = r.read(4).unwrap_or(7) as i32;
                        symmetric_dequant(5, c)
                    }
                    6..=15 => {
                        let bits = QUANT_BITS[bap as usize] as usize;
                        let c = r.read_signed(bits).unwrap_or(0);
                        symmetric_dequant(bap, c)
                    }
                    _ => 0.0,
                };
                let exp = self.exponents[ch][bin];
                coeffs[ch][bin] = mant * 2.0f32.powi(-exp);
            }
        }

        if self.cpl_in_use {
            let mut cpl_coeffs = [0.0f32; MAX_BINS];
            for bin in self.cpl_start_bin..self.cpl_end_bin.min(MAX_BINS) {
                let bap = self.cpl_bap[bin];
                let mant = if (6..=15).contains(&bap) {
                    let bits = QUANT_BITS[bap as usize] as usize;
                    symmetric_dequant(bap, r.read_signed(bits).unwrap_or(0))
                } else if bap == 0 {
                    self.next_dither()
                } else {
                    0.0
                };
                cpl_coeffs[bin] = mant * 2.0f32.powi(-self.cpl_exponents[bin]);
            }
            for ch in 0..fbw_ch {
                if !self.ch_in_cpl[ch] {
                    continue;
                }
                for (b_idx, _) in CPL_BAND_SIZES.iter().enumerate() {
                    let b_start = self.cpl_start_bin + b_idx * 12;
                    let b_end = (b_start + 12).min(self.cpl_end_bin).min(MAX_BINS);
                    if b_start >= b_end {
                        break;
                    }
                    let mut coord = self.cpl_coords[ch][b_idx.min(17)];
                    if ch == 1 && self.phase_flags[b_idx.min(17)] {
                        coord = -coord;
                    }
                    for bin in b_start..b_end {
                        coeffs[ch][bin] = cpl_coeffs[bin] * coord;
                    }
                }
            }
        }

        if fbw_ch == 2 {
            const REMAT_BOUNDS: [(usize, usize); 4] = [(13, 25), (25, 37), (37, 61), (61, 253)];
            for (i, &(lo, hi)) in REMAT_BOUNDS.iter().enumerate() {
                if self.remat_flags[i] {
                    let end = hi
                        .min(self.ch_end_bin[0])
                        .min(self.ch_end_bin[1])
                        .min(MAX_BINS);
                    for bin in lo..end {
                        let l = coeffs[0][bin];
                        let r_val = coeffs[1][bin];
                        coeffs[0][bin] = l + r_val;
                        coeffs[1][bin] = l - r_val;
                    }
                }
            }
        }

        for ch in 0..fbw_ch {
            self.imdct_and_overlap(ch, &coeffs[ch]);
        }
        Ok(())
    }

    fn imdct_and_overlap(&mut self, ch: usize, coeffs: &[f32; MAX_BINS]) {
        let mut re = [0.0f32; 128];
        let mut im = [0.0f32; 128];
        for k in 0..128 {
            let x0 = coeffs[2 * k];
            let x1 = coeffs[255 - 2 * k];
            let c = self.cos_twiddle[k];
            let s = self.sin_twiddle[k];
            re[k] = -x0 * c - x1 * s;
            im[k] = -x0 * s + x1 * c;
        }
        fft_128(&mut re, &mut im);

        let mut time = [0.0f32; 512];
        for k in 0..128 {
            let c = self.cos_twiddle[k];
            let s = self.sin_twiddle[k];
            let yr = re[k] * c - im[k] * s;
            let yi = re[k] * s + im[k] * c;
            time[2 * k] = -yi;
            time[255 - 2 * k] = yr;
            time[256 + 2 * k] = yr;
            time[511 - 2 * k] = yi;
        }

        for i in 0..BLOCK_SAMPLES {
            let sample = time[i] * self.window[i] + self.overlap[ch][i];
            self.overlap[ch][i] = time[256 + i] * self.window[256 + i];
            self.block_out[ch][i] = sample;
        }
    }

    fn render_block_to_stereo(
        &mut self,
        _fbw_ch: usize,
        acmod: usize,
        cmixlev: f32,
        surmixlev: f32,
        out: &mut Vec<f32>,
    ) {
        let norm = match acmod {
            0..=2 => 1.0f32,
            3 | 4 => 1.0 / (1.0 + cmixlev.max(surmixlev)),
            5 | 6 => 1.0 / (1.0 + cmixlev + surmixlev),
            _ => 1.0 / (1.0 + cmixlev + surmixlev),
        };
        for i in 0..BLOCK_SAMPLES {
            let (l, r) = match acmod {
                0 => (self.block_out[0][i], self.block_out[1][i]),
                1 => {
                    let m = self.block_out[0][i] * 0.707_106_77;
                    (m, m)
                }
                2 => (self.block_out[0][i], self.block_out[1][i]),
                3 => (
                    self.block_out[0][i] + cmixlev * self.block_out[1][i],
                    self.block_out[2][i] + cmixlev * self.block_out[1][i],
                ),
                4 => (
                    self.block_out[0][i] + surmixlev * self.block_out[2][i],
                    self.block_out[1][i] - surmixlev * self.block_out[2][i],
                ),
                5 => (
                    self.block_out[0][i]
                        + cmixlev * self.block_out[1][i]
                        + surmixlev * self.block_out[3][i],
                    self.block_out[2][i] + cmixlev * self.block_out[1][i]
                        - surmixlev * self.block_out[3][i],
                ),
                6 => (
                    self.block_out[0][i] + surmixlev * self.block_out[2][i],
                    self.block_out[1][i] + surmixlev * self.block_out[3][i],
                ),
                _ => (
                    self.block_out[0][i]
                        + cmixlev * self.block_out[1][i]
                        + surmixlev * self.block_out[3][i],
                    self.block_out[2][i]
                        + cmixlev * self.block_out[1][i]
                        + surmixlev * self.block_out[4][i],
                ),
            };
            out.push((l * norm).clamp(-1.0, 1.0));
            out.push((r * norm).clamp(-1.0, 1.0));
        }
    }
}

pub fn extract_fmp4_audio_samples(bytes: &[u8]) -> Result<Vec<Vec<u8>>, PlaybackError> {
    let mut default_sample_size = 0u32;
    let mut pos = 0usize;
    let mut samples = Vec::new();
    let mut pending_sizes: Vec<u32> = Vec::new();

    while pos + 8 <= bytes.len() {
        let size32 =
            u32::from_be_bytes([bytes[pos], bytes[pos + 1], bytes[pos + 2], bytes[pos + 3]])
                as usize;
        let fourcc = &bytes[pos + 4..pos + 8];
        let (hdr, box_size) = if size32 == 1 && pos + 16 <= bytes.len() {
            let s64 = u64::from_be_bytes(bytes[pos + 8..pos + 16].try_into().unwrap()) as usize;
            (16, s64)
        } else if size32 == 0 {
            (8, bytes.len() - pos)
        } else {
            (8, size32)
        };
        if box_size < hdr || pos + box_size > bytes.len() {
            break;
        }
        if fourcc == b"moov" {
            find_trex_default_size(&bytes[pos + hdr..pos + box_size], &mut default_sample_size);
        } else if fourcc == b"moof" {
            pending_sizes.clear();
            collect_trun_sizes(
                &bytes[pos + hdr..pos + box_size],
                default_sample_size,
                &mut pending_sizes,
            );
        } else if fourcc == b"mdat" {
            let mut mpos = pos + hdr;
            let mend = pos + box_size;
            for &sz in &pending_sizes {
                let sz = sz as usize;
                if sz == 0 || mpos + sz > mend {
                    break;
                }
                samples.push(bytes[mpos..mpos + sz].to_vec());
                mpos += sz;
            }
            pending_sizes.clear();
        }
        pos += box_size;
    }

    if samples.is_empty() {
        return Err(PlaybackError::Decode(
            "no fMP4 audio samples extracted from moof/mdat".into(),
        ));
    }
    Ok(samples)
}

fn find_trex_default_size(buf: &[u8], default_size: &mut u32) {
    let mut pos = 0usize;
    while pos + 8 <= buf.len() {
        let size =
            u32::from_be_bytes([buf[pos], buf[pos + 1], buf[pos + 2], buf[pos + 3]]) as usize;
        let fourcc = &buf[pos + 4..pos + 8];
        if size < 8 || pos + size > buf.len() {
            break;
        }
        if fourcc == b"trex" && size >= 28 {
            *default_size =
                u32::from_be_bytes([buf[pos + 20], buf[pos + 21], buf[pos + 22], buf[pos + 23]]);
        } else if matches!(fourcc, b"mvex") {
            find_trex_default_size(&buf[pos + 8..pos + size], default_size);
        }
        pos += size;
    }
}

fn collect_trun_sizes(buf: &[u8], trex_default: u32, out: &mut Vec<u32>) {
    let mut pos = 0usize;
    let mut tfhd_default_size = trex_default;
    while pos + 8 <= buf.len() {
        let size =
            u32::from_be_bytes([buf[pos], buf[pos + 1], buf[pos + 2], buf[pos + 3]]) as usize;
        let fourcc = &buf[pos + 4..pos + 8];
        if size < 8 || pos + size > buf.len() {
            break;
        }
        if fourcc == b"traf" {
            collect_trun_sizes(&buf[pos + 8..pos + size], trex_default, out);
        } else if fourcc == b"tfhd" && size >= 16 {
            let flags = u32::from_be_bytes([0, buf[pos + 9], buf[pos + 10], buf[pos + 11]]);
            let mut off = pos + 16;
            if flags & 0x01 != 0 {
                off += 8;
            }
            if flags & 0x02 != 0 {
                off += 4;
            }
            if flags & 0x08 != 0 {
                off += 4;
            }
            if flags & 0x10 != 0 && off + 4 <= pos + size {
                tfhd_default_size =
                    u32::from_be_bytes([buf[off], buf[off + 1], buf[off + 2], buf[off + 3]]);
            }
        } else if fourcc == b"trun" && size >= 16 {
            let flags = u32::from_be_bytes([0, buf[pos + 9], buf[pos + 10], buf[pos + 11]]);
            let count =
                u32::from_be_bytes([buf[pos + 12], buf[pos + 13], buf[pos + 14], buf[pos + 15]])
                    as usize;
            let mut off = pos + 16;
            if flags & 0x01 != 0 {
                off += 4;
            }
            if flags & 0x04 != 0 {
                off += 4;
            }
            for _ in 0..count {
                if flags & 0x100 != 0 {
                    off += 4;
                }
                let s_size = if flags & 0x200 != 0 && off + 4 <= pos + size {
                    let v =
                        u32::from_be_bytes([buf[off], buf[off + 1], buf[off + 2], buf[off + 3]]);
                    off += 4;
                    v
                } else {
                    tfhd_default_size
                };
                if flags & 0x400 != 0 {
                    off += 4;
                }
                if flags & 0x800 != 0 {
                    off += 4;
                }
                out.push(s_size);
            }
        }
        pos += size;
    }
}

fn compute_bap(
    exps: &[i32; MAX_BINS],
    start: usize,
    end: usize,
    fscod: usize,
    snr_offset: i32,
    fgain: i32,
    sdcy: i32,
    fdcy: i32,
    sgain: i32,
    dbpb: i32,
    floor: i32,
    bap_out: &mut [u8; MAX_BINS],
) {
    if start >= end {
        return;
    }
    let mut psd = [0i32; MAX_BINS];
    for bin in start..end {
        psd[bin] = (3072 - (exps[bin] << 7)).max(0);
    }
    let mut fastleak = psd[start] - fgain;
    let mut slowleak = psd[start] - sgain;
    let mut bin = start;
    let mut band = 0usize;
    while bin < end && band < BND_TAB.len() {
        let b_size = BND_TAB[band];
        let b_end = (bin + b_size).min(end);
        let mut lowcomp = 0i32;
        if band < 7 {
            lowcomp = 384;
        }
        let mut bnd_psd = psd[bin];
        for k in (bin + 1)..b_end {
            bnd_psd = bnd_psd.max(psd[k]) + 16;
        }
        fastleak = (fastleak - fdcy).max(bnd_psd - fgain);
        slowleak = (slowleak - sdcy).max(bnd_psd - sgain);
        let excite = (fastleak - lowcomp).max(slowleak);
        let mask = excite.max(HTH_TAB[fscod][band]).saturating_sub(floor);
        for k in bin..b_end {
            let mut address = (psd[k] - mask) >> 5;
            address = (address + snr_offset + dbpb).clamp(0, 63);
            bap_out[k] = BAP_TAB[address as usize];
        }
        bin = b_end;
        band += 1;
    }
}

fn fft_128(re: &mut [f32; 128], im: &mut [f32; 128]) {
    let mut j = 0usize;
    for i in 1..128 {
        let mut bit = 64usize;
        while (j & bit) != 0 {
            j ^= bit;
            bit >>= 1;
        }
        j ^= bit;
        if i < j {
            re.swap(i, j);
            im.swap(i, j);
        }
    }
    let mut len = 2usize;
    while len <= 128 {
        let half = len / 2;
        let angle_step = -2.0 * PI / (len as f32);
        for start in (0..128).step_by(len) {
            for k in 0..half {
                let angle = angle_step * (k as f32);
                let wr = angle.cos();
                let wi = angle.sin();
                let i1 = start + k;
                let i2 = i1 + half;
                let tr = wr * re[i2] - wi * im[i2];
                let ti = wr * im[i2] + wi * re[i2];
                re[i2] = re[i1] - tr;
                im[i2] = im[i1] - ti;
                re[i1] += tr;
                im[i1] += ti;
            }
        }
        len <<= 1;
    }
}

fn bessel_i0(x: f64) -> f64 {
    let mut sum = 1.0f64;
    let mut term = 1.0f64;
    let y = (x * x) * 0.25;
    for k in 1..=25 {
        term *= y / ((k * k) as f64);
        sum += term;
        if term < 1e-12 * sum {
            break;
        }
    }
    sum
}

#[cfg(target_os = "macos")]
mod macos_dolby {
    use crate::traits::PlaybackError;
    use std::ffi::c_void;
    use std::ptr;

    #[repr(C)]
    #[derive(Clone, Copy)]
    struct AudioStreamBasicDescription {
        m_sample_rate: f64,
        m_format_id: u32,
        m_format_flags: u32,
        m_bytes_per_packet: u32,
        m_frames_per_packet: u32,
        m_bytes_per_frame: u32,
        m_channels_per_frame: u32,
        m_bits_per_channel: u32,
        m_reserved: u32,
    }

    #[repr(C)]
    struct AudioBuffer {
        m_number_channels: u32,
        m_data_byte_size: u32,
        m_data: *mut c_void,
    }

    #[repr(C)]
    struct AudioBufferList {
        m_number_buffers: u32,
        m_buffers: [AudioBuffer; 1],
    }

    #[repr(C)]
    #[derive(Clone, Copy)]
    struct AudioStreamPacketDescription {
        m_start_offset: i64,
        m_variable_frames_in_packet: u32,
        m_data_byte_size: u32,
    }

    type AudioConverterRef = *mut c_void;
    type OSStatus = i32;
    type AudioConverterComplexInputDataProc = unsafe extern "C" fn(
        in_audio_converter: AudioConverterRef,
        io_number_data_packets: *mut u32,
        io_data: *mut AudioBufferList,
        out_data_packet_description: *mut *mut AudioStreamPacketDescription,
        in_user_data: *mut c_void,
    ) -> OSStatus;

    #[link(name = "AudioToolbox", kind = "framework")]
    unsafe extern "C" {
        fn AudioConverterNew(
            in_source_format: *const AudioStreamBasicDescription,
            in_destination_format: *const AudioStreamBasicDescription,
            out_audio_converter: *mut AudioConverterRef,
        ) -> OSStatus;
        fn AudioConverterDispose(in_audio_converter: AudioConverterRef) -> OSStatus;
        fn AudioConverterReset(in_audio_converter: AudioConverterRef) -> OSStatus;
        fn AudioConverterFillComplexBuffer(
            in_audio_converter: AudioConverterRef,
            in_input_data_proc: AudioConverterComplexInputDataProc,
            in_input_data_proc_user_data: *mut c_void,
            io_output_data_packet_size: *mut u32,
            out_output_data: *mut AudioBufferList,
            out_packet_description: *mut AudioStreamPacketDescription,
        ) -> OSStatus;
    }

    pub struct AudioToolboxDolbyDecoder {
        converter: AudioConverterRef,
        is_eac3: bool,
        sample_rate: u32,
        #[allow(dead_code)]
        in_channels: u32,
        #[allow(dead_code)]
        frames_per_packet: u32,
    }

    unsafe impl Send for AudioToolboxDolbyDecoder {}

    impl Drop for AudioToolboxDolbyDecoder {
        fn drop(&mut self) {
            if !self.converter.is_null() {
                unsafe {
                    let _ = AudioConverterDispose(self.converter);
                }
            }
        }
    }

    impl AudioToolboxDolbyDecoder {
        fn new(
            is_eac3: bool,
            sample_rate: u32,
            in_channels: u32,
            frames_per_packet: u32,
        ) -> Result<Self, PlaybackError> {
            let format_id = if is_eac3 {
                u32::from_be_bytes(*b"ec-3")
            } else {
                u32::from_be_bytes(*b"ac-3")
            };
            let src_desc = AudioStreamBasicDescription {
                m_sample_rate: f64::from(sample_rate),
                m_format_id: format_id,
                m_format_flags: 0,
                m_bytes_per_packet: 0,
                m_frames_per_packet: frames_per_packet,
                m_bytes_per_frame: 0,
                m_channels_per_frame: in_channels,
                m_bits_per_channel: 0,
                m_reserved: 0,
            };
            let dst_desc = AudioStreamBasicDescription {
                m_sample_rate: f64::from(sample_rate),
                m_format_id: u32::from_be_bytes(*b"lpcm"),
                m_format_flags: 1 | 8,
                m_bytes_per_packet: 8,
                m_frames_per_packet: 1,
                m_bytes_per_frame: 8,
                m_channels_per_frame: 2,
                m_bits_per_channel: 32,
                m_reserved: 0,
            };
            let mut converter: AudioConverterRef = ptr::null_mut();
            let status = unsafe { AudioConverterNew(&src_desc, &dst_desc, &mut converter) };
            if status != 0 || converter.is_null() {
                return Err(PlaybackError::Decode(format!(
                    "AudioConverterNew failed for Dolby (OSStatus={status})"
                )));
            }
            Ok(Self {
                converter,
                is_eac3,
                sample_rate,
                in_channels,
                frames_per_packet,
            })
        }

        pub fn reset(&mut self) {
            if !self.converter.is_null() {
                unsafe {
                    let _ = AudioConverterReset(self.converter);
                }
            }
        }
    }

    struct InputPacketCtx {
        data: *const u8,
        len: u32,
        pkt_desc: AudioStreamPacketDescription,
        consumed: bool,
    }

    unsafe extern "C" fn input_data_proc(
        _conv: AudioConverterRef,
        io_number_data_packets: *mut u32,
        io_data: *mut AudioBufferList,
        out_data_packet_description: *mut *mut AudioStreamPacketDescription,
        in_user_data: *mut c_void,
    ) -> OSStatus {
        let ctx = unsafe { &mut *(in_user_data as *mut InputPacketCtx) };
        if ctx.consumed {
            unsafe {
                *io_number_data_packets = 0;
                (*io_data).m_buffers[0].m_data = ptr::null_mut();
                (*io_data).m_buffers[0].m_data_byte_size = 0;
            }
            return 1;
        }
        ctx.consumed = true;
        unsafe {
            *io_number_data_packets = 1;
            (*io_data).m_buffers[0].m_number_channels = 1;
            (*io_data).m_buffers[0].m_data = ctx.data as *mut c_void;
            (*io_data).m_buffers[0].m_data_byte_size = ctx.len;
            if !out_data_packet_description.is_null() {
                *out_data_packet_description = &mut ctx.pkt_desc;
            }
        }
        0
    }

    pub fn decode_frame(
        slot: &mut Option<AudioToolboxDolbyDecoder>,
        frame: &[u8],
        is_eac3: bool,
        sample_rate: u32,
        in_channels: u32,
        frames_per_packet: u32,
    ) -> Result<Vec<f32>, PlaybackError> {
        let needs_recreate = match slot {
            Some(d) => d.is_eac3 != is_eac3 || d.sample_rate != sample_rate,
            None => true,
        };
        if needs_recreate {
            *slot = Some(AudioToolboxDolbyDecoder::new(
                is_eac3,
                sample_rate,
                in_channels,
                frames_per_packet,
            )?);
        }
        let dec = slot.as_mut().unwrap();
        let mut all_samples = Vec::with_capacity((frames_per_packet as usize) * 2);
        let mut ctx = InputPacketCtx {
            data: frame.as_ptr(),
            len: frame.len() as u32,
            pkt_desc: AudioStreamPacketDescription {
                m_start_offset: 0,
                m_variable_frames_in_packet: 0,
                m_data_byte_size: frame.len() as u32,
            },
            consumed: false,
        };
        let chunk_frames = frames_per_packet.max(1536);
        let mut chunk = vec![0.0f32; (chunk_frames as usize) * 2];
        loop {
            let mut io_packets = chunk_frames;
            let mut out_list = AudioBufferList {
                m_number_buffers: 1,
                m_buffers: [AudioBuffer {
                    m_number_channels: 2,
                    m_data_byte_size: (chunk.len() * std::mem::size_of::<f32>()) as u32,
                    m_data: chunk.as_mut_ptr() as *mut c_void,
                }],
            };
            let status = unsafe {
                AudioConverterFillComplexBuffer(
                    dec.converter,
                    input_data_proc,
                    (&mut ctx as *mut InputPacketCtx) as *mut c_void,
                    &mut io_packets,
                    &mut out_list,
                    ptr::null_mut(),
                )
            };
            if status != 0 && status != 1 {
                return Err(PlaybackError::Decode(format!(
                    "AudioConverterFillComplexBuffer failed (OSStatus={status})"
                )));
            }
            if io_packets > 0 {
                all_samples.extend_from_slice(&chunk[..(io_packets as usize) * 2]);
            }
            if ctx.consumed && (status == 1 || io_packets == 0) {
                break;
            }
        }
        Ok(all_samples)
    }
}
