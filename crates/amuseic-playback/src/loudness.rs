//! Backdrop loudness, from yourLyrics' C++ analyzer.
//!
//! The analyzer itself (`vendor/loudness-common/analyzer.h`) is yourLyrics'
//! own and is compiled through `loudness_ffi.cpp`, so a kick produces the same
//! low / mid / high / overall numbers here as it does there. This module owns
//! the parts yourLyrics keeps on the JavaScript side of its pipeline:
//!
//! * the freshness rule (`kMaxSampleAgeMs` in `loudness.js`): a sample older
//!   than 200 ms is not believed, so a paused or dead source reads as silence
//!   instead of holding the backdrop at its last, loudest value;
//! * the lane conversion of `renderer.js` (`loudnessLane`): `level * gain /
//!   0.25`, clamped to 1, with `!(level > 0)` rejecting NaN and negatives.
//!
//! The audio callback publishes into lock-free atomics; any thread reads them.

use std::ffi::c_void;
use std::sync::OnceLock;
use std::sync::atomic::{AtomicU32, AtomicU64, Ordering};
use std::time::Instant;

unsafe extern "C" {
    fn yl_loudness_new() -> *mut c_void;
    fn yl_loudness_free(handle: *mut c_void);
    fn yl_loudness_ingest_mono(
        handle: *mut c_void,
        frames: *const f32,
        count: usize,
        rate: f64,
    ) -> u32;
    fn yl_loudness_latest(handle: *const c_void, out: *mut f32);
    fn yl_loudness_band_count() -> u32;
    fn yl_loudness_bands(handle: *const c_void, out: *mut f32);
}

/// How old a sample may be before it stops being believed (`kMaxSampleAgeMs`).
pub const MAX_SAMPLE_AGE_MS: u64 = 200;

/// yourLyrics' neutral pulse gain: at this gain the analyzer's own 0..1 levels
/// reach the backdrop untouched (`backdropPulseGain` in `renderer.js`).
pub const BACKDROP_PULSE_GAIN: f64 = 0.25;

/// One analysis block: the four lanes, each 0..1.
#[derive(Debug, Clone, Copy, Default, PartialEq)]
pub struct Lanes {
    pub low: f32,
    pub mid: f32,
    pub high: f32,
    pub overall: f32,
}

impl Lanes {
    pub const SILENT: Lanes = Lanes {
        low: 0.0,
        mid: 0.0,
        high: 0.0,
        overall: 0.0,
    };
}

/// Safe owner of the C++ analyzer. One per output stream.
pub struct LoudnessAnalyzer {
    raw: *mut c_void,
}

// The handle is only ever used from the thread that owns the analyzer.
unsafe impl Send for LoudnessAnalyzer {}

impl LoudnessAnalyzer {
    pub fn new() -> Self {
        // Start the shared clock here so the audio thread never initialises it.
        let _ = clock();
        let raw = unsafe { yl_loudness_new() };
        assert!(!raw.is_null(), "yl_loudness_new returned null");
        Self { raw }
    }

    /// Feeds mono samples at `rate` Hz. Returns the latest lanes when at least
    /// one analysis block finished during the call.
    pub fn ingest_mono(&mut self, frames: &[f32], rate: f64) -> Option<Lanes> {
        if frames.is_empty() || !(rate > 0.0) {
            return None;
        }
        let blocks =
            unsafe { yl_loudness_ingest_mono(self.raw, frames.as_ptr(), frames.len(), rate) };
        (blocks > 0).then(|| self.latest())
    }

    pub fn latest(&self) -> Lanes {
        let mut out = [0.0_f32; 4];
        unsafe { yl_loudness_latest(self.raw, out.as_mut_ptr()) };
        Lanes {
            low: out[0],
            mid: out[1],
            high: out[2],
            overall: out[3],
        }
    }

    /// The 48 smoothed band levels of the latest block.
    pub fn bands(&self) -> Vec<f32> {
        let n = unsafe { yl_loudness_band_count() } as usize;
        let mut out = vec![0.0_f32; n];
        unsafe { yl_loudness_bands(self.raw, out.as_mut_ptr()) };
        out
    }
}

impl Default for LoudnessAnalyzer {
    fn default() -> Self {
        Self::new()
    }
}

impl Drop for LoudnessAnalyzer {
    fn drop(&mut self) {
        unsafe { yl_loudness_free(self.raw) };
    }
}

fn clock() -> &'static Instant {
    static START: OnceLock<Instant> = OnceLock::new();
    START.get_or_init(Instant::now)
}

fn now_ns() -> u64 {
    // +1 so a stamp of 0 can only mean "never published".
    clock().elapsed().as_nanos() as u64 + 1
}

struct Shared {
    low: AtomicU32,
    mid: AtomicU32,
    high: AtomicU32,
    overall: AtomicU32,
    stamp_ns: AtomicU64,
}

static SHARED: Shared = Shared {
    low: AtomicU32::new(0),
    mid: AtomicU32::new(0),
    high: AtomicU32::new(0),
    overall: AtomicU32::new(0),
    stamp_ns: AtomicU64::new(0),
};

/// Publishes the latest block (audio thread; lock-free, allocation-free).
pub fn publish(lanes: Lanes) {
    SHARED.low.store(lanes.low.to_bits(), Ordering::Relaxed);
    SHARED.mid.store(lanes.mid.to_bits(), Ordering::Relaxed);
    SHARED.high.store(lanes.high.to_bits(), Ordering::Relaxed);
    SHARED
        .overall
        .store(lanes.overall.to_bits(), Ordering::Relaxed);
    SHARED.stamp_ns.store(now_ns(), Ordering::Release);
}

/// Forgets the published sample, e.g. when the output stream is torn down.
pub fn clear() {
    SHARED.stamp_ns.store(0, Ordering::Release);
}

/// The freshest lanes, or silence when the last block is older than
/// [`MAX_SAMPLE_AGE_MS`] (or nothing was ever published).
pub fn latest_fresh() -> Lanes {
    let stamp = SHARED.stamp_ns.load(Ordering::Acquire);
    if stamp == 0 {
        return Lanes::SILENT;
    }
    let age_ns = now_ns().saturating_sub(stamp);
    if age_ns > MAX_SAMPLE_AGE_MS * 1_000_000 {
        return Lanes::SILENT;
    }
    Lanes {
        low: f32::from_bits(SHARED.low.load(Ordering::Relaxed)),
        mid: f32::from_bits(SHARED.mid.load(Ordering::Relaxed)),
        high: f32::from_bits(SHARED.high.load(Ordering::Relaxed)),
        overall: f32::from_bits(SHARED.overall.load(Ordering::Relaxed)),
    }
}

/// yourLyrics' `loudnessLane`: `level * gain / 0.25`, clamped to 1. The
/// `!(level > 0)` form rejects NaN and negatives in one test.
pub fn lane(level: f64, gain: f64) -> f64 {
    if !(level > 0.0) {
        return 0.0;
    }
    let gain = if gain.is_finite() && gain >= 0.0 {
        gain
    } else {
        BACKDROP_PULSE_GAIN
    };
    let energy = level * gain / BACKDROP_PULSE_GAIN;
    if energy > 1.0 { 1.0 } else { energy }
}

/// The four lanes as the background wants them: `[low, mid, high, overall]`.
pub fn backdrop_energy(lanes: Lanes, gain: f64) -> [f64; 4] {
    [
        lane(f64::from(lanes.low), gain),
        lane(f64::from(lanes.mid), gain),
        lane(f64::from(lanes.high), gain),
        lane(f64::from(lanes.overall), gain),
    ]
}

/// [`backdrop_energy`] of [`latest_fresh`] at the neutral gain.
pub fn current_backdrop_energy() -> [f64; 4] {
    backdrop_energy(latest_fresh(), BACKDROP_PULSE_GAIN)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sine(freq: f32, rate: f32, n: usize, amp: f32) -> Vec<f32> {
        (0..n)
            .map(|i| amp * (2.0 * std::f32::consts::PI * freq * i as f32 / rate).sin())
            .collect()
    }

    #[test]
    fn silence_reads_zero() {
        let mut a = LoudnessAnalyzer::new();
        let got = a.ingest_mono(&vec![0.0; 8192], 48_000.0).expect("blocks");
        assert_eq!(got, Lanes::SILENT);
    }

    #[test]
    fn bass_lands_in_low_and_treble_in_high() {
        let mut a = LoudnessAnalyzer::new();
        let low = a
            .ingest_mono(&sine(80.0, 48_000.0, 16_384, 0.8), 48_000.0)
            .unwrap();
        assert!(low.low > low.mid && low.low > low.high, "{low:?}");

        let mut b = LoudnessAnalyzer::new();
        let high = b
            .ingest_mono(&sine(9_000.0, 48_000.0, 16_384, 0.8), 48_000.0)
            .unwrap();
        assert!(high.high > high.low && high.high > high.mid, "{high:?}");
    }

    #[test]
    fn overall_is_the_050_035_015_mixture() {
        let mut a = LoudnessAnalyzer::new();
        let l = a
            .ingest_mono(&sine(200.0, 44_100.0, 16_384, 0.5), 44_100.0)
            .unwrap();
        let want = l.low * 0.5 + l.mid * 0.35 + l.high * 0.15;
        assert!((l.overall - want).abs() < 1e-6, "{l:?} want {want}");
    }

    #[test]
    fn release_is_slow_attack_is_instant() {
        let mut a = LoudnessAnalyzer::new();
        let loud = a
            .ingest_mono(&sine(60.0, 48_000.0, 8_192, 0.9), 48_000.0)
            .unwrap();
        // 512 silent frames is one hop: the window still holds most of the tone.
        let after = a.ingest_mono(&vec![0.0; 8_192], 48_000.0).unwrap();
        assert!(after.low < loud.low);
        let quiet = a.ingest_mono(&vec![0.0; 48_000], 48_000.0).unwrap();
        assert!(quiet.low < after.low);
    }

    #[test]
    fn bands_match_the_header_count() {
        let a = LoudnessAnalyzer::new();
        assert_eq!(a.bands().len(), 48);
    }

    #[test]
    fn lane_matches_loudness_lane() {
        assert_eq!(lane(f64::NAN, 0.25), 0.0);
        assert_eq!(lane(-0.3, 0.25), 0.0);
        assert_eq!(lane(0.0, 0.25), 0.0);
        assert!((lane(0.4, 0.25) - 0.4).abs() < 1e-12);
        assert_eq!(lane(0.9, 0.5), 1.0);
        assert!((lane(0.2, 0.125) - 0.1).abs() < 1e-12);
        assert_eq!(lane(0.5, 0.0), 0.0);
    }

    #[test]
    fn stale_samples_read_as_silence() {
        clear();
        assert_eq!(latest_fresh(), Lanes::SILENT);
        publish(Lanes {
            low: 0.5,
            mid: 0.25,
            high: 0.1,
            overall: 0.4,
        });
        assert_eq!(latest_fresh().low, 0.5);
        std::thread::sleep(std::time::Duration::from_millis(MAX_SAMPLE_AGE_MS + 60));
        assert_eq!(latest_fresh(), Lanes::SILENT);
        clear();
    }
}
