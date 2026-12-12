use std::collections::{HashMap, HashSet};

use serde::{Deserialize, Serialize};

use super::constants::{
    CSS_LYRICS_ELEVATION_EM, FILL_TO_END_DURATION_MS, SYLLABLE_CLEANUP_DELAY_MS, WORD_OFFSET_MS,
};
use super::emphasis::{EmphasisSample, WordEmphasisRuntime};
use super::gap::{
    GapFlipAnim, GapRuntimeState, close_gap_unanimated, compute_gap_flip_anims,
    open_gap_unanimated, plan_gap_changes,
};
use super::model::{AssembledLyrics, TimedLine};
use super::scroll::{
    BgVocalReflowResult, BgVocalToggleEvent, FlipEasing, LayoutShift, LineGeometry,
    LinePositionState, ScrollAnimationPlan, ScrollContainerGeometry, ScrollRuntime, SpringConfig,
    capture_scroll_snapshot, compute_position_classes,
};
use super::sweep::{LineMaskAnimator, LineMaskLayout};
use super::sync_engine::{
    ClockState, HighlightTickResult, SyncMeta, SyncScheduleAction, SyncState,
    compute_next_sync_action, get_line_index_at_time, update_lyrics_highlight_with_fade_durations,
};

pub const SYL_STATE_IDLE: u8 = 0;
pub const SYL_STATE_HIGHLIGHT: u8 = 1;
pub const SYL_STATE_FINISHED: u8 = 2;
pub const SYL_STATE_PRE_HIGHLIGHT: u8 = 4;

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct SyllableRuntimeState {
    pub state_bits: u8,
    pub cleanup: bool,
    pub cleanup_pending: bool,
}

impl SyllableRuntimeState {
    pub fn is_highlight(self) -> bool {
        (self.state_bits & SYL_STATE_HIGHLIGHT) != 0
    }
    pub fn is_finished(self) -> bool {
        (self.state_bits & SYL_STATE_FINISHED) != 0
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RuntimeSettings {
    pub word_by_word: bool,
    pub lightweight: bool,
    pub relax_scroll: bool,
    pub use_background_wipe: bool,
    pub elevation_em: f64,
}

impl Default for RuntimeSettings {
    fn default() -> Self {
        Self {
            word_by_word: true,
            lightweight: false,
            relax_scroll: false,
            use_background_wipe: false,
            elevation_em: CSS_LYRICS_ELEVATION_EM,
        }
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RuntimeTickOutput {
    pub highlight: HighlightTickResult,
    pub scroll_plan: Option<ScrollAnimationPlan>,
    pub bg_reflow: Option<BgVocalReflowResult>,
    pub gap_flip_anims: Vec<GapFlipAnim>,
    pub lines_started_catch_to_fill: Vec<usize>,
    pub next_sync_action: SyncScheduleAction,
}

#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RuntimeTimerOutput {
    pub finished_catch_to_fill_lines: Vec<usize>,
    pub cleaned_up_syllables: Vec<(usize, usize)>,
    pub closed_gaps: Vec<usize>,
    pub triggered_scroll_plan: Option<ScrollAnimationPlan>,
    pub reverted_user_scroll: bool,
    pub cleared_emphasis_words: Vec<(usize, usize)>,
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct LyricsPlusRuntime {
    pub lines: Vec<TimedLine>,
    pub is_word_by_word: bool,
    pub settings: RuntimeSettings,
    pub spring_config: SpringConfig,
    pub sync_state: SyncState,
    pub clock: ClockState,
    pub scroll: ScrollRuntime,
    pub gap: GapRuntimeState,
    pub mask_animators: HashMap<usize, LineMaskAnimator>,
    pub mask_total_fade_durations: HashMap<usize, f64>,
    pub mask_finished: HashSet<usize>,
    pub syllable_states: HashMap<(usize, usize), SyllableRuntimeState>,
    pub cleanup_deadlines_ms: HashMap<(usize, usize), f64>,
    pub emphasis_runtimes: HashMap<(usize, usize), WordEmphasisRuntime>,
    pub position_classes: Vec<LinePositionState>,
}

impl LyricsPlusRuntime {
    pub fn new(settings: RuntimeSettings, spring_config: SpringConfig) -> Self {
        Self {
            settings,
            spring_config,
            ..Default::default()
        }
    }

    pub fn load_lyrics(&mut self, assembled: AssembledLyrics, initial_time_sec: f64, now_ms: f64) {
        self.lines = assembled.lines;
        self.is_word_by_word = assembled.is_word_by_word && self.settings.word_by_word;
        self.sync_state.reset_for_new_lyrics();
        self.clock.reset_for_new_lyrics();
        self.clock.anchor_media_sec = initial_time_sec;
        self.clock.anchor_perf_ms = Some(now_ms);
        self.clock.last_time_ms = initial_time_sec * 1000.0;
        self.scroll.reset();
        self.gap.reset();
        self.mask_animators.clear();
        self.mask_total_fade_durations.clear();
        self.mask_finished.clear();
        self.syllable_states.clear();
        self.cleanup_deadlines_ms.clear();
        self.emphasis_runtimes.clear();

        for (line_idx, line) in self.lines.iter().enumerate() {
            for wg in &line.word_groups {
                if wg.is_growable && wg.total_non_space_chars > 0 {
                    self.emphasis_runtimes.insert(
                        (line_idx, wg.word_group_idx),
                        WordEmphasisRuntime::prepare(
                            wg.start_time_ms,
                            wg.duration_ms,
                            wg.total_non_space_chars,
                            self.settings.elevation_em,
                        ),
                    );
                }
            }
        }

        if !self.lines.is_empty() {
            let current_time_ms = initial_time_sec * 1000.0
                - self.sync_state.offset_latency_ms
                - self.sync_state.user_offset_ms;
            let predictive_time = current_time_ms - self.sync_state.suggested_line_offset_ms;
            let mut init_idx = get_line_index_at_time(&self.lines, predictive_time, 0);
            if init_idx < 0 {
                init_idx = 0;
            }
            let init_u = (init_idx as usize).min(self.lines.len() - 1);
            if self.lines[init_u].is_gap {
                self.gap.open_gap_indices.insert(init_u);
            }
            self.sync_state.current_primary_active_index = Some(init_u);
            self.sync_state.last_primary_active_index = Some(init_u);
            self.sync_state.last_active_index = init_u;
            self.sync_state.last_active_group_end_index = init_u;
            self.position_classes = compute_position_classes(self.lines.len(), init_u);
        } else {
            self.position_classes.clear();
        }
    }

    pub fn register_line_mask_layout(&mut self, line_idx: usize, layout: &LineMaskLayout) {
        self.mask_total_fade_durations
            .insert(line_idx, layout.total_fade_duration_ms);
        let animator = LineMaskAnimator::from_layout(
            layout,
            &self.spring_config,
            self.settings.use_background_wipe,
        );
        self.mask_animators.insert(line_idx, animator);
    }

    pub fn invalidate_mask_animators(&mut self) {
        for animator in self.mask_animators.values_mut() {
            animator.dispose();
        }
        self.mask_animators.clear();
        self.mask_total_fade_durations.clear();
    }

    pub fn set_playback_state(&mut self, is_playing: bool, now_ms: f64) {
        self.clock.set_playback_state(is_playing, now_ms);
        self.sync_active_animations_playback_state(now_ms);
    }

    pub fn sync_active_animations_playback_state(&mut self, now_ms: f64) {
        let is_playing = self.clock.is_playing;
        let rate = self.clock.effective_playback_rate();
        let word_off = if self.is_word_by_word {
            WORD_OFFSET_MS
        } else {
            0.0
        };
        let lyric_ms = self.clock.effective_lyric_time_ms(
            now_ms,
            self.sync_state.offset_latency_ms,
            self.sync_state.user_offset_ms,
        ) - word_off;

        for &line_idx in &self.sync_state.active_line_indices {
            if let Some(line) = self.lines.get(line_idx) {
                let rel = lyric_ms - line.start_time_ms;
                if let Some(anim) = self.mask_animators.get_mut(&line_idx) {
                    if is_playing {
                        anim.sync(rel, true, rate, now_ms);
                    } else {
                        anim.pause(Some(rel), now_ms);
                    }
                }
                for wg in &line.word_groups {
                    if wg.is_growable
                        && let Some(em) = self
                            .emphasis_runtimes
                            .get_mut(&(line_idx, wg.word_group_idx))
                        && em.triggered
                    {
                        em.sync(lyric_ms, is_playing, rate, now_ms);
                    }
                }
            }
        }
    }

    pub fn on_lyric_click(&mut self, line_idx: usize, now_ms: f64) -> Option<f64> {
        let line = self.lines.get(line_idx)?;
        let start_sec = line.start_time_ms / 1000.0;
        Some(
            self.clock
                .on_lyric_click(start_sec, self.sync_state.user_offset_ms, now_ms),
        )
    }

    pub fn set_user_offset(&mut self, offset_ms: f64) -> bool {
        self.sync_state.set_user_offset(offset_ms)
    }

    pub fn set_user_scrolled(&mut self, is_user_scrolling: bool, now_ms: f64) {
        self.scroll.set_user_scrolled(is_user_scrolling, now_ms);
    }

    pub fn update_current_tick(
        &mut self,
        current_time_sec: f64,
        now_ms: f64,
        sync_meta: Option<SyncMeta>,
        geoms: &[LineGeometry],
        container: &ScrollContainerGeometry,
        visible_indices: &HashSet<usize>,
        bg_heights_by_line: &HashMap<usize, f64>,
        measured_gap_heights: &[f64],
    ) -> RuntimeTickOutput {
        let (raw_ms, is_force_scroll) = self.clock.ingest_tick(current_time_sec, now_ms, sync_meta);
        self.run_highlight_tick(
            raw_ms,
            is_force_scroll,
            now_ms,
            geoms,
            container,
            visible_indices,
            bg_heights_by_line,
            measured_gap_heights,
        )
    }

    pub fn run_highlight_tick(
        &mut self,
        raw_media_ms: f64,
        is_force_scroll: bool,
        now_ms: f64,
        geoms: &[LineGeometry],
        container: &ScrollContainerGeometry,
        visible_indices: &HashSet<usize>,
        bg_heights_by_line: &HashMap<usize, f64>,
        measured_gap_heights: &[f64],
    ) -> RuntimeTickOutput {
        self.scroll.prune_finished(now_ms);

        let anchor_before = self.sync_state.current_primary_active_index;
        let highlight = update_lyrics_highlight_with_fade_durations(
            &self.lines,
            &mut self.sync_state,
            raw_media_ms,
            is_force_scroll,
            self.is_word_by_word,
            self.scroll.is_user_controlling_scroll,
            Some(&self.mask_total_fade_durations),
        );

        let active_set: HashSet<usize> = highlight.active_indices.iter().copied().collect();

        let mut bg_toggled: Vec<BgVocalToggleEvent> = Vec::new();
        let mut bg_shifts: Vec<LayoutShift> = Vec::new();
        if highlight.active_set_changed {
            for &idx in &highlight.deactivating_indices {
                if self.lines.get(idx).is_some_and(|l| l.has_background_vocals) {
                    let h = bg_heights_by_line.get(&idx).copied().unwrap_or(0.0);
                    bg_toggled.push(BgVocalToggleEvent {
                        line_index: idx,
                        expanding: false,
                        bg_height_px: h,
                    });
                    if h >= 0.5 {
                        bg_shifts.push(LayoutShift { idx, shift: -h });
                    }
                }
            }
            for &idx in &highlight.activating_indices {
                if self.lines.get(idx).is_some_and(|l| l.has_background_vocals) {
                    let h = bg_heights_by_line.get(&idx).copied().unwrap_or(0.0);
                    bg_toggled.push(BgVocalToggleEvent {
                        line_index: idx,
                        expanding: true,
                        bg_height_px: h,
                    });
                    if h >= 0.5 {
                        bg_shifts.push(LayoutShift { idx, shift: h });
                    }
                }
            }
        }

        let mut scroll_plan: Option<ScrollAnimationPlan> = None;
        let mut gap_flip_anims: Vec<GapFlipAnim> = Vec::new();
        let mut scroll_animated = false;

        if highlight.should_scroll {
            if let Some(target_idx) = highlight.primary_active_index {
                let gap_plan = plan_gap_changes(
                    &self.lines,
                    &mut self.gap,
                    Some(target_idx),
                    highlight.is_seek,
                    &highlight.active_indices,
                    &active_set,
                    measured_gap_heights,
                );

                let mut gap_shifts: Vec<LayoutShift> = Vec::new();
                if !gap_plan.to_open.is_empty() && !(self.gap.cached_gap_height > 0.0) {
                    gap_shifts = self.gap.sync_gap_layout(
                        &self.lines,
                        Some(target_idx),
                        is_force_scroll,
                        &highlight.active_indices,
                        &active_set,
                        measured_gap_heights,
                        now_ms,
                    );
                } else {
                    let gap_h = self.gap.cached_gap_height;
                    for &g in &gap_plan.to_open {
                        self.gap.open_gap_indices.insert(g);
                        if gap_h > 0.0 {
                            gap_shifts.push(LayoutShift {
                                idx: g,
                                shift: gap_h,
                            });
                        }
                    }
                    for &g in &gap_plan.to_close {
                        self.gap.open_gap_indices.remove(&g);
                        if gap_h > 0.0 {
                            gap_shifts.push(LayoutShift {
                                idx: g,
                                shift: -gap_h,
                            });
                        }
                    }
                    for &g in &gap_plan.schedule_close {
                        self.gap.schedule_gap_close(g, now_ms);
                    }
                }

                let mut combined_shifts = gap_shifts.clone();
                combined_shifts.extend_from_slice(&bg_shifts);

                let ref_idx = anchor_before.unwrap_or(0);
                let snapshot = capture_scroll_snapshot(
                    geoms,
                    container,
                    target_idx,
                    ref_idx,
                    visible_indices,
                    &combined_shifts,
                );

                let pending_gap_shifts: &[LayoutShift] =
                    if is_force_scroll { &[] } else { &gap_shifts };

                let scroll_t0_before = self.scroll.scroll_anim_t0_ms;
                let click_seek = self.clock.is_click_seek_active(now_ms);
                scroll_plan = self.scroll.scroll_to_active_line(
                    geoms,
                    &snapshot,
                    &self.spring_config,
                    highlight.scroll_duration_ms,
                    self.settings.relax_scroll,
                    self.settings.lightweight,
                    is_force_scroll,
                    false,
                    click_seek,
                    highlight.scroll_gap_t,
                    self.sync_state.last_active_index,
                    self.sync_state.last_active_group_end_index,
                    pending_gap_shifts,
                    now_ms,
                );
                scroll_animated = is_force_scroll
                    || (self.scroll.scroll_anim_t0_ms - scroll_t0_before).abs() > f64::EPSILON;

                self.position_classes = compute_position_classes(self.lines.len(), target_idx);
            }
        } else if highlight.active_set_changed {
            for &idx in &highlight.active_indices {
                if self.lines.get(idx).is_some_and(|l| l.is_gap) {
                    self.gap.cancel_gap_close(idx);
                    if !self.gap.open_gap_indices.contains(&idx) {
                        let mh = measured_gap_heights.get(idx).copied().unwrap_or(0.0);
                        let adj = open_gap_unanimated(
                            &self.lines,
                            geoms,
                            &mut self.gap,
                            idx,
                            container.scroll_top,
                            container.scroll_height,
                            container.client_height,
                            mh,
                        );
                        if let Some(next_top) = adj.new_scroll_top {
                            self.scroll.current_scroll_offset = -next_top;
                            if let Some(p) = &mut self.scroll.pending_update {
                                *p -= adj.applied_scroll_delta;
                            }
                        }
                        if let Some(shift) = adj.flip_shift {
                            let anims = compute_gap_flip_anims(
                                &self.lines,
                                &[shift],
                                visible_indices,
                                self.scroll.is_user_controlling_scroll,
                            );
                            for a in &anims {
                                self.scroll.push_additive_flip(
                                    a.line_index,
                                    a.start_translate_y_px,
                                    a.duration_ms,
                                    FlipEasing::FlatCubicBezier,
                                    a.delay_ms,
                                    now_ms,
                                );
                            }
                            gap_flip_anims.extend(anims);
                        }
                    }
                }
            }
            if self.scroll.is_user_controlling_scroll {
                self.gap.schedule_hidden_gap_closes(&active_set, now_ms);
            }
        }

        for &idx in &highlight.activating_indices {
            self.mask_finished.remove(&idx);
            if let Some(anim) = self.mask_animators.get_mut(&idx)
                && anim.filling
            {
                anim.cancel_fill(now_ms);
            }
        }

        let mut lines_started_catch_to_fill = Vec::new();
        for &idx in &highlight.deactivating_indices {
            if self.reset_line_syllables(idx, is_force_scroll, now_ms) {
                lines_started_catch_to_fill.push(idx);
            }
        }

        let bg_reflow = if !bg_toggled.is_empty() {
            let reanchor = !scroll_animated && !self.scroll.is_user_controlling_scroll;
            Some(self.scroll.animate_bg_vocal_reflow(
                self.lines.len(),
                &bg_toggled,
                reanchor,
                anchor_before.or(self.sync_state.current_primary_active_index),
                Some(container),
                visible_indices,
                now_ms,
            ))
        } else {
            None
        };

        self.update_active_syllables(
            highlight.effective_time_ms,
            &highlight.active_indices,
            now_ms,
        );

        let next_sync_action = compute_next_sync_action(
            self.clock.is_playing,
            false,
            !self.lines.is_empty(),
            highlight.effective_time_ms,
            highlight.next_boundary_ms,
            self.clock.effective_playback_rate(),
        );

        RuntimeTickOutput {
            highlight,
            scroll_plan,
            bg_reflow,
            gap_flip_anims,
            lines_started_catch_to_fill,
            next_sync_action,
        }
    }

    fn update_active_syllables(
        &mut self,
        mut current_time_ms: f64,
        active_indices: &[usize],
        now_ms: f64,
    ) {
        if active_indices.is_empty() {
            return;
        }
        if self.is_word_by_word {
            current_time_ms -= WORD_OFFSET_MS;
        }
        let is_playing = self.clock.is_playing;
        let rate = self.clock.effective_playback_rate();

        for &line_idx in active_indices {
            let Some(line) = self.lines.get(line_idx).cloned() else {
                continue;
            };
            let relative_time = current_time_ms - line.start_time_ms;
            let fade_dur = self
                .mask_total_fade_durations
                .get(&line_idx)
                .copied()
                .unwrap_or(line.end_time_ms - line.start_time_ms);

            if self.mask_finished.contains(&line_idx) && relative_time < fade_dur {
                self.mask_finished.remove(&line_idx);
            }

            let mut dispose_animator = false;
            if let Some(anim) = self.mask_animators.get_mut(&line_idx) {
                if relative_time >= anim.total_fade_duration {
                    anim.dispose();
                    dispose_animator = true;
                    self.mask_finished.insert(line_idx);
                    for syl_idx in 0..line.syllables.len() {
                        let st = self.syllable_states.entry((line_idx, syl_idx)).or_default();
                        st.state_bits = SYL_STATE_HIGHLIGHT | SYL_STATE_FINISHED;
                    }
                } else {
                    anim.sync(relative_time, is_playing, rate, now_ms);
                }
            }
            if dispose_animator {
                self.mask_animators.remove(&line_idx);
            }

            for (syl_idx, syl) in line.syllables.iter().enumerate() {
                let st_entry = self.syllable_states.entry((line_idx, syl_idx)).or_default();
                let st = st_entry.state_bits;
                let has_highlight = (st & SYL_STATE_HIGHLIGHT) != 0;
                let has_finished = (st & SYL_STATE_FINISHED) != 0;
                let is_first_in_word = line
                    .word_groups
                    .get(syl.word_group_idx)
                    .and_then(|wg| wg.syllable_indices.first())
                    .is_some_and(|&first_si| first_si == syl_idx);

                if current_time_ms >= syl.start_time_ms && current_time_ms <= syl.end_time_ms {
                    if !has_highlight {
                        st_entry.state_bits = (st & !SYL_STATE_PRE_HIGHLIGHT) | SYL_STATE_HIGHLIGHT;
                        if syl.is_growable
                            && is_first_in_word
                            && let Some(em) = self
                                .emphasis_runtimes
                                .get_mut(&(line_idx, syl.word_group_idx))
                        {
                            em.trigger(current_time_ms, is_playing, rate, now_ms);
                        }
                    }
                    if has_finished {
                        st_entry.state_bits &= !SYL_STATE_FINISHED;
                    }
                    if has_highlight
                        && syl.is_growable
                        && is_first_in_word
                        && let Some(em) = self
                            .emphasis_runtimes
                            .get_mut(&(line_idx, syl.word_group_idx))
                    {
                        if em.triggered {
                            em.sync(current_time_ms, is_playing, rate, now_ms);
                        } else {
                            em.trigger(current_time_ms, is_playing, rate, now_ms);
                        }
                    }
                } else if current_time_ms > syl.end_time_ms {
                    if !has_finished {
                        if !has_highlight {
                            st_entry.state_bits =
                                (st & !SYL_STATE_PRE_HIGHLIGHT) | SYL_STATE_HIGHLIGHT;
                            if syl.is_growable
                                && is_first_in_word
                                && let Some(em) = self
                                    .emphasis_runtimes
                                    .get_mut(&(line_idx, syl.word_group_idx))
                            {
                                em.trigger(current_time_ms, is_playing, rate, now_ms);
                            }
                        }
                        st_entry.state_bits |= SYL_STATE_FINISHED;
                    }
                } else if has_highlight || has_finished {
                    self.reset_single_syllable(line_idx, syl_idx, &line, true, false, now_ms);
                }
            }
        }
    }

    fn reset_line_syllables(&mut self, line_idx: usize, no_fade: bool, now_ms: f64) -> bool {
        let Some(line) = self.lines.get(line_idx).cloned() else {
            return false;
        };
        let was_mask_finished = self.mask_finished.remove(&line_idx);

        let should_fill = if !no_fade && !was_mask_finished {
            if let Some(anim) = self.mask_animators.get_mut(&line_idx) {
                let cur_t = anim.get_current_time(now_ms);
                cur_t > 0.0 && cur_t < anim.total_fade_duration
            } else {
                false
            }
        } else {
            false
        };

        if should_fill {
            for (syl_idx, syl) in line.syllables.iter().enumerate() {
                self.cleanup_deadlines_ms.remove(&(line_idx, syl_idx));
                let st = self.syllable_states.entry((line_idx, syl_idx)).or_default();
                st.cleanup = false;
                st.cleanup_pending = false;
                st.state_bits = SYL_STATE_HIGHLIGHT | SYL_STATE_FINISHED;

                let is_first_in_word = line
                    .word_groups
                    .get(syl.word_group_idx)
                    .and_then(|wg| wg.syllable_indices.first())
                    .is_some_and(|&first_si| first_si == syl_idx);
                if syl.is_growable
                    && is_first_in_word
                    && let Some(em) = self
                        .emphasis_runtimes
                        .get_mut(&(line_idx, syl.word_group_idx))
                {
                    if em.is_running(now_ms) {
                        em.defer_cleanup_and_start_fall(now_ms);
                    } else {
                        em.clear();
                    }
                }
            }

            if let Some(anim) = self.mask_animators.get_mut(&line_idx) {
                let completed_immediately = anim.fill_to_end(FILL_TO_END_DURATION_MS, now_ms);
                if completed_immediately {
                    self.mask_animators.remove(&line_idx);
                    self.finish_catch_to_fill_cleanup(line_idx, now_ms);
                    return false;
                }
                return true;
            }
        }

        if let Some(mut anim) = self.mask_animators.remove(&line_idx) {
            anim.dispose();
        }

        for syl_idx in 0..line.syllables.len() {
            self.reset_single_syllable(line_idx, syl_idx, &line, no_fade, true, now_ms);
        }
        false
    }

    fn finish_catch_to_fill_cleanup(&mut self, line_idx: usize, now_ms: f64) {
        if self.sync_state.active_line_indices.contains(&line_idx) {
            return;
        }
        let Some(line) = self.lines.get(line_idx).cloned() else {
            return;
        };
        for (syl_idx, syl) in line.syllables.iter().enumerate() {
            let has_chars = !syl.graphemes.is_empty();
            let st = self.syllable_states.entry((line_idx, syl_idx)).or_default();
            if has_chars {
                st.cleanup = true;
                st.cleanup_pending = true;
                self.cleanup_deadlines_ms
                    .insert((line_idx, syl_idx), now_ms + SYLLABLE_CLEANUP_DELAY_MS);
            } else if st.state_bits != SYL_STATE_IDLE {
                st.state_bits = SYL_STATE_IDLE;
                st.cleanup = false;
                st.cleanup_pending = false;
            }
        }
    }

    fn reset_single_syllable(
        &mut self,
        line_idx: usize,
        syl_idx: usize,
        line: &TimedLine,
        no_fade: bool,
        defer_emphasis: bool,
        now_ms: f64,
    ) {
        let Some(syl) = line.syllables.get(syl_idx) else {
            return;
        };
        self.cleanup_deadlines_ms.remove(&(line_idx, syl_idx));

        let is_first_in_word = line
            .word_groups
            .get(syl.word_group_idx)
            .and_then(|wg| wg.syllable_indices.first())
            .is_some_and(|&first_si| first_si == syl_idx);
        if syl.is_growable
            && is_first_in_word
            && let Some(em) = self
                .emphasis_runtimes
                .get_mut(&(line_idx, syl.word_group_idx))
        {
            if defer_emphasis && !no_fade && em.is_running(now_ms) {
                em.defer_cleanup_and_start_fall(now_ms);
            } else {
                em.clear();
            }
        }

        let has_chars = !syl.graphemes.is_empty();
        let st = self.syllable_states.entry((line_idx, syl_idx)).or_default();
        st.cleanup_pending = false;
        let was_active = (st.state_bits & (SYL_STATE_HIGHLIGHT | SYL_STATE_FINISHED)) != 0;

        if no_fade || !was_active || !has_chars {
            st.state_bits = SYL_STATE_IDLE;
            st.cleanup = false;
        } else {
            st.state_bits |= SYL_STATE_FINISHED;
            st.cleanup = true;
            st.cleanup_pending = true;
            self.cleanup_deadlines_ms
                .insert((line_idx, syl_idx), now_ms + SYLLABLE_CLEANUP_DELAY_MS);
        }
    }

    pub fn poll_timers(
        &mut self,
        now_ms: f64,
        geoms: &[LineGeometry],
        container: &ScrollContainerGeometry,
        visible_indices: &HashSet<usize>,
        measured_gap_heights: &[f64],
    ) -> RuntimeTimerOutput {
        let mut out = RuntimeTimerOutput::default();
        self.scroll.prune_finished(now_ms);

        let mut done_fills: Vec<usize> = Vec::new();
        for (&line_idx, anim) in &mut self.mask_animators {
            if anim.poll_fill_done(now_ms) {
                done_fills.push(line_idx);
            }
        }
        done_fills.sort_unstable();
        for line_idx in done_fills {
            self.mask_animators.remove(&line_idx);
            self.finish_catch_to_fill_cleanup(line_idx, now_ms);
            out.finished_catch_to_fill_lines.push(line_idx);
        }

        let mut expired_cleanups: Vec<(usize, usize)> = self
            .cleanup_deadlines_ms
            .iter()
            .filter(|(_, dl)| now_ms >= **dl)
            .map(|(&k, _)| k)
            .collect();
        expired_cleanups.sort_unstable();
        for key in expired_cleanups {
            self.cleanup_deadlines_ms.remove(&key);
            if let Some(st) = self.syllable_states.get_mut(&key) {
                st.state_bits = SYL_STATE_IDLE;
                st.cleanup = false;
                st.cleanup_pending = false;
            }
            out.cleaned_up_syllables.push(key);
        }

        let expired_gaps = self.gap.poll_expired_gap_closes(now_ms);
        for g_idx in expired_gaps {
            if !self.gap.open_gap_indices.contains(&g_idx)
                || self.sync_state.active_line_indices.contains(&g_idx)
            {
                continue;
            }
            if self.scroll.is_user_controlling_scroll {
                let mh = measured_gap_heights.get(g_idx).copied().unwrap_or(0.0);
                let adj = close_gap_unanimated(
                    &self.lines,
                    geoms,
                    &mut self.gap,
                    g_idx,
                    container.scroll_top,
                    container.scroll_height,
                    container.client_height,
                    mh,
                );
                if let Some(next_top) = adj.new_scroll_top {
                    self.scroll.current_scroll_offset = -next_top;
                    if let Some(p) = &mut self.scroll.pending_update {
                        *p -= adj.applied_scroll_delta;
                    }
                }
                if let Some(shift) = adj.flip_shift {
                    for a in compute_gap_flip_anims(&self.lines, &[shift], visible_indices, true) {
                        self.scroll.push_additive_flip(
                            a.line_index,
                            a.start_translate_y_px,
                            a.duration_ms,
                            FlipEasing::FlatCubicBezier,
                            a.delay_ms,
                            now_ms,
                        );
                    }
                }
                out.closed_gaps.push(g_idx);
                continue;
            }

            if Some(g_idx) == self.sync_state.current_primary_active_index {
                continue;
            }
            if let Some(primary_idx) = self.sync_state.current_primary_active_index {
                let mut h = self.gap.cached_gap_height;
                if !(h > 0.0) {
                    let mh = measured_gap_heights.get(g_idx).copied().unwrap_or(0.0);
                    if mh > 0.0 {
                        h = mh;
                        self.gap.cached_gap_height = h;
                    }
                }
                if h > 0.0 {
                    let shift = LayoutShift {
                        idx: g_idx,
                        shift: -h,
                    };
                    let snapshot = capture_scroll_snapshot(
                        geoms,
                        container,
                        primary_idx,
                        primary_idx,
                        visible_indices,
                        &[shift],
                    );
                    self.gap.open_gap_indices.remove(&g_idx);
                    if let Some(plan) = self.scroll.scroll_to_active_line(
                        geoms,
                        &snapshot,
                        &self.spring_config,
                        300.0,
                        self.settings.relax_scroll,
                        self.settings.lightweight,
                        false,
                        false,
                        false,
                        self.sync_state.scroll_gap_t,
                        self.sync_state.last_active_index,
                        self.sync_state.last_active_group_end_index,
                        &[shift],
                        now_ms,
                    ) {
                        out.triggered_scroll_plan = Some(plan);
                    }
                    out.closed_gaps.push(g_idx);
                }
            }
        }

        let primary_top = self
            .sync_state
            .current_primary_active_index
            .and_then(|idx| geoms.get(idx))
            .map(|g| g.offset_top);
        if let Some(pending_translate_y) =
            self.scroll
                .poll_unlock(now_ms, primary_top, container.scroll_padding_top)
            && let Some(primary_idx) = self.sync_state.current_primary_active_index
        {
            let snapshot = capture_scroll_snapshot(
                geoms,
                container,
                primary_idx,
                primary_idx,
                visible_indices,
                &[],
            );
            if let Some(plan) = self.scroll.animate_scroll(
                geoms,
                &snapshot,
                pending_translate_y,
                &self.spring_config,
                300.0,
                self.settings.relax_scroll,
                self.settings.lightweight,
                false,
                false,
                self.sync_state.scroll_gap_t,
                self.sync_state.last_active_index,
                self.sync_state.last_active_group_end_index,
                &[],
                now_ms,
            ) {
                out.triggered_scroll_plan = Some(plan);
            }
        }

        if self.scroll.poll_user_scroll_idle(now_ms) {
            out.reverted_user_scroll = true;
            let active_set: HashSet<usize> = self
                .sync_state
                .active_line_indices
                .iter()
                .copied()
                .collect();
            let mut open_sorted: Vec<usize> = self.gap.open_gap_indices.iter().copied().collect();
            open_sorted.sort_unstable();
            for g_idx in open_sorted {
                if active_set.contains(&g_idx) {
                    continue;
                }
                self.gap.cancel_gap_close(g_idx);
                let mh = measured_gap_heights.get(g_idx).copied().unwrap_or(0.0);
                close_gap_unanimated(
                    &self.lines,
                    geoms,
                    &mut self.gap,
                    g_idx,
                    container.scroll_top,
                    container.scroll_height,
                    container.client_height,
                    mh,
                );
                out.closed_gaps.push(g_idx);
            }
            if let Some(primary_idx) = self.sync_state.current_primary_active_index {
                let snapshot = capture_scroll_snapshot(
                    geoms,
                    container,
                    primary_idx,
                    primary_idx,
                    visible_indices,
                    &[],
                );
                if let Some(plan) = self.scroll.scroll_to_active_line(
                    geoms,
                    &snapshot,
                    &self.spring_config,
                    300.0,
                    self.settings.relax_scroll,
                    self.settings.lightweight,
                    true,
                    false,
                    false,
                    self.sync_state.scroll_gap_t,
                    self.sync_state.last_active_index,
                    self.sync_state.last_active_group_end_index,
                    &[],
                    now_ms,
                ) {
                    out.triggered_scroll_plan = Some(plan);
                }
            }
        }

        for (&key, em) in &mut self.emphasis_runtimes {
            if em.poll_deferred_cleanup(now_ms) {
                out.cleared_emphasis_words.push(key);
            }
        }

        out
    }

    pub fn eval_line_translate_y(&self, line_idx: usize, now_ms: f64) -> f64 {
        self.scroll.eval_line_total_translate_y(line_idx, now_ms)
    }

    pub fn eval_syllable_mask_x_px(
        &self,
        line_idx: usize,
        target_id: usize,
        now_ms: f64,
    ) -> Option<f64> {
        self.mask_animators
            .get(&line_idx)
            .and_then(|anim| anim.eval_target_x_px(target_id, now_ms))
    }

    pub fn eval_emphasis_char(
        &self,
        line_idx: usize,
        word_group_idx: usize,
        char_idx: usize,
        now_ms: f64,
    ) -> EmphasisSample {
        self.emphasis_runtimes
            .get(&(line_idx, word_group_idx))
            .map(|em| em.eval_char_sample(char_idx, now_ms))
            .unwrap_or(EmphasisSample {
                translate_x_em: 0.0,
                translate_y_em: 0.0,
                scale: 1.0,
                glow_opacity: 0.0,
                is_active: false,
            })
    }

    pub fn is_line_catching_to_fill(&self, line_idx: usize) -> bool {
        self.mask_animators
            .get(&line_idx)
            .is_some_and(|a| a.filling)
    }
}
