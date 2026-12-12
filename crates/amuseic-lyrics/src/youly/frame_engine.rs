use std::collections::{HashMap, HashSet};
use std::sync::Arc;

use serde::{Deserialize, Serialize};

use super::constants::{
    CSS_LYRICS_ELEVATION_EM, CSS_MASK_DIM_ALPHA, CSS_SPRING_ELEVATION_DURATION_MS,
    CSS_SWEEP_GRADIENT_WIDTH_EM, FILL_TO_END_DURATION_MS, GAP_ENDED_ANIM_DURATION_MS,
    SCROLL_UNLOCK_BASE_DURATION_MS, WORD_OFFSET_MS,
};
use super::easing::{SPRING_ELEVATION_TIMING_POINTS, cubic_bezier_y, eval_linear_easing};
use super::emphasis::{
    eval_emphasis_at_elapsed_ms, eval_emphasis_fall_em_at_snapshot, get_emphasis_params,
};
use super::gap::{
    GapRuntimeState, compute_gap_flip_anims, eval_gap_dots, eval_gap_ended_scale,
    eval_gap_loop_scale, plan_gap_changes,
};
use super::model::{
    AgentInfo, AssembledLyrics, FullAssembleOptions, LargerTextMode, RawLyricLine, TimedLine,
    TimedSyllable, assemble_timed_lines_full,
};
use super::scroll::{
    AdditiveFlipAnim, BgVocalToggleEvent, FlipEasing, LayoutShift, LineGeometry,
    ScrollAnimationPlan, ScrollContainerGeometry, ScrollMode, ScrollRuntime, SpringConfig,
    capture_scroll_snapshot, eval_line_scroll_translate_y, plan_animate_scroll,
};
use super::sweep::{
    MaskKeyframe, SweepWord, apply_spring_to_row_timeline, build_row_sweep_timeline,
    build_target_mask_frames, eval_mask_x_px, mask_static_window,
};
use super::sync_engine::{SyncState, update_lyrics_highlight_with_fade_durations};
use super::text_utils::resolve_wipe_rtl;

fn default_true() -> bool {
    true
}

fn is_false(v: &bool) -> bool {
    !*v
}

fn is_zero_f64(v: &f64) -> bool {
    *v == 0.0
}

fn is_empty_str(s: &str) -> bool {
    s.is_empty()
}

fn round_px(v: f64) -> f64 {
    let r = (v * 10.0).round() * 0.1;
    if r.abs() < 0.05 { 0.0 } else { r }
}

fn round_milli(v: f64) -> f64 {
    let r = (v * 1000.0).round() * 0.001;
    if r.abs() < 0.0005 { 0.0 } else { r }
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LoadLyricsInput {
    pub lines: Vec<RawLyricLine>,
    #[serde(default)]
    pub agents: HashMap<String, AgentInfo>,
    #[serde(default = "default_true")]
    pub word_by_word: bool,
    #[serde(default = "default_true")]
    pub bkg_overlap: bool,
    #[serde(default)]
    pub hide_phonetic_dup: bool,
    #[serde(default)]
    pub lightweight: bool,
    #[serde(default)]
    pub larger_text_mode: LargerTextMode,
}

#[derive(Debug, Clone, PartialEq)]
pub struct LoadLyricsResult {
    pub assembled_json: String,
    pub is_dual_side: bool,
    pub is_word_by_word: bool,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct MeasuredWordPayload {
    pub line_index: usize,
    pub word_index: usize,
    pub row_index: usize,
    pub row_x: f64,
    pub width: f64,
    #[serde(default)]
    pub wrap_width: f64,
    #[serde(default)]
    pub group_width: f64,
    pub padding: f64,
    pub gap_after: f64,
    pub row_container_width: f64,
    #[serde(default)]
    pub track: u8,
}

#[derive(Debug, Clone, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LineGeomPayload {
    pub offset_top: f64,
    pub offset_height: f64,
    #[serde(default)]
    pub bg_height: f64,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FrameCharEmphasis {
    pub tx_em: f64,
    pub ty_em: f64,
    pub scale: f64,
    pub glow_opacity: f64,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FrameWordEval {
    pub word_index: usize,
    pub track: u8,
    pub state: u8,
    pub mask_pos_x: f64,
    pub item_width: f64,
    pub fade_width: f64,
    pub dim_alpha: f64,
    #[serde(default, skip_serializing_if = "is_false")]
    pub rtl: bool,
    #[serde(default, skip_serializing_if = "is_zero_f64")]
    pub lift_em: f64,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub char_emphasis: Vec<FrameCharEmphasis>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FrameLineEval {
    pub index: usize,
    #[serde(default, skip_serializing_if = "is_false")]
    pub is_active: bool,
    #[serde(default, skip_serializing_if = "is_false")]
    pub is_catching_up: bool,
    #[serde(default, skip_serializing_if = "is_false")]
    pub is_no_fade: bool,
    #[serde(default, skip_serializing_if = "is_false")]
    pub is_past: bool,
    #[serde(default, skip_serializing_if = "is_empty_str")]
    pub position_class: String,
    #[serde(default, skip_serializing_if = "is_zero_f64")]
    pub scroll_translate_y: f64,
    #[serde(default, skip_serializing_if = "is_zero_f64")]
    pub bg_sibling_translate_y: f64,
    #[serde(default, skip_serializing_if = "is_false")]
    pub is_gap_open: bool,
    #[serde(default, skip_serializing_if = "is_zero_f64")]
    pub gap_opacity: f64,
    #[serde(default, skip_serializing_if = "is_zero_f64")]
    pub gap_loop_scale: f64,
    #[serde(default, skip_serializing_if = "is_zero_f64")]
    pub gap_ended_scale: f64,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub gap_dot_alphas: Vec<f64>,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub gap_dot_scales: Vec<f64>,
    #[serde(default, skip_serializing_if = "is_zero_f64")]
    pub bg_progress: f64,
    #[serde(default, skip_serializing_if = "is_zero_f64")]
    pub bg_opacity: f64,
    #[serde(default, skip_serializing_if = "is_false")]
    pub words_delta: bool,
    #[serde(default, skip_serializing_if = "is_false")]
    pub words_unchanged: bool,
    #[serde(default, skip_serializing_if = "Vec::is_empty")]
    pub words: Vec<FrameWordEval>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct FrameSnapshot {
    #[serde(default)]
    pub is_delta: bool,
    pub target_scroll_top: f64,
    pub scroll_mode: String,
    pub scroll_duration_ms: f64,
    pub primary_active_index: i32,
    pub is_dual_side: bool,
    pub is_mixed_direction: bool,
    pub is_word_by_word: bool,
    pub next_boundary_ms: f64,
    pub lines: Vec<FrameLineEval>,
}

#[derive(Debug, Clone)]
pub struct TickPlaybackResult {
    pub frame_json: String,
    pub has_frame_update: bool,
    pub target_scroll_top: f64,
    pub primary_active_index: i32,
}

#[derive(Debug, Clone)]
struct BgAnimState {
    start_wall_ms: f64,
    expanding: bool,
    start_progress: f64,
    start_opacity: f64,
    duration_ms: f64,
    peak_duration_ms: f64,
    spring_easing: Option<crate::youly::easing::SpringEasing>,
}

#[derive(Debug, Clone)]
struct DeactivatingLineState {
    deactivate_wall_ms: f64,
    word_clock_at_deact_ms: f64,
    catch_start_t_by_track: HashMap<u8, f64>,
    lift_at_deact_by_word: HashMap<(u8, usize), f64>,
    no_fade: bool,
    max_emphasis_end_ms: f64,
    has_elevated_syllables: bool,
}

struct CachedWordMask {
    word_index: usize,
    track: u8,
    track_start_ms: f64,
    track_end_ms: f64,
    syl_start_ms: f64,
    word_start_ms: f64,
    word_duration_ms: f64,
    is_growable: bool,
    char_index_offset: usize,
    syl_non_space_chars: usize,
    word_total_chars: usize,
    item_width: f64,
    fade_width: f64,
    rtl: bool,
    static_lo: f64,
    static_hi: f64,
    frames: Vec<MaskKeyframe>,
}

fn measured_syllable(line: &TimedLine, track: u8, word_index: usize) -> Option<&TimedSyllable> {
    if track == 2 {
        line.translit_syllables.get(word_index)
    } else {
        line.syllables.get(word_index)
    }
}

fn measured_word_rtl(line: &TimedLine, track: u8, word_index: usize) -> bool {
    let dir = if line.is_rtl { "rtl" } else { "ltr" };
    match measured_syllable(line, track, word_index) {
        Some(s) => {
            if track == 3 {
                let txt = s.romanized_text.as_deref().unwrap_or(&s.text);
                resolve_wipe_rtl(txt, dir)
            } else {
                resolve_wipe_rtl(&s.text, dir)
            }
        }
        None => line.is_rtl,
    }
}

pub fn normalize_row_x(row: &mut [MeasuredWordPayload], line: &TimedLine, track: u8) {
    if row.is_empty() {
        return;
    }
    let rtls: Vec<bool> = row
        .iter()
        .map(|w| measured_word_rtl(line, track, w.word_index))
        .collect();
    let row_rtl = rtls[0];
    let origin_edge = if row_rtl {
        row[0].row_x + row[0].width - row[0].padding
    } else {
        row[0].row_x + row[0].padding
    };
    let mut fallback_x = 0.0_f64;
    for (i, w) in row.iter_mut().enumerate() {
        let mut rx = fallback_x;
        if rtls[i] == row_rtl {
            let edge = if row_rtl {
                w.row_x + w.width - w.padding
            } else {
                w.row_x + w.padding
            };
            let native = if row_rtl {
                origin_edge - edge
            } else {
                edge - origin_edge
            };
            if i == 0 || native >= fallback_x - 2.0 {
                rx = native.max(0.0);
            }
        }
        w.row_x = rx;
        let advance_w = if w.wrap_width > w.width {
            w.wrap_width
        } else {
            w.width
        };
        fallback_x = rx + advance_w + w.gap_after;
    }
}

fn scroll_mode_str(mode: ScrollMode) -> &'static str {
    match mode {
        ScrollMode::None => "none",
        ScrollMode::NativeSmooth => "native-smooth",
        ScrollMode::FlipSpring => "flip-spring",
        ScrollMode::FlipClickSeek => "flip-click-seek",
    }
}

#[inline]
fn position_class_for(index: usize, scroll_line_index: usize) -> (&'static str, bool) {
    let diff = index as isize - scroll_line_index as isize;
    let cls = match diff {
        0 => "lyrics-activest",
        -1 => "post-active-line",
        1 => "next-active-line",
        -2 => "prev-2",
        -3 => "prev-3",
        -4 => "prev-4",
        2 => "next-2",
        3 => "next-3",
        4 => "next-4",
        _ => "",
    };
    (cls, index < scroll_line_index)
}

fn compute_viewport_visible(
    line_geoms: &[LineGeometry],
    container: &ScrollContainerGeometry,
) -> HashSet<usize> {
    let margin = 200.0;
    let lo = container.scroll_top - margin;
    let hi = container.scroll_top + container.client_height + margin;
    let mut vis = HashSet::new();
    for (i, g) in line_geoms.iter().enumerate() {
        let top = g.offset_top;
        let bottom = top + g.offset_height;
        if bottom > lo && top < hi {
            vis.insert(i);
        }
    }
    if vis.is_empty() && !line_geoms.is_empty() {
        vis.insert(0);
    }
    vis
}

pub struct YouLyFrameEngine {
    assembled: Option<Arc<AssembledLyrics>>,
    scratch_heights: Vec<f64>,
    sync_state: SyncState,
    gap_state: GapRuntimeState,
    spring_config: SpringConfig,
    line_geoms: Vec<LineGeometry>,
    bg_heights: HashMap<usize, f64>,
    container_geom: ScrollContainerGeometry,
    font_size_px: f64,
    cached_masks: HashMap<usize, Vec<CachedWordMask>>,

    current_primary_idx: Option<usize>,
    active_scroll_plan: Option<ScrollAnimationPlan>,
    scroll_anim_t0_ms: f64,
    scroll_lock_until_ms: f64,
    pending_scroll_primary: Option<usize>,
    last_scroll_duration_ms: f64,
    last_scroll_easing: Option<crate::youly::easing::SpringEasing>,
    additive_flips: Vec<AdditiveFlipAnim>,
    bg_sibling_flips: Vec<AdditiveFlipAnim>,

    prev_active_set: HashSet<usize>,
    deactivating_lines: HashMap<usize, DeactivatingLineState>,
    gap_enter_wall_ms: HashMap<usize, f64>,
    gap_exit_wall_ms: HashMap<usize, f64>,
    gap_paused_loop_scale: HashMap<usize, f64>,
    gap_exit_start_opacity: HashMap<usize, f64>,
    bg_anim_states: HashMap<usize, BgAnimState>,
    last_word_clock_ms: f64,
    mask_fade_durations: HashMap<usize, f64>,
    user_offset_ms: f64,
    user_scrolled: bool,
    pending_seek_target_ms: Option<f64>,
    pending_seek_until_wall_ms: f64,
    prev_frame_lines: Vec<FrameLineEval>,
    prev_target_scroll_top: Option<f64>,
    prev_scroll_mode: String,
}

impl Default for YouLyFrameEngine {
    fn default() -> Self {
        Self {
            assembled: None,
            scratch_heights: Vec::new(),
            sync_state: SyncState::default(),
            gap_state: GapRuntimeState::default(),
            spring_config: SpringConfig::default(),
            line_geoms: Vec::new(),
            bg_heights: HashMap::new(),
            container_geom: ScrollContainerGeometry {
                scroll_height: 0.0,
                client_height: 800.0,
                scroll_top: 0.0,
                scroll_padding_top: 200.0,
            },
            font_size_px: 25.0,
            cached_masks: HashMap::new(),
            current_primary_idx: None,
            active_scroll_plan: None,
            scroll_anim_t0_ms: 0.0,
            scroll_lock_until_ms: 0.0,
            pending_scroll_primary: None,
            last_scroll_duration_ms: 400.0,
            last_scroll_easing: None,
            additive_flips: Vec::new(),
            bg_sibling_flips: Vec::new(),
            prev_active_set: HashSet::new(),
            deactivating_lines: HashMap::new(),
            gap_enter_wall_ms: HashMap::new(),
            gap_exit_wall_ms: HashMap::new(),
            gap_paused_loop_scale: HashMap::new(),
            gap_exit_start_opacity: HashMap::new(),
            bg_anim_states: HashMap::new(),
            last_word_clock_ms: 0.0,
            mask_fade_durations: HashMap::new(),
            user_offset_ms: 0.0,
            user_scrolled: false,
            pending_seek_target_ms: None,
            pending_seek_until_wall_ms: 0.0,
            prev_frame_lines: Vec::new(),
            prev_target_scroll_top: None,
            prev_scroll_mode: String::new(),
        }
    }
}

impl YouLyFrameEngine {
    fn eval_gap_enter_opacity(enter_t0: f64, wall_time_ms: f64) -> f64 {
        let el = (wall_time_ms - enter_t0).max(0.0);
        if el <= 300.0 {
            0.0
        } else {
            let p = ((el - 300.0) / 200.0).clamp(0.0, 1.0);
            cubic_bezier_y(p, 0.25, 0.1, 0.25, 1.0)
        }
    }

    fn eval_bg_anim(st: &BgAnimState, now_ms: f64) -> (f64, f64) {
        let elapsed = (now_ms - st.start_wall_ms).max(0.0);
        let target = if st.expanding { 1.0 } else { 0.0 };

        let prog = if st.duration_ms <= 0.0 || elapsed >= st.duration_ms {
            target
        } else {
            let t = (elapsed / st.duration_ms).clamp(0.0, 1.0);
            let eased = if let Some(sp) = &st.spring_easing {
                eval_linear_easing(&sp.points, t)
            } else {
                cubic_bezier_y(t, 0.41, 0.0, 0.12, 0.99)
            };
            st.start_progress + (target - st.start_progress) * eased
        };

        let op = if st.expanding {
            let delay = st.peak_duration_ms * 0.1;
            let dur = (st.peak_duration_ms * 0.5).max(1.0);
            if elapsed <= delay {
                st.start_opacity
            } else {
                let u = ((elapsed - delay) / dur).clamp(0.0, 1.0);
                let e = cubic_bezier_y(u, 0.0, 0.0, 0.58, 1.0);
                st.start_opacity + (1.0 - st.start_opacity) * e
            }
        } else {
            let dur = (st.peak_duration_ms * 0.35).max(1.0);
            let u = (elapsed / dur).clamp(0.0, 1.0);
            let e = cubic_bezier_y(u, 0.0, 0.0, 0.58, 1.0);
            st.start_opacity + (0.0 - st.start_opacity) * e
        };

        (prog, op.clamp(0.0, 1.0))
    }

    pub fn new() -> Self {
        Self::default()
    }

    pub fn set_user_offset_ms(&mut self, offset_ms: f64) -> f64 {
        let step = super::constants::USER_OFFSET_STEP_MS;
        let rounded = super::easing::js_round(offset_ms / step) * step;
        self.user_offset_ms = rounded;
        self.sync_state.user_offset_ms = rounded;
        rounded
    }

    pub fn set_offset_latency_ms(&mut self, latency_ms: f64) {
        self.sync_state.offset_latency_ms = latency_ms.max(0.0);
    }

    pub fn user_offset_ms(&self) -> f64 {
        self.user_offset_ms
    }

    pub fn set_user_scrolled(&mut self, scrolled: bool) {
        self.user_scrolled = scrolled;
        if scrolled {
            self.active_scroll_plan = None;
            self.pending_scroll_primary = None;
            self.scroll_lock_until_ms = 0.0;
        }
    }

    pub fn notify_lyric_click(&mut self, target_ms: f64, wall_time_ms: f64) {
        self.user_scrolled = false;
        self.pending_seek_target_ms = Some(target_ms.max(0.0));
        self.pending_seek_until_wall_ms = wall_time_ms + super::constants::CLICK_SEEK_WINDOW_MS;
    }

    pub fn load_lyrics_json(&mut self, raw_json: &str) -> Option<LoadLyricsResult> {
        let input = serde_json::from_str::<LoadLyricsInput>(raw_json).ok()?;
        let assembled = assemble_timed_lines_full(
            &input.lines,
            &input.agents,
            input.word_by_word,
            &FullAssembleOptions {
                bkg_overlap: input.bkg_overlap,
                hide_phonetic_dup: input.hide_phonetic_dup,
                lightweight: input.lightweight,
                larger_text_mode: input.larger_text_mode,
            },
        );
        let assembled_json = serde_json::to_string(&assembled).unwrap_or_else(|_| "{}".to_string());
        let is_dual_side = assembled.is_dual_side;
        let is_word_by_word = assembled.is_word_by_word;

        self.assembled = Some(Arc::new(assembled));
        self.sync_state.reset_for_new_lyrics();
        self.sync_state.user_offset_ms = self.user_offset_ms;
        self.gap_state = GapRuntimeState::default();
        self.cached_masks.clear();
        self.mask_fade_durations.clear();
        self.pending_seek_target_ms = None;
        self.pending_seek_until_wall_ms = 0.0;
        self.bg_heights.clear();
        self.current_primary_idx = None;
        self.active_scroll_plan = None;
        self.scroll_lock_until_ms = 0.0;
        self.pending_scroll_primary = None;
        self.last_scroll_duration_ms = 400.0;
        self.last_scroll_easing = None;
        self.additive_flips.clear();
        self.bg_sibling_flips.clear();
        self.prev_active_set.clear();
        self.deactivating_lines.clear();
        self.gap_enter_wall_ms.clear();
        self.gap_exit_wall_ms.clear();
        self.gap_paused_loop_scale.clear();
        self.gap_exit_start_opacity.clear();
        self.bg_anim_states.clear();
        self.last_word_clock_ms = 0.0;
        self.prev_frame_lines.clear();
        self.prev_target_scroll_top = None;
        self.prev_scroll_mode.clear();

        Some(LoadLyricsResult {
            assembled_json,
            is_dual_side,
            is_word_by_word,
        })
    }

    pub fn invalidate_layout(&mut self) {
        self.cached_masks.clear();
        self.active_scroll_plan = None;
        self.additive_flips.clear();
        self.bg_sibling_flips.clear();
        self.prev_frame_lines.clear();
        self.prev_target_scroll_top = None;
        self.prev_scroll_mode.clear();
    }

    pub fn set_measured_geometry_json(
        &mut self,
        words_json: &str,
        lines_json: &str,
        scroll_height: f64,
        client_height: f64,
        scroll_top: f64,
        scroll_padding_top: f64,
        font_size_px: f64,
    ) {
        let words: Vec<MeasuredWordPayload> = serde_json::from_str(words_json).unwrap_or_default();
        let lines_in: Vec<LineGeomPayload> = serde_json::from_str(lines_json).unwrap_or_default();
        self.set_measured_geometry(
            words,
            &lines_in,
            scroll_height,
            client_height,
            scroll_top,
            scroll_padding_top,
            font_size_px,
        );
    }

    pub fn set_measured_geometry(
        &mut self,
        words: Vec<MeasuredWordPayload>,
        lines_in: &[LineGeomPayload],
        scroll_height: f64,
        client_height: f64,
        scroll_top: f64,
        scroll_padding_top: f64,
        font_size_px: f64,
    ) {
        self.font_size_px = if font_size_px > 0.0 {
            font_size_px
        } else {
            25.0
        };
        self.container_geom = ScrollContainerGeometry {
            scroll_height,
            client_height,
            scroll_top,
            scroll_padding_top,
        };

        let Some(assembled) = self.assembled.as_ref() else {
            return;
        };

        let mut new_bg_heights = HashMap::new();
        let computed_line_geoms: Vec<LineGeometry> = assembled
            .lines
            .iter()
            .enumerate()
            .map(|(i, l)| {
                let g = lines_in.get(i);
                if let Some(bg_h) = g.map(|x| x.bg_height).filter(|&h| h >= 0.5) {
                    new_bg_heights.insert(i, bg_h);
                } else if l.has_background_vocals {
                    new_bg_heights.insert(i, (self.font_size_px * 1.05).round());
                }
                LineGeometry {
                    offset_top: g.map(|x| x.offset_top).unwrap_or(0.0),
                    offset_height: g.map(|x| x.offset_height).unwrap_or(0.0),
                    is_gap: l.is_gap,
                }
            })
            .collect();
        self.bg_heights = new_bg_heights;

        let mut by_line_track: HashMap<(usize, u8), HashMap<usize, Vec<MeasuredWordPayload>>> =
            HashMap::new();
        for w in words {
            by_line_track
                .entry((w.line_index, w.track))
                .or_default()
                .entry(w.row_index)
                .or_default()
                .push(w);
        }

        let mut new_masks: HashMap<usize, Vec<CachedWordMask>> = HashMap::new();
        let mut new_fade_durations: HashMap<usize, f64> = HashMap::new();
        for ((line_idx, track), mut rows_map) in by_line_track {
            let Some(line) = assembled.lines.get(line_idx) else {
                continue;
            };
            let mut row_keys: Vec<usize> = rows_map.keys().copied().collect();
            row_keys.sort_unstable();

            // Parity with lyricsRenderer.js:5208-5210, 5444: reuse mainSweepWidth across all tracks.
            let fade_width = CSS_SWEEP_GRADIENT_WIDTH_EM * self.font_size_px;

            let (track_start, mut track_end) = match track {
                1 => {
                    let mut mn = f64::INFINITY;
                    let mut mx = f64::NEG_INFINITY;
                    for s in line.syllables.iter().filter(|s| s.is_background) {
                        mn = mn.min(s.start_time_ms);
                        mx = mx.max(s.end_time_ms);
                    }
                    if mn.is_finite() && mx.is_finite() {
                        (mn, mx.max(mn + 1.0))
                    } else {
                        (line.start_time_ms, line.end_time_ms)
                    }
                }
                2 => {
                    let mut mn = f64::INFINITY;
                    let mut mx = f64::NEG_INFINITY;
                    for s in &line.translit_syllables {
                        mn = mn.min(s.start_time_ms);
                        mx = mx.max(s.end_time_ms);
                    }
                    if mn.is_finite() && mx.is_finite() {
                        (mn, mx.max(mn + 1.0))
                    } else {
                        (line.start_time_ms, line.end_time_ms)
                    }
                }
                _ => (line.start_time_ms, line.end_time_ms),
            };

            let mut sorted_rows: Vec<Vec<MeasuredWordPayload>> = Vec::with_capacity(row_keys.len());
            for rk in &row_keys {
                let mut rw = rows_map.remove(rk).unwrap_or_default();
                rw.sort_by_key(|w| w.word_index);
                if track != 2
                    && track != 3
                    && let Some(last_mw) = rw.last()
                    && let Some(syl) = line.syllables.get(last_mw.word_index)
                    && syl.is_split_script
                {
                    track_end = track_end.max(syl.end_time_ms + 500.0);
                }
                normalize_row_x(&mut rw, line, track);
                sorted_rows.push(rw);
            }
            let total_fade_dur = (track_end - track_start).max(1.0);
            if track == 0 {
                new_fade_durations.insert(line_idx, total_fade_dur);
            }

            for r_idx in 0..sorted_rows.len() {
                let row_words = &sorted_rows[r_idx];
                if row_words.is_empty() {
                    continue;
                }
                let row_container_w = row_words[0].row_container_width;

                let mut next_row_snap_ms = f64::INFINITY;
                if let Some(next_row) = sorted_rows.get(r_idx + 1)
                    && let Some(first_next) = next_row.first()
                {
                    let next_syl = if track == 2 {
                        line.translit_syllables.get(first_next.word_index)
                    } else {
                        line.syllables.get(first_next.word_index)
                    };
                    if let Some(ns) = next_syl
                        && (track == 2 || track == 3 || !ns.is_split_script)
                    {
                        next_row_snap_ms = ns.start_time_ms;
                    }
                }

                let sweep_words: Vec<SweepWord> = row_words
                    .iter()
                    .enumerate()
                    .map(|(k, mw)| {
                        let syl = if track == 2 {
                            line.translit_syllables.get(mw.word_index)
                        } else {
                            line.syllables.get(mw.word_index)
                        };
                        let span_w = if let Some(next_mw) = row_words.get(k + 1) {
                            mw.width.max((next_mw.row_x - mw.row_x).abs())
                        } else {
                            mw.width
                        };
                        // Parity with lyricsRenderer.js:5223: gapAfter is inter-word space width only.
                        let gap_after = mw.gap_after.max(0.0);
                        let end_time = if track == 3 {
                            syl.map(|s| {
                                line.syllables
                                    .iter()
                                    .filter(|p| {
                                        !p.is_background && p.orig_syl_idx == s.orig_syl_idx
                                    })
                                    .map(|p| p.end_time_ms)
                                    .fold(s.end_time_ms, f64::max)
                            })
                            .unwrap_or(track_end)
                        } else {
                            syl.map(|s| s.end_time_ms).unwrap_or(track_end)
                        };
                        SweepWord {
                            word: if track == 3 {
                                syl.and_then(|s| s.romanized_text.clone())
                                    .unwrap_or_default()
                            } else {
                                syl.map(|s| s.text.clone()).unwrap_or_default()
                            },
                            start_time: syl.map(|s| s.start_time_ms).unwrap_or(track_start),
                            end_time,
                            width: mw.width,
                            span_width: Some(span_w),
                            row_x: Some(mw.row_x),
                            padding: mw.padding,
                            gap_after,
                            is_sub_syllable: syl.map(|s| s.is_sub_syllable),
                            is_internal_segment: false,
                            is_standalone_syl: syl.map(|s| s.is_standalone_syl),
                            word_char_len: syl.map(|s| s.word_char_len),
                            syl_char_len: syl.map(|s| s.syl_char_len),
                            is_split_script: if track == 3 {
                                Some(false)
                            } else {
                                syl.map(|s| s.is_split_script)
                            },
                            has_wider_wrap: mw.wrap_width > mw.group_width + 2.0,
                            is_pronunciation: track == 2 || track == 3,
                            segments: if track == 3 {
                                None
                            } else {
                                syl.and_then(|s| s.segments.clone())
                            },
                            word_idx: mw.word_index,
                        }
                    })
                    .collect();

                let mut tl = build_row_sweep_timeline(
                    &sweep_words,
                    fade_width,
                    track_start,
                    total_fade_dur,
                    row_container_w,
                    next_row_snap_ms,
                );
                if self.spring_config.sweep_enabled {
                    tl = apply_spring_to_row_timeline(
                        &tl,
                        total_fade_dur,
                        self.spring_config.sweep_zeta,
                        self.spring_config.sweep_response,
                    );
                }

                let entry = new_masks.entry(line_idx).or_default();
                for mw in row_words {
                    let syl = if track == 2 {
                        line.translit_syllables.get(mw.word_index)
                    } else {
                        line.syllables.get(mw.word_index)
                    };
                    let frames = build_target_mask_frames(
                        &tl,
                        mw.width,
                        mw.padding,
                        mw.row_x,
                        fade_width,
                        measured_word_rtl(line, track, mw.word_index),
                    );
                    let (lo, hi) = mask_static_window(&frames);
                    let syl_non_space = syl
                        .map(|s| s.graphemes.iter().filter(|g| g.as_str() != " ").count())
                        .unwrap_or(0);
                    entry.push(CachedWordMask {
                        word_index: mw.word_index,
                        track,
                        track_start_ms: track_start,
                        track_end_ms: track_end,
                        syl_start_ms: syl.map(|s| s.start_time_ms).unwrap_or(track_start),
                        word_start_ms: syl.map(|s| s.word_start_ms).unwrap_or(track_start),
                        word_duration_ms: syl.map(|s| s.word_duration_ms).unwrap_or(0.0),
                        is_growable: track == 0 && syl.is_some_and(|s| s.is_growable),
                        char_index_offset: syl.map(|s| s.char_index_offset).unwrap_or(0),
                        syl_non_space_chars: syl_non_space,
                        word_total_chars: syl.map(|s| s.word_total_chars).unwrap_or(0),
                        item_width: mw.width + mw.padding * 2.0,
                        fade_width,
                        rtl: measured_word_rtl(line, track, mw.word_index),
                        static_lo: lo,
                        static_hi: hi,
                        frames,
                    });
                }
            }
        }
        self.line_geoms = computed_line_geoms;
        self.cached_masks = new_masks;
        self.mask_fade_durations = new_fade_durations;

        if let Some(p_idx) = self.current_primary_idx
            && let Some(g) = self.line_geoms.get(p_idx)
        {
            let max_scroll =
                (self.container_geom.scroll_height - self.container_geom.client_height).max(0.0);
            let target_top =
                (g.offset_top - self.container_geom.scroll_padding_top).clamp(0.0, max_scroll);
            self.active_scroll_plan = Some(ScrollAnimationPlan {
                mode: ScrollMode::None,
                target_top,
                delta: 0.0,
                effective_zeta: self.spring_config.zeta,
                scroll_duration_ms: 0.0,
                spring_easing: None,
                scrolling_down: true,
                line_anims: Vec::new(),
            });
            self.additive_flips.clear();
            self.bg_sibling_flips.clear();
        }
    }

    fn apply_activation_diff(
        &mut self,
        assembled: &AssembledLyrics,
        active_set: &HashSet<usize>,
        word_clock_now_ms: f64,
        prev_word_clock_ms: f64,
        wall_time_ms: f64,
        is_force_scroll: bool,
        is_lightweight: bool,
    ) -> (Vec<BgVocalToggleEvent>, Vec<LayoutShift>) {
        let prev_active = std::mem::replace(&mut self.prev_active_set, active_set.clone());
        let mut bg_toggled: Vec<BgVocalToggleEvent> = Vec::new();
        let mut bg_shifts: Vec<LayoutShift> = Vec::new();

        let debug_deact = {
            static ENABLED: std::sync::OnceLock<bool> = std::sync::OnceLock::new();
            *ENABLED.get_or_init(|| std::env::var_os("YOULY_DEBUG_DEACTIVATE").is_some())
        };

        for &old_idx in &prev_active {
            if !active_set.contains(&old_idx) {
                if let Some(gap_line) = assembled.lines.get(old_idx).filter(|l| l.is_gap) {
                    let start_op = self
                        .gap_enter_wall_ms
                        .remove(&old_idx)
                        .map(|t0| Self::eval_gap_enter_opacity(t0, wall_time_ms))
                        .unwrap_or(1.0);
                    let paused_scale =
                        eval_gap_loop_scale((prev_word_clock_ms - gap_line.start_time_ms).max(0.0));
                    self.gap_paused_loop_scale.insert(old_idx, paused_scale);
                    self.gap_exit_start_opacity.insert(old_idx, start_op);
                    self.gap_exit_wall_ms.insert(old_idx, wall_time_ms);
                }
                if assembled
                    .lines
                    .get(old_idx)
                    .is_some_and(|l| l.has_background_vocals)
                {
                    let h = self.bg_heights.get(&old_idx).copied().unwrap_or(0.0);
                    bg_toggled.push(BgVocalToggleEvent {
                        line_index: old_idx,
                        expanding: false,
                        bg_height_px: h,
                    });
                    if h >= 0.5 {
                        bg_shifts.push(LayoutShift {
                            idx: old_idx,
                            shift: -h,
                        });
                    }
                }

                let mut catch_by_track: HashMap<u8, f64> = HashMap::new();
                let mut lift_by_word: HashMap<(u8, usize), f64> = HashMap::new();
                let mut max_emph_end = 0.0_f64;
                if let Some(masks) = self.cached_masks.get(&old_idx) {
                    for m in masks {
                        // Parity with lyricsRenderer.js:4101, 6178-6179: suppress fillToEnd only on isForceScroll.
                        if !is_force_scroll && assembled.is_word_by_word {
                            let dur = (m.track_end_ms - m.track_start_ms).max(1.0);
                            let t_live =
                                ((word_clock_now_ms - m.track_start_ms) / dur).clamp(0.0, 1.0);
                            if t_live > 0.0 && t_live < 1.0 {
                                catch_by_track.entry(m.track).or_insert(t_live);
                            }
                        }
                        if !is_lightweight && (m.track == 0 || m.track == 1) && !m.is_growable {
                            let elapsed_syl = prev_word_clock_ms - m.syl_start_ms;
                            if elapsed_syl >= 0.0 {
                                let p = (elapsed_syl / CSS_SPRING_ELEVATION_DURATION_MS)
                                    .clamp(0.0, 1.0);
                                let lift = CSS_LYRICS_ELEVATION_EM
                                    * eval_linear_easing(&SPRING_ELEVATION_TIMING_POINTS, p);
                                if lift.abs() > 1e-4 {
                                    lift_by_word.insert((m.track, m.word_index), lift);
                                }
                            }
                        }
                        if m.is_growable && m.word_total_chars > 0 {
                            let dur_sec = (m.word_duration_ms / 1000.0).max(0.001);
                            let params = get_emphasis_params(dur_sec, m.word_total_chars);
                            let last_delay_ms = (m.word_total_chars as f64) * params.delay * 1000.0;
                            let end_ms =
                                m.word_start_ms + last_delay_ms + params.span_duration * 1000.0;
                            if end_ms > max_emph_end {
                                max_emph_end = end_ms;
                            }
                        }
                    }
                }
                let has_elevated_syllables = !lift_by_word.is_empty();
                let no_fade = is_force_scroll;
                if debug_deact {
                    eprintln!(
                        "[youly-deact] line={} state=deactivating catch_start_t={:?} noFade={} word_clock_ms={:.1} wall_ms={:.1}",
                        old_idx, catch_by_track, no_fade, word_clock_now_ms, wall_time_ms
                    );
                }
                self.deactivating_lines.insert(
                    old_idx,
                    DeactivatingLineState {
                        deactivate_wall_ms: wall_time_ms,
                        word_clock_at_deact_ms: prev_word_clock_ms,
                        catch_start_t_by_track: catch_by_track,
                        lift_at_deact_by_word: lift_by_word,
                        no_fade,
                        max_emphasis_end_ms: max_emph_end,
                        has_elevated_syllables,
                    },
                );
            }
        }

        for &cur_idx in active_set {
            let was_deactivating = self.deactivating_lines.remove(&cur_idx).is_some();
            self.gap_exit_wall_ms.remove(&cur_idx);
            self.gap_paused_loop_scale.remove(&cur_idx);
            self.gap_exit_start_opacity.remove(&cur_idx);
            if !prev_active.contains(&cur_idx) {
                if debug_deact {
                    eprintln!(
                        "[youly-deact] line={} state=activating(was_deactivating={}) word_clock_ms={:.1} wall_ms={:.1}",
                        cur_idx, was_deactivating, word_clock_now_ms, wall_time_ms
                    );
                }
                if assembled.lines.get(cur_idx).is_some_and(|l| l.is_gap) {
                    self.gap_enter_wall_ms.insert(cur_idx, wall_time_ms);
                }
                if assembled
                    .lines
                    .get(cur_idx)
                    .is_some_and(|l| l.has_background_vocals)
                {
                    let h = self.bg_heights.get(&cur_idx).copied().unwrap_or(0.0);
                    bg_toggled.push(BgVocalToggleEvent {
                        line_index: cur_idx,
                        expanding: true,
                        bg_height_px: h,
                    });
                    if h >= 0.5 {
                        bg_shifts.push(LayoutShift {
                            idx: cur_idx,
                            shift: h,
                        });
                    }
                }
            }
        }

        self.deactivating_lines.retain(|_, st| {
            let elapsed = wall_time_ms - st.deactivate_wall_ms;
            let still_filling = !st.no_fade
                && !st.catch_start_t_by_track.is_empty()
                && elapsed < FILL_TO_END_DURATION_MS;
            let still_emph = !st.no_fade
                && st.max_emphasis_end_ms > 0.0
                && word_clock_now_ms < st.max_emphasis_end_ms;
            let still_elev = !st.no_fade
                && st.has_elevated_syllables
                && elapsed < CSS_SPRING_ELEVATION_DURATION_MS;
            still_filling || still_emph || still_elev
        });

        (bg_toggled, bg_shifts)
    }

    fn plan_gaps(
        &mut self,
        assembled: &AssembledLyrics,
        tick: &super::sync_engine::HighlightTickResult,
        active_set: &HashSet<usize>,
        prev_primary: Option<usize>,
        wall_time_ms: f64,
        is_force_scroll: bool,
    ) -> (Vec<LayoutShift>, bool, bool) {
        let expired_gaps = self.gap_state.poll_expired_gap_closes(wall_time_ms);
        let mut closed_expired_gaps: Vec<usize> = Vec::new();
        for g in expired_gaps {
            if !active_set.contains(&g) && Some(g) != tick.primary_active_index {
                if self.gap_state.open_gap_indices.remove(&g) {
                    closed_expired_gaps.push(g);
                }
                self.gap_exit_wall_ms.remove(&g);
                self.gap_paused_loop_scale.remove(&g);
                self.gap_exit_start_opacity.remove(&g);
            }
        }

        self.scratch_heights.clear();
        self.scratch_heights
            .extend(self.line_geoms.iter().map(|g| g.offset_height));
        let should_scroll_gap = prev_primary != tick.primary_active_index || is_force_scroll;
        let mut gap_plan = if should_scroll_gap {
            plan_gap_changes(
                &assembled.lines,
                &mut self.gap_state,
                tick.primary_active_index,
                tick.is_seek || is_force_scroll,
                &tick.active_indices,
                active_set,
                &self.scratch_heights,
            )
        } else {
            super::gap::GapChangePlan::default()
        };
        for &g in &gap_plan.to_open {
            self.gap_state.cancel_gap_close(g);
            self.gap_exit_wall_ms.remove(&g);
            self.gap_paused_loop_scale.remove(&g);
            self.gap_exit_start_opacity.remove(&g);
            self.gap_state.open_gap_indices.insert(g);
        }
        let mut closed_now: Vec<usize> = Vec::new();
        for &g in &gap_plan.to_close {
            self.gap_exit_wall_ms.entry(g).or_insert(wall_time_ms);
            if self.user_scrolled && !is_force_scroll {
                self.gap_state.schedule_gap_close(g, wall_time_ms);
                continue;
            }
            self.gap_state.cancel_gap_close(g);
            if self.gap_state.open_gap_indices.remove(&g) {
                closed_now.push(g);
            }
        }
        for &g in &gap_plan.schedule_close {
            self.gap_exit_wall_ms.entry(g).or_insert(wall_time_ms);
            self.gap_state.schedule_gap_close(g, wall_time_ms);
        }
        let had_expired_gap_close = !closed_expired_gaps.is_empty();
        closed_now.extend(closed_expired_gaps);
        gap_plan.to_close = closed_now;

        let gap_h = (self.font_size_px * 1.8).round();
        let mut shifts_vec: Vec<LayoutShift> = Vec::new();
        for &g in &gap_plan.to_open {
            shifts_vec.push(LayoutShift {
                idx: g,
                shift: gap_h,
            });
        }
        for &g in &gap_plan.to_close {
            let h = if self.gap_state.cached_gap_height > 0.0 {
                self.gap_state.cached_gap_height
            } else {
                self.line_geoms
                    .get(g)
                    .map(|x| x.offset_height)
                    .filter(|&x| x > 0.0)
                    .unwrap_or(gap_h)
            };
            shifts_vec.push(LayoutShift { idx: g, shift: -h });
        }
        // Parity with lyricsRenderer.js:6760-6763: don't trigger scroll/unlock on gap close while user-scrolled.
        let has_gap_shifts = !shifts_vec.is_empty() && !(self.user_scrolled && !is_force_scroll);
        (shifts_vec, has_gap_shifts, had_expired_gap_close)
    }

    fn decide_scroll(
        &mut self,
        assembled: &AssembledLyrics,
        tick: &super::sync_engine::HighlightTickResult,
        prev_primary: Option<usize>,
        visible: &HashSet<usize>,
        shifts_vec: &[LayoutShift],
        all_shifts: &[LayoutShift],
        has_gap_shifts: bool,
        had_expired_gap_close: bool,
        bg_toggled: &[BgVocalToggleEvent],
        wall_time_ms: f64,
        is_force_scroll: bool,
        is_relax_scroll: bool,
        is_lightweight: bool,
    ) {
        // Parity with lyricsRenderer.js:6817-6837 (_closeGapUnanimated -> _flipGapShifts):
        // when gaps shift while user-scrolled, keep sibling lines smoothly FLIP-animated.
        if !shifts_vec.is_empty() && !has_gap_shifts {
            for anim in compute_gap_flip_anims(&assembled.lines, shifts_vec, visible, true) {
                self.additive_flips.push(AdditiveFlipAnim {
                    line_index: anim.line_index,
                    start_px: anim.start_translate_y_px,
                    start_wall_ms: wall_time_ms,
                    delay_ms: anim.delay_ms,
                    duration_ms: anim.duration_ms,
                    easing: FlipEasing::FlatCubicBezier,
                });
            }
        }

        let scroll_locked = wall_time_ms < self.scroll_lock_until_ms;
        let desired_primary = tick.primary_active_index;
        let mut trigger_primary: Option<usize> = None;

        if let Some(p_idx) = desired_primary {
            if prev_primary != Some(p_idx) || is_force_scroll || has_gap_shifts {
                if scroll_locked && !is_force_scroll && !has_gap_shifts {
                    self.pending_scroll_primary = Some(p_idx);
                } else {
                    trigger_primary = Some(p_idx);
                    self.pending_scroll_primary = None;
                }
            } else if !scroll_locked && let Some(pend) = self.pending_scroll_primary.take() {
                trigger_primary = Some(pend);
            }
        }

        let mut scroll_triggered = false;
        if let Some(p_idx) = trigger_primary {
            if !self.line_geoms.is_empty() {
                let ref_idx = prev_primary.unwrap_or(p_idx);
                let snap = capture_scroll_snapshot(
                    &self.line_geoms,
                    &self.container_geom,
                    p_idx,
                    ref_idx,
                    visible,
                    all_shifts,
                );
                // Parity with lyricsRenderer.js:6955-6961: skip <1px scroll without arming lock.
                if !is_force_scroll
                    && !has_gap_shifts
                    && (snap.target_top - self.container_geom.scroll_top).abs() < 1.0
                {
                    self.current_primary_idx = Some(p_idx);
                } else {
                    let effective_scroll_dur_ms = if had_expired_gap_close
                        && prev_primary == desired_primary
                        && !is_force_scroll
                    {
                        300.0
                    } else {
                        tick.scroll_duration_ms
                    };
                    let plan = plan_animate_scroll(
                        &self.line_geoms,
                        &snap,
                        &self.spring_config,
                        effective_scroll_dur_ms,
                        is_relax_scroll,
                        is_lightweight,
                        is_force_scroll,
                        wall_time_ms < self.pending_seek_until_wall_ms,
                        tick.scroll_gap_t,
                        self.sync_state.last_active_index,
                        self.sync_state.last_active_group_end_index,
                        shifts_vec,
                    );
                    self.last_scroll_duration_ms = if plan.scroll_duration_ms > 0.0 {
                        plan.scroll_duration_ms
                    } else {
                        400.0
                    };
                    self.last_scroll_easing = plan.spring_easing.clone();
                    self.current_primary_idx = Some(p_idx);
                    self.active_scroll_plan = Some(plan);
                    self.scroll_anim_t0_ms = wall_time_ms;
                    self.scroll_lock_until_ms = wall_time_ms + SCROLL_UNLOCK_BASE_DURATION_MS;
                    scroll_triggered = true;
                }
            }
        } else if let Some(p_idx) = desired_primary {
            self.current_primary_idx = Some(p_idx);
        }

        if !bg_toggled.is_empty() && !self.line_geoms.is_empty() {
            let mut tmp_rt = ScrollRuntime::default();
            let active_spring = self
                .active_scroll_plan
                .as_ref()
                .and_then(|p| p.spring_easing.clone())
                .or_else(|| self.last_scroll_easing.clone());
            // Parity with lyricsRenderer.js:4221: use last_scroll_duration_ms || 400 regardless of spring.
            let effective_bg_dur = if self.last_scroll_duration_ms > 0.0 {
                self.last_scroll_duration_ms
            } else {
                400.0
            };
            tmp_rt.last_scroll_duration_ms = effective_bg_dur;
            tmp_rt.applied_scroll_easing = active_spring.clone();
            tmp_rt.scroll_anim_t0_ms = self.scroll_anim_t0_ms;
            if let Some(plan) = &self.active_scroll_plan {
                for a in &plan.line_anims {
                    tmp_rt.active_line_delays.insert(a.line_index, a.delay_ms);
                }
            }
            let reflow_res = tmp_rt.animate_bg_vocal_reflow(
                assembled.lines.len(),
                bg_toggled,
                !scroll_triggered,
                prev_primary.or(self.current_primary_idx),
                Some(&self.container_geom),
                visible,
                wall_time_ms,
            );
            if let Some(next_top) = reflow_res.new_scroll_top {
                if let Some(plan) = &mut self.active_scroll_plan {
                    plan.target_top = next_top;
                } else {
                    self.active_scroll_plan = Some(ScrollAnimationPlan {
                        mode: ScrollMode::None,
                        target_top: next_top,
                        delta: 0.0,
                        effective_zeta: self.spring_config.zeta,
                        scroll_duration_ms: 0.0,
                        spring_easing: None,
                        scrolling_down: reflow_res.applied_scroll_delta >= 0.0,
                        line_anims: Vec::new(),
                    });
                }
            }
            self.additive_flips.extend(tmp_rt.additive_flips);
            for sf in reflow_res.sibling_flips {
                if assembled
                    .lines
                    .get(sf.line_index)
                    .is_some_and(|l| l.bg_on_top)
                {
                    self.bg_sibling_flips.push(AdditiveFlipAnim {
                        line_index: sf.line_index,
                        start_px: sf.start_px,
                        start_wall_ms: wall_time_ms,
                        delay_ms: sf.delay_ms,
                        duration_ms: sf.duration_ms,
                        easing: sf.easing,
                    });
                }
            }

            let sp_opt = active_spring;
            let total_dur = effective_bg_dur;
            let peak_dur = total_dur;
            for ev in bg_toggled {
                let (cur_prog, cur_op) = self
                    .bg_anim_states
                    .get(&ev.line_index)
                    .map(|st| Self::eval_bg_anim(st, wall_time_ms))
                    .unwrap_or_else(|| if ev.expanding { (0.0, 0.0) } else { (1.0, 1.0) });
                self.bg_anim_states.insert(
                    ev.line_index,
                    BgAnimState {
                        start_wall_ms: wall_time_ms,
                        expanding: ev.expanding,
                        start_progress: cur_prog,
                        start_opacity: cur_op,
                        duration_ms: total_dur,
                        peak_duration_ms: peak_dur,
                        spring_easing: sp_opt.clone(),
                    },
                );
            }
        }

        if !all_shifts.is_empty() {
            for s in all_shifts {
                if let Some(g) = self.line_geoms.get_mut(s.idx) {
                    g.offset_height = (g.offset_height + s.shift).max(0.0);
                }
                for g in self.line_geoms.iter_mut().skip(s.idx + 1) {
                    g.offset_top += s.shift;
                }
                self.container_geom.scroll_height =
                    (self.container_geom.scroll_height + s.shift).max(0.0);
            }
        }
    }

    fn build_result(
        &mut self,
        assembled: &AssembledLyrics,
        tick: &super::sync_engine::HighlightTickResult,
        active_set: &HashSet<usize>,
        word_clock_ms: f64,
        wall_time_ms: f64,
        scroll_top: f64,
        is_lightweight: bool,
    ) -> TickPlaybackResult {
        let primary_idx = tick
            .primary_active_index
            .or(self.current_primary_idx)
            .unwrap_or(0);
        let scroll_elapsed_ms = (wall_time_ms - self.scroll_anim_t0_ms).max(0.0);

        let mut frame_lines = Vec::with_capacity(assembled.lines.len());
        for (i, line) in assembled.lines.iter().enumerate() {
            let is_active = active_set.contains(&i);
            let deact_st_opt = self.deactivating_lines.get(&i);

            let mut scroll_ty = if self.user_scrolled {
                0.0
            } else if let Some(plan) = &self.active_scroll_plan {
                plan.line_anims
                    .iter()
                    .find(|a| a.line_index == i)
                    .map(|a| eval_line_scroll_translate_y(a, plan, scroll_elapsed_ms))
                    .unwrap_or(0.0)
            } else {
                0.0
            };
            for flip in &self.additive_flips {
                if flip.line_index == i && !flip.is_finished(wall_time_ms) {
                    scroll_ty += flip.eval_at(wall_time_ms);
                }
            }
            let mut bg_sibling_ty = 0.0;
            if !self.user_scrolled {
                for flip in &self.bg_sibling_flips {
                    if flip.line_index == i && !flip.is_finished(wall_time_ms) {
                        bg_sibling_ty += flip.eval_at(wall_time_ms);
                    }
                }
            }

            let (gap_dot_alphas, gap_dot_scales, gap_loop_scale, gap_ended_scale, gap_opacity) =
                if line.is_gap {
                    let is_exiting = !is_active && self.gap_exit_wall_ms.contains_key(&i);
                    let dots = eval_gap_dots(&line.gap_dots, word_clock_ms);
                    let alphas: Vec<f64> = if is_exiting {
                        vec![1.0; dots.len()]
                    } else {
                        dots.iter().map(|d| d.alpha).collect()
                    };
                    let paused_loop = self.gap_paused_loop_scale.get(&i).copied().unwrap_or(1.0);
                    let loop_sc = if is_active {
                        eval_gap_loop_scale((word_clock_ms - line.start_time_ms).max(0.0))
                    } else if is_exiting {
                        paused_loop
                    } else {
                        1.0
                    };
                    let ended_sc = if let Some(&exit_t0) = self.gap_exit_wall_ms.get(&i) {
                        paused_loop * eval_gap_ended_scale((wall_time_ms - exit_t0).max(0.0))
                    } else if is_active {
                        1.0
                    } else {
                        0.0
                    };
                    let g_op = if is_active {
                        let t0 = self
                            .gap_enter_wall_ms
                            .get(&i)
                            .copied()
                            .unwrap_or(wall_time_ms);
                        Self::eval_gap_enter_opacity(t0, wall_time_ms)
                    } else if let Some(&exit_t0) = self.gap_exit_wall_ms.get(&i) {
                        let start_op = self.gap_exit_start_opacity.get(&i).copied().unwrap_or(1.0);
                        let el = (wall_time_ms - exit_t0).max(0.0);
                        if el <= 500.0 {
                            start_op
                        } else {
                            let p = ((el - 500.0) / 200.0).clamp(0.0, 1.0);
                            start_op * (1.0 - cubic_bezier_y(p, 0.25, 0.1, 0.25, 1.0))
                        }
                    } else {
                        0.0
                    };
                    (
                        alphas,
                        dots.iter().map(|d| d.scale).collect(),
                        loop_sc,
                        ended_sc,
                        g_op,
                    )
                } else {
                    (Vec::new(), Vec::new(), 1.0, 1.0, 1.0)
                };

            let mut word_evals = Vec::new();
            if (is_active || deact_st_opt.is_some())
                && let Some(masks) = self.cached_masks.get(&i)
            {
                for m in masks {
                    if !is_active {
                        let Some(deact_st) = deact_st_opt.as_ref() else {
                            continue;
                        };
                        let elapsed_deact = (wall_time_ms - deact_st.deactivate_wall_ms).max(0.0);

                        let (fill_state, fill_mask_x) = if !deact_st.no_fade
                            && elapsed_deact < FILL_TO_END_DURATION_MS
                        {
                            if let Some(&start_t) = deact_st.catch_start_t_by_track.get(&m.track) {
                                let frac =
                                    (elapsed_deact / FILL_TO_END_DURATION_MS).clamp(0.0, 1.0);
                                let cur_t = (start_t + (1.0 - start_t) * frac).clamp(0.0, 1.0);
                                let st = if cur_t <= m.static_lo {
                                    0u8
                                } else if cur_t >= m.static_hi {
                                    2u8
                                } else {
                                    1u8
                                };
                                (st, eval_mask_x_px(&m.frames, cur_t))
                            } else {
                                (0u8, 0.0)
                            }
                        } else {
                            (0u8, 0.0)
                        };

                        let drop_lift_em = if !deact_st.no_fade
                            && (m.track == 0 || m.track == 1)
                            && !m.is_growable
                            && elapsed_deact < CSS_SPRING_ELEVATION_DURATION_MS
                        {
                            if let Some(&lift0) =
                                deact_st.lift_at_deact_by_word.get(&(m.track, m.word_index))
                            {
                                let p = (elapsed_deact / CSS_SPRING_ELEVATION_DURATION_MS)
                                    .clamp(0.0, 1.0);
                                lift0
                                    * (1.0 - eval_linear_easing(&SPRING_ELEVATION_TIMING_POINTS, p))
                            } else {
                                0.0
                            }
                        } else {
                            0.0
                        };

                        let char_emphasis = if !is_lightweight
                            && !deact_st.no_fade
                            && m.is_growable
                            && m.word_total_chars > 0
                            && m.syl_non_space_chars > 0
                            && word_clock_ms >= m.word_start_ms
                        {
                            let elapsed_word_ms = word_clock_ms - m.word_start_ms;
                            (0..m.syl_non_space_chars)
                                .map(|local_ci| {
                                    let global_ci = m.char_index_offset + local_ci;
                                    let s = eval_emphasis_at_elapsed_ms(
                                        m.word_duration_ms,
                                        m.word_total_chars,
                                        global_ci,
                                        elapsed_word_ms,
                                        CSS_LYRICS_ELEVATION_EM,
                                    );
                                    let cur_at_deact_ms =
                                        deact_st.word_clock_at_deact_ms - m.word_start_ms;
                                    let fall = eval_emphasis_fall_em_at_snapshot(
                                        m.word_duration_ms,
                                        m.word_total_chars,
                                        global_ci,
                                        cur_at_deact_ms,
                                        elapsed_deact,
                                        CSS_LYRICS_ELEVATION_EM,
                                    );
                                    FrameCharEmphasis {
                                        tx_em: round_milli(s.translate_x_em),
                                        ty_em: round_milli(s.translate_y_em + fall),
                                        scale: round_milli(s.scale),
                                        glow_opacity: round_milli(s.glow_opacity),
                                    }
                                })
                                .collect()
                        } else {
                            Vec::new()
                        };

                        let track_catching = !deact_st.no_fade
                            && elapsed_deact < FILL_TO_END_DURATION_MS
                            && deact_st.catch_start_t_by_track.contains_key(&m.track);
                        if track_catching
                            || fill_state != 0
                            || drop_lift_em.abs() > 1e-4
                            || !char_emphasis.is_empty()
                        {
                            word_evals.push(FrameWordEval {
                                word_index: m.word_index,
                                track: m.track,
                                state: fill_state,
                                mask_pos_x: round_px(fill_mask_x),
                                item_width: round_px(m.item_width),
                                fade_width: round_px(m.fade_width),
                                dim_alpha: CSS_MASK_DIM_ALPHA,
                                rtl: m.rtl,
                                lift_em: round_milli(drop_lift_em),
                                char_emphasis,
                            });
                        }
                        continue;
                    }

                    if !assembled.is_word_by_word {
                        word_evals.push(FrameWordEval {
                            word_index: m.word_index,
                            track: m.track,
                            state: 2,
                            mask_pos_x: 0.0,
                            item_width: m.item_width,
                            fade_width: m.fade_width,
                            dim_alpha: CSS_MASK_DIM_ALPHA,
                            rtl: m.rtl,
                            lift_em: 0.0,
                            char_emphasis: Vec::new(),
                        });
                        continue;
                    }

                    let dur = (m.track_end_ms - m.track_start_ms).max(1.0);
                    let t_norm = ((word_clock_ms - m.track_start_ms) / dur).clamp(0.0, 1.0);
                    let state = if word_clock_ms <= m.track_start_ms || t_norm <= m.static_lo {
                        0u8
                    } else if word_clock_ms >= m.track_end_ms || t_norm >= m.static_hi {
                        2u8
                    } else {
                        1u8
                    };
                    let mask_x = eval_mask_x_px(&m.frames, t_norm);

                    let elapsed_syl_ms = word_clock_ms - m.syl_start_ms;
                    let lift_em = if !is_lightweight
                        && (m.track == 0 || m.track == 1)
                        && !m.is_growable
                        && elapsed_syl_ms >= 0.0
                    {
                        let p = (elapsed_syl_ms / CSS_SPRING_ELEVATION_DURATION_MS).clamp(0.0, 1.0);
                        CSS_LYRICS_ELEVATION_EM
                            * eval_linear_easing(&SPRING_ELEVATION_TIMING_POINTS, p)
                    } else {
                        0.0
                    };

                    let elapsed_word_ms = word_clock_ms - m.word_start_ms;
                    let char_emphasis = if !is_lightweight
                        && m.is_growable
                        && m.word_total_chars > 0
                        && m.syl_non_space_chars > 0
                        && elapsed_word_ms >= 0.0
                    {
                        (0..m.syl_non_space_chars)
                            .map(|local_ci| {
                                let global_ci = m.char_index_offset + local_ci;
                                let s = eval_emphasis_at_elapsed_ms(
                                    m.word_duration_ms,
                                    m.word_total_chars,
                                    global_ci,
                                    elapsed_word_ms,
                                    CSS_LYRICS_ELEVATION_EM,
                                );
                                FrameCharEmphasis {
                                    tx_em: round_milli(s.translate_x_em),
                                    ty_em: round_milli(s.translate_y_em),
                                    scale: round_milli(s.scale),
                                    glow_opacity: round_milli(s.glow_opacity),
                                }
                            })
                            .collect()
                    } else {
                        Vec::new()
                    };

                    word_evals.push(FrameWordEval {
                        word_index: m.word_index,
                        track: m.track,
                        state,
                        mask_pos_x: round_px(mask_x),
                        item_width: round_px(m.item_width),
                        fade_width: round_px(m.fade_width),
                        dim_alpha: CSS_MASK_DIM_ALPHA,
                        rtl: m.rtl,
                        lift_em: round_milli(lift_em),
                        char_emphasis,
                    });
                }
            }

            let (bg_progress, bg_opacity) = if line.has_background_vocals {
                if let Some(st) = self.bg_anim_states.get(&i) {
                    Self::eval_bg_anim(st, wall_time_ms)
                } else if is_active {
                    (1.0, 1.0)
                } else {
                    (0.0, 0.0)
                }
            } else {
                (0.0, 0.0)
            };

            let is_catching_up = !is_active
                && deact_st_opt.is_some_and(|st| {
                    !st.no_fade
                        && !st.catch_start_t_by_track.is_empty()
                        && (wall_time_ms - st.deactivate_wall_ms).max(0.0) < FILL_TO_END_DURATION_MS
                });
            let is_no_fade = !is_active && deact_st_opt.is_some_and(|st| st.no_fade);
            let (pos_cls, is_past) = position_class_for(i, primary_idx);

            frame_lines.push(FrameLineEval {
                index: i,
                is_active,
                is_catching_up,
                is_no_fade,
                is_past,
                position_class: pos_cls.to_owned(),
                scroll_translate_y: round_px(scroll_ty),
                bg_sibling_translate_y: round_px(bg_sibling_ty),
                is_gap_open: self.gap_state.open_gap_indices.contains(&i),
                gap_opacity: round_milli(gap_opacity),
                gap_loop_scale: round_milli(gap_loop_scale),
                gap_ended_scale: round_milli(gap_ended_scale),
                gap_dot_alphas: gap_dot_alphas.into_iter().map(round_milli).collect(),
                gap_dot_scales: gap_dot_scales.into_iter().map(round_milli).collect(),
                bg_progress: round_milli(bg_progress),
                bg_opacity: round_milli(bg_opacity),
                words_delta: false,
                words_unchanged: false,
                words: word_evals,
            });
        }

        let target_top = self
            .active_scroll_plan
            .as_ref()
            .map(|p| p.target_top)
            .unwrap_or(scroll_top);
        let mode_s = self
            .active_scroll_plan
            .as_ref()
            .map(|p| scroll_mode_str(p.mode))
            .unwrap_or("none")
            .to_string();

        let is_full = self.prev_frame_lines.len() != frame_lines.len();
        let changed_lines: Vec<FrameLineEval> = if is_full {
            frame_lines.clone()
        } else {
            frame_lines
                .iter()
                .enumerate()
                .filter(|(i, line)| self.prev_frame_lines[*i] != **line)
                .map(|(i, line)| {
                    let prev = &self.prev_frame_lines[i];
                    let mut out = line.clone();
                    if prev.words == line.words {
                        out.words.clear();
                        out.words_unchanged = true;
                    } else if !prev.words.is_empty()
                        && !line.words.is_empty()
                        && prev.words.len() == line.words.len()
                        && prev
                            .words
                            .iter()
                            .zip(line.words.iter())
                            .all(|(a, b)| a.track == b.track && a.word_index == b.word_index)
                    {
                        out.words = prev
                            .words
                            .iter()
                            .zip(line.words.iter())
                            .filter(|(a, b)| a != b)
                            .map(|(_, b)| b.clone())
                            .collect();
                        out.words_delta = true;
                    }
                    out
                })
                .collect()
        };
        let scroll_changed =
            self.prev_target_scroll_top != Some(target_top) || self.prev_scroll_mode != mode_s;

        self.prev_frame_lines = frame_lines;
        self.prev_target_scroll_top = Some(target_top);
        self.prev_scroll_mode = mode_s.clone();

        if !is_full && changed_lines.is_empty() && !scroll_changed {
            return TickPlaybackResult {
                frame_json: String::new(),
                has_frame_update: false,
                target_scroll_top: target_top,
                primary_active_index: primary_idx as i32,
            };
        }

        let snap = FrameSnapshot {
            is_delta: !is_full,
            target_scroll_top: target_top,
            scroll_mode: mode_s,
            scroll_duration_ms: self.last_scroll_duration_ms,
            primary_active_index: primary_idx as i32,
            is_dual_side: assembled.is_dual_side,
            is_mixed_direction: assembled.is_mixed_direction,
            is_word_by_word: assembled.is_word_by_word,
            next_boundary_ms: tick.next_boundary_ms.unwrap_or(-1.0),
            lines: changed_lines,
        };
        let frame_json = serde_json::to_string(&snap).unwrap_or_else(|_| "{}".to_string());

        TickPlaybackResult {
            frame_json,
            has_frame_update: true,
            target_scroll_top: target_top,
            primary_active_index: snap.primary_active_index,
        }
    }

    pub fn tick_playback(
        &mut self,
        position_ms: f64,
        wall_time_ms: f64,
        scroll_top: f64,
        is_force_scroll: bool,
        is_relax_scroll: bool,
        is_lightweight: bool,
    ) -> Option<TickPlaybackResult> {
        self.container_geom.scroll_top = scroll_top;
        self.additive_flips.retain(|f| !f.is_finished(wall_time_ms));
        self.bg_sibling_flips
            .retain(|f| !f.is_finished(wall_time_ms));

        let assembled = self.assembled.as_ref().map(Arc::clone)?;

        let prev_primary = self.current_primary_idx;
        let effective_input_pos = if let Some(target_ms) = self.pending_seek_target_ms {
            if wall_time_ms >= self.pending_seek_until_wall_ms
                || (position_ms - target_ms).abs() < 250.0
            {
                self.pending_seek_target_ms = None;
                position_ms
            } else {
                target_ms
            }
        } else {
            position_ms
        };
        self.sync_state.user_offset_ms = self.user_offset_ms;
        let tick = update_lyrics_highlight_with_fade_durations(
            &assembled.lines,
            &mut self.sync_state,
            effective_input_pos,
            is_force_scroll,
            assembled.is_word_by_word,
            self.user_scrolled,
            Some(&self.mask_fade_durations),
        );

        let active_set: HashSet<usize> = tick.active_indices.iter().copied().collect();

        let word_clock_now_ms = tick.effective_time_ms
            - if assembled.is_word_by_word {
                WORD_OFFSET_MS
            } else {
                0.0
            };
        let prev_word_clock_ms = self.last_word_clock_ms;
        self.last_word_clock_ms = word_clock_now_ms;

        let (bg_toggled, bg_shifts) = self.apply_activation_diff(
            &assembled,
            &active_set,
            word_clock_now_ms,
            prev_word_clock_ms,
            wall_time_ms,
            is_force_scroll,
            is_lightweight,
        );

        let (shifts_vec, has_gap_shifts, had_expired_gap_close) = self.plan_gaps(
            &assembled,
            &tick,
            &active_set,
            prev_primary,
            wall_time_ms,
            is_force_scroll,
        );

        let mut all_shifts = shifts_vec.clone();
        all_shifts.extend_from_slice(&bg_shifts);

        let visible = compute_viewport_visible(&self.line_geoms, &self.container_geom);

        self.decide_scroll(
            &assembled,
            &tick,
            prev_primary,
            &visible,
            &shifts_vec,
            &all_shifts,
            has_gap_shifts,
            had_expired_gap_close,
            &bg_toggled,
            wall_time_ms,
            is_force_scroll,
            is_relax_scroll,
            is_lightweight,
        );

        let finished_exits: Vec<usize> = self
            .gap_exit_wall_ms
            .iter()
            .filter(|&(idx, t0)| {
                !active_set.contains(idx) && (wall_time_ms - *t0) >= GAP_ENDED_ANIM_DURATION_MS
            })
            .map(|(&idx, _)| idx)
            .collect();
        for idx in finished_exits {
            self.gap_exit_wall_ms.remove(&idx);
            self.gap_paused_loop_scale.remove(&idx);
            self.gap_exit_start_opacity.remove(&idx);
        }

        Some(self.build_result(
            &assembled,
            &tick,
            &active_set,
            word_clock_now_ms,
            wall_time_ms,
            scroll_top,
            is_lightweight,
        ))
    }

    pub fn eval_char_emphasis_json(
        &self,
        word_duration_ms: f64,
        char_count: i32,
        char_index: i32,
        elapsed_ms: f64,
    ) -> String {
        let sample = eval_emphasis_at_elapsed_ms(
            word_duration_ms,
            char_count.max(0) as usize,
            char_index.max(0) as usize,
            elapsed_ms,
            CSS_LYRICS_ELEVATION_EM,
        );
        serde_json::to_string(&sample).unwrap_or_else(|_| "{}".to_string())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    fn setup_engine() -> YouLyFrameEngine {
        let mut engine = YouLyFrameEngine::new();
        let input_json = serde_json::json!({
            "lines": [
                {
                    "time": 5.0,
                    "duration": 2.0,
                    "text": "First line"
                },
                {
                    "time": 7.5,
                    "duration": 2.0,
                    "text": "Second line"
                },
                {
                    "time": 10.0,
                    "duration": 2.0,
                    "text": "Third line"
                }
            ],
            "word_by_word": false,
            "bkg_overlap": false
        })
        .to_string();
        let loaded = engine.load_lyrics_json(&input_json).expect("load lyrics");
        let assembled: crate::youly::model::AssembledLyrics =
            serde_json::from_str(&loaded.assembled_json).expect("assembled json");

        let line_geoms: Vec<LineGeomPayload> = assembled
            .lines
            .iter()
            .enumerate()
            .map(|(i, l)| LineGeomPayload {
                offset_top: i as f64 * 64.0,
                offset_height: if l.is_gap { 0.0 } else { 52.0 },
                bg_height: 0.0,
            })
            .collect();
        let scroll_height = line_geoms.len() as f64 * 64.0 + 300.0;
        engine.set_measured_geometry(
            Vec::new(),
            &line_geoms,
            scroll_height,
            360.0,
            0.0,
            90.0,
            24.0,
        );
        engine
    }

    #[test]
    fn tick_playback_unloaded_returns_none() {
        let mut engine = YouLyFrameEngine::new();
        assert!(
            engine
                .tick_playback(1000.0, 100.0, 0.0, false, false, false)
                .is_none()
        );
    }

    #[test]
    fn tick_playback_progression_delta_and_force_seek_snapshot() {
        let mut engine = setup_engine();

        // 1. Initial tick during intro gap (position 1000ms)
        let t1 = engine
            .tick_playback(1000.0, 100.0, 0.0, false, false, false)
            .expect("t1");
        assert!(t1.has_frame_update);
        assert_eq!(t1.primary_active_index, 0);
        let snap1: FrameSnapshot = serde_json::from_str(&t1.frame_json).expect("snap1");
        assert!(!snap1.is_delta);
        assert_eq!(snap1.primary_active_index, 0);

        // 2. Advance to first lyric line (position 5100ms, wall 1000ms)
        let t2 = engine
            .tick_playback(5100.0, 1000.0, t1.target_scroll_top, false, false, false)
            .expect("t2");
        assert!(t2.has_frame_update);
        let snap2: FrameSnapshot = serde_json::from_str(&t2.frame_json).expect("snap2");
        assert!(snap2.is_delta);
        assert_eq!(snap2.primary_active_index, 0);

        // 3. Steady tick on same line with no state change
        let t3 = engine
            .tick_playback(5200.0, 1050.0, t2.target_scroll_top, false, false, false)
            .expect("t3");
        assert_eq!(t3.primary_active_index, 0);
        assert_eq!(t3.target_scroll_top, t2.target_scroll_top);

        // 4. Force seek to third line (position 10200ms, wall 2000ms)
        let t4 = engine
            .tick_playback(10200.0, 2000.0, t3.target_scroll_top, true, false, false)
            .expect("t4");
        assert!(t4.has_frame_update);
        let snap4: FrameSnapshot = serde_json::from_str(&t4.frame_json).expect("snap4");
        assert_eq!(snap4.primary_active_index, 2);
        assert_eq!(snap4.scroll_mode, "native-smooth");
        assert!(t4.target_scroll_top > t2.target_scroll_top);

        // 5. Lightweight mode uses native-smooth on normal line advance
        let t5 = engine
            .tick_playback(7600.0, 3000.0, t4.target_scroll_top, false, false, true)
            .expect("t5");
        let snap5: FrameSnapshot = serde_json::from_str(&t5.frame_json).expect("snap5");
        assert_eq!(snap5.primary_active_index, 1);
        assert_eq!(snap5.scroll_mode, "native-smooth");
    }
}
