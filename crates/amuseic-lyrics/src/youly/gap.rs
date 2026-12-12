use std::collections::{HashMap, HashSet};

use serde::{Deserialize, Serialize};

use super::constants::{
    CSS_MASK_DIM_ALPHA, FLIP_EPSILON_PX, GAP_ENDED_ANIM_DURATION_MS, GAP_FLIP_DURATION_MS,
    GAP_FLIP_STAGGER_MS, GAP_HIDE_DELAY_MS, GAP_LOOP_HALF_PERIOD_MS, SCROLL_FLAT_CUBIC_BEZIER,
};
use super::easing::cubic_bezier_y;
use super::model::{GapDotSyllable, TimedLine};
use super::scroll::{LayoutShift, LineGeometry};

#[derive(Debug, Clone, Default, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GapChangePlan {
    pub to_open: Vec<usize>,
    pub to_close: Vec<usize>,
    pub schedule_close: Vec<usize>,
}

#[derive(Debug, Clone, Default, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GapRuntimeState {
    pub open_gap_indices: HashSet<usize>,
    pub gap_close_scheduled: HashSet<usize>,
    #[serde(default)]
    pub gap_close_deadlines_ms: HashMap<usize, f64>,
    pub cached_gap_height: f64,
}

impl GapRuntimeState {
    pub fn reset(&mut self) {
        self.open_gap_indices.clear();
        self.gap_close_scheduled.clear();
        self.gap_close_deadlines_ms.clear();
        self.cached_gap_height = 0.0;
    }

    pub fn cancel_gap_close(&mut self, line_idx: usize) {
        self.gap_close_scheduled.remove(&line_idx);
        self.gap_close_deadlines_ms.remove(&line_idx);
    }

    pub fn schedule_gap_close(&mut self, line_idx: usize, now_ms: f64) {
        if self.gap_close_scheduled.contains(&line_idx) {
            return;
        }
        self.gap_close_scheduled.insert(line_idx);
        self.gap_close_deadlines_ms
            .insert(line_idx, now_ms + GAP_HIDE_DELAY_MS);
    }

    pub fn poll_expired_gap_closes(&mut self, now_ms: f64) -> Vec<usize> {
        let mut expired: Vec<usize> = self
            .gap_close_deadlines_ms
            .iter()
            .filter(|(_, deadline)| now_ms >= **deadline)
            .map(|(&idx, _)| idx)
            .collect();
        expired.sort_unstable();
        for &idx in &expired {
            self.gap_close_deadlines_ms.remove(&idx);
            self.gap_close_scheduled.remove(&idx);
        }
        expired
    }

    pub fn set_gap_open(
        &mut self,
        lines: &[TimedLine],
        line_idx: usize,
        open: bool,
        measured_height: f64,
    ) -> f64 {
        let Some(line) = lines.get(line_idx) else {
            return 0.0;
        };
        if !line.is_gap || self.open_gap_indices.contains(&line_idx) == open {
            return 0.0;
        }

        if open {
            self.open_gap_indices.insert(line_idx);
            if self.cached_gap_height > 0.0 {
                return self.cached_gap_height;
            }
            if measured_height > 0.0 {
                self.cached_gap_height = measured_height;
            }
            return measured_height.max(0.0);
        }

        let mut h = self.cached_gap_height;
        if !(h > 0.0) && measured_height > 0.0 {
            h = measured_height;
            self.cached_gap_height = h;
        }
        self.open_gap_indices.remove(&line_idx);
        -h
    }

    pub fn sync_gap_layout(
        &mut self,
        lines: &[TimedLine],
        new_primary_idx: Option<usize>,
        force: bool,
        active_indices: &[usize],
        active_set: &HashSet<usize>,
        measured_gap_heights: &[f64],
        now_ms: f64,
    ) -> Vec<LayoutShift> {
        let mut out = Vec::new();
        let mut need_open = |idx: usize, state: &mut Self| {
            state.cancel_gap_close(idx);
            let mh = measured_gap_heights.get(idx).copied().unwrap_or(0.0);
            let shift = state.set_gap_open(lines, idx, true, mh);
            if shift != 0.0 {
                out.push(LayoutShift { idx, shift });
            }
        };

        if let Some(p_idx) = new_primary_idx
            && lines.get(p_idx).is_some_and(|l| l.is_gap)
        {
            need_open(p_idx, self);
        }
        for &idx in active_indices {
            if Some(idx) != new_primary_idx && lines.get(idx).is_some_and(|l| l.is_gap) {
                need_open(idx, self);
            }
        }

        if !self.open_gap_indices.is_empty() {
            let mut open_sorted: Vec<usize> = self.open_gap_indices.iter().copied().collect();
            open_sorted.sort_unstable();
            for g_idx in open_sorted {
                if Some(g_idx) == new_primary_idx || active_set.contains(&g_idx) {
                    continue;
                }
                if g_idx >= lines.len() {
                    self.open_gap_indices.remove(&g_idx);
                    continue;
                }
                if force {
                    self.schedule_gap_close(g_idx, now_ms);
                } else {
                    let mh = measured_gap_heights.get(g_idx).copied().unwrap_or(0.0);
                    let shift = self.set_gap_open(lines, g_idx, false, mh);
                    if shift != 0.0 {
                        out.push(LayoutShift { idx: g_idx, shift });
                    }
                }
            }
        }
        out
    }

    pub fn schedule_hidden_gap_closes(&mut self, active_set: &HashSet<usize>, now_ms: f64) {
        let mut open_sorted: Vec<usize> = self.open_gap_indices.iter().copied().collect();
        open_sorted.sort_unstable();
        for g_idx in open_sorted {
            if active_set.contains(&g_idx) {
                continue;
            }
            self.schedule_gap_close(g_idx, now_ms);
        }
    }
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct UnanimatedGapAdjustment {
    pub applied_scroll_delta: f64,
    pub new_scroll_top: Option<f64>,
    pub flip_shift: Option<LayoutShift>,
}

#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GapFlipAnim {
    pub line_index: usize,
    pub start_translate_y_px: f64,
    pub duration_ms: f64,
    pub delay_ms: f64,
}

pub fn open_gap_unanimated(
    lines: &[TimedLine],
    geoms: &[LineGeometry],
    gap_state: &mut GapRuntimeState,
    line_idx: usize,
    scroll_top_before: f64,
    scroll_height_before: f64,
    client_height: f64,
    measured_height: f64,
) -> UnanimatedGapAdjustment {
    let line_top_before = geoms.get(line_idx).map(|g| g.offset_top).unwrap_or(0.0);
    let max_scroll_before = (scroll_height_before - client_height).max(0.0);
    let h = gap_state.set_gap_open(lines, line_idx, true, measured_height);
    if h < FLIP_EPSILON_PX {
        return UnanimatedGapAdjustment {
            applied_scroll_delta: 0.0,
            new_scroll_top: None,
            flip_shift: None,
        };
    }

    let mut rest = h;
    let mut applied = 0.0;
    let mut new_scroll_top = None;
    if line_top_before <= scroll_top_before {
        let next_top = (scroll_top_before + h).clamp(0.0, max_scroll_before + h);
        applied = next_top - scroll_top_before;
        new_scroll_top = Some(next_top);
        rest = h - applied;
    }

    let flip_shift = if rest.abs() >= FLIP_EPSILON_PX {
        Some(LayoutShift {
            idx: line_idx,
            shift: rest,
        })
    } else {
        None
    };

    UnanimatedGapAdjustment {
        applied_scroll_delta: applied,
        new_scroll_top,
        flip_shift,
    }
}

pub fn close_gap_unanimated(
    lines: &[TimedLine],
    geoms: &[LineGeometry],
    gap_state: &mut GapRuntimeState,
    line_idx: usize,
    scroll_top_before: f64,
    scroll_height_before: f64,
    client_height: f64,
    measured_height: f64,
) -> UnanimatedGapAdjustment {
    let top_before = geoms.get(line_idx).map(|g| g.offset_top).unwrap_or(0.0);
    let max_scroll_before = (scroll_height_before - client_height).max(0.0);
    let above = top_before <= scroll_top_before;
    let shift = gap_state.set_gap_open(lines, line_idx, false, measured_height);
    if shift == 0.0 {
        return UnanimatedGapAdjustment {
            applied_scroll_delta: 0.0,
            new_scroll_top: None,
            flip_shift: None,
        };
    }

    let mut rest = shift;
    let mut applied = 0.0;
    let mut new_scroll_top = None;
    if above {
        let next_top = (scroll_top_before + shift).clamp(0.0, (max_scroll_before + shift).max(0.0));
        applied = next_top - scroll_top_before;
        new_scroll_top = Some(next_top);
        rest = shift - applied;
    }

    let flip_shift = if rest.abs() >= FLIP_EPSILON_PX {
        Some(LayoutShift {
            idx: line_idx,
            shift: rest,
        })
    } else {
        None
    };

    UnanimatedGapAdjustment {
        applied_scroll_delta: applied,
        new_scroll_top,
        flip_shift,
    }
}

pub fn compute_gap_flip_anims(
    lines: &[TimedLine],
    shifts: &[LayoutShift],
    visible_indices: &HashSet<usize>,
    is_user_controlling_scroll: bool,
) -> Vec<GapFlipAnim> {
    if shifts.is_empty() || lines.is_empty() || visible_indices.is_empty() {
        return Vec::new();
    }
    let mut vis_min = usize::MAX;
    let mut vis_max = 0usize;
    let mut any_vis = false;
    for &v in visible_indices {
        if v < vis_min {
            vis_min = v;
        }
        if v > vis_max {
            vis_max = v;
        }
        any_vis = true;
    }
    if !any_vis {
        return Vec::new();
    }

    let last = lines.len().min(vis_max + 2);
    let mut out = Vec::new();
    for g in shifts {
        let stagger = if is_user_controlling_scroll || g.shift > 0.0 {
            0.0
        } else {
            GAP_FLIP_STAGGER_MS
        };
        let mut n = 0usize;
        let start_i = (g.idx + 1).max(vis_min.saturating_sub(1));
        for i in start_i..last {
            if (-g.shift).abs() >= FLIP_EPSILON_PX {
                out.push(GapFlipAnim {
                    line_index: i,
                    start_translate_y_px: -g.shift,
                    duration_ms: GAP_FLIP_DURATION_MS,
                    delay_ms: n as f64 * stagger,
                });
            }
            if !lines[i].is_gap {
                n += 1;
            }
        }
    }
    out
}

pub fn plan_gap_changes(
    lines: &[TimedLine],
    gap_state: &mut GapRuntimeState,
    new_primary_idx: Option<usize>,
    force: bool,
    active_indices: &[usize],
    next_active_set: &HashSet<usize>,
    measured_gap_heights: &[f64],
) -> GapChangePlan {
    let mut to_open: Vec<usize> = Vec::new();
    let mut to_close: Vec<usize> = Vec::new();
    let mut schedule_close: Vec<usize> = Vec::new();

    let mut check_open = |idx: usize| {
        gap_state.cancel_gap_close(idx);
        if !gap_state.open_gap_indices.contains(&idx) && !to_open.contains(&idx) {
            to_open.push(idx);
        }
    };

    if let Some(p_idx) = new_primary_idx
        && lines.get(p_idx).is_some_and(|l| l.is_gap)
    {
        check_open(p_idx);
    }
    for &idx in active_indices {
        if Some(idx) != new_primary_idx && lines.get(idx).is_some_and(|l| l.is_gap) {
            check_open(idx);
        }
    }

    let mut open_sorted: Vec<usize> = gap_state.open_gap_indices.iter().copied().collect();
    open_sorted.sort_unstable();

    for g_idx in open_sorted {
        if Some(g_idx) == new_primary_idx || next_active_set.contains(&g_idx) {
            continue;
        }
        if g_idx >= lines.len() {
            gap_state.open_gap_indices.remove(&g_idx);
            continue;
        }
        if force || gap_state.gap_close_scheduled.contains(&g_idx) {
            schedule_close.push(g_idx);
        } else {
            if !(gap_state.cached_gap_height > 0.0)
                && let Some(&h) = measured_gap_heights.get(g_idx)
                && h > 0.0
            {
                gap_state.cached_gap_height = h;
            }
            to_close.push(g_idx);
        }
    }

    GapChangePlan {
        to_open,
        to_close,
        schedule_close,
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct GapDotVisual {
    pub progress: f64,
    pub alpha: f64,
    pub scale: f64,
}

pub fn eval_gap_dots(dots: &[GapDotSyllable], current_time_ms: f64) -> Vec<GapDotVisual> {
    dots.iter()
        .map(|dot| {
            let progress = if dot.duration_ms > 0.0 {
                ((current_time_ms - dot.start_time_ms) / dot.duration_ms).clamp(0.0, 1.0)
            } else if current_time_ms >= dot.start_time_ms {
                1.0
            } else {
                0.0
            };
            let eased = cubic_bezier_y(progress, 0.0, 0.0, 0.58, 1.0);
            let alpha = CSS_MASK_DIM_ALPHA + (1.0 - CSS_MASK_DIM_ALPHA) * eased;
            GapDotVisual {
                progress,
                alpha,
                scale: 1.0,
            }
        })
        .collect()
}

pub fn eval_gap_loop_scale(elapsed_ms: f64) -> f64 {
    if elapsed_ms <= 0.0 {
        return 1.1;
    }
    let cycle = elapsed_ms / GAP_LOOP_HALF_PERIOD_MS;
    let iter = cycle.floor() as u64;
    let frac = cycle - cycle.floor();
    let raw_t = if iter.is_multiple_of(2) {
        frac
    } else {
        1.0 - frac
    };
    let eased = cubic_bezier_y(raw_t, 0.25, 0.1, 0.25, 1.0);
    1.1 - 0.2 * eased
}

pub fn eval_gap_ended_scale(elapsed_ms: f64) -> f64 {
    if elapsed_ms <= 0.0 {
        return 1.0;
    }
    if elapsed_ms >= GAP_ENDED_ANIM_DURATION_MS {
        return 0.0;
    }
    let p = elapsed_ms / GAP_ENDED_ANIM_DURATION_MS;
    if p < 0.35 {
        let local = p / 0.35;
        let eased = cubic_bezier_y(local, 0.25, 0.1, 0.25, 1.0);
        1.0 + 0.2 * eased
    } else {
        let local = (p - 0.35) / 0.65;
        let eased = cubic_bezier_y(local, 0.25, 0.1, 0.25, 1.0);
        1.2 * (1.0 - eased)
    }
}

pub fn eval_gap_flip_translate_y(anim: &GapFlipAnim, elapsed_ms: f64) -> f64 {
    if elapsed_ms <= anim.delay_ms {
        return anim.start_translate_y_px;
    }
    let local = elapsed_ms - anim.delay_ms;
    if local >= anim.duration_ms || anim.duration_ms <= 0.0 {
        return 0.0;
    }
    let t = (local / anim.duration_ms).clamp(0.0, 1.0);
    let (x1, y1, x2, y2) = SCROLL_FLAT_CUBIC_BEZIER;
    let eased = cubic_bezier_y(t, x1, y1, x2, y2);
    anim.start_translate_y_px * (1.0 - eased)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn gap_line(idx: usize) -> TimedLine {
        TimedLine {
            index: idx,
            is_gap: true,
            ..Default::default()
        }
    }

    fn text_line(idx: usize) -> TimedLine {
        TimedLine {
            index: idx,
            is_gap: false,
            is_lyrics_line: true,
            ..Default::default()
        }
    }

    #[test]
    fn plan_gap_changes_opens_primary_and_active_gaps_and_cancels_scheduled_close() {
        let lines = vec![gap_line(0), text_line(1), gap_line(2)];
        let mut state = GapRuntimeState::default();
        state.schedule_gap_close(0, 100.0);

        let next_active: HashSet<usize> = [0, 2].into_iter().collect();
        let plan = plan_gap_changes(
            &lines,
            &mut state,
            Some(0),
            false,
            &[0, 2],
            &next_active,
            &[],
        );

        assert_eq!(plan.to_open, vec![0, 2]);
        assert!(plan.to_close.is_empty());
        assert!(plan.schedule_close.is_empty());
        assert!(!state.gap_close_scheduled.contains(&0));
    }

    #[test]
    fn plan_gap_changes_closes_inactive_gap_and_caches_measured_height() {
        let lines = vec![gap_line(0), text_line(1), gap_line(2)];
        let mut state = GapRuntimeState::default();
        state.open_gap_indices.insert(0);
        state.open_gap_indices.insert(2);
        // Index 5 is out of bounds and should be pruned from open_gap_indices.
        state.open_gap_indices.insert(5);

        let next_active: HashSet<usize> = [1].into_iter().collect();
        let measured = vec![42.0, 0.0, 36.0];
        let plan = plan_gap_changes(
            &lines,
            &mut state,
            Some(1),
            false,
            &[1],
            &next_active,
            &measured,
        );

        assert!(plan.to_open.is_empty());
        assert_eq!(plan.to_close, vec![0, 2]);
        assert!(plan.schedule_close.is_empty());
        assert_eq!(state.cached_gap_height, 42.0);
        assert!(!state.open_gap_indices.contains(&5));
    }

    #[test]
    fn plan_gap_changes_schedules_close_when_forced_or_already_scheduled() {
        let lines = vec![gap_line(0), text_line(1), gap_line(2)];
        let mut state = GapRuntimeState::default();
        state.open_gap_indices.insert(0);
        state.open_gap_indices.insert(2);
        state.schedule_gap_close(2, 500.0);

        let next_active: HashSet<usize> = [1].into_iter().collect();
        let plan_unforced =
            plan_gap_changes(&lines, &mut state, Some(1), false, &[1], &next_active, &[]);
        assert_eq!(plan_unforced.to_close, vec![0]);
        assert_eq!(plan_unforced.schedule_close, vec![2]);

        let plan_forced =
            plan_gap_changes(&lines, &mut state, Some(1), true, &[1], &next_active, &[]);
        assert!(plan_forced.to_close.is_empty());
        assert_eq!(plan_forced.schedule_close, vec![0, 2]);
    }
}
