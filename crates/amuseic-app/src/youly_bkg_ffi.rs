use amuseic_lyrics::youly::dynamic_bkg::{
    MeshFrameInput, MeshPipelineState, MeshPostParams, make_pinch_mesh, step_mesh_frame,
};

#[repr(C)]
pub struct YouLyPinchMeshFFI {
    pub vertices: *mut f32,
    pub vertex_floats: usize,
    pub indices: *mut u16,
    pub index_count: usize,
}

#[unsafe(no_mangle)]
pub extern "C" fn youly_make_pinch_mesh(
    landscape: bool,
    strength: f64,
    preset_idx: i32,
) -> YouLyPinchMeshFFI {
    let idx = if preset_idx >= 0 {
        (preset_idx as usize) % 5
    } else {
        0
    };
    let geom = make_pinch_mesh(landscape, strength, idx);
    let mut verts = geom.vertices.into_boxed_slice();
    let mut idxs = geom.indices.into_boxed_slice();
    let v_len = verts.len();
    let i_len = idxs.len();
    let v_ptr = verts.as_mut_ptr();
    let i_ptr = idxs.as_mut_ptr();
    std::mem::forget(verts);
    std::mem::forget(idxs);
    YouLyPinchMeshFFI {
        vertices: v_ptr,
        vertex_floats: v_len,
        indices: i_ptr,
        index_count: i_len,
    }
}

#[unsafe(no_mangle)]
pub unsafe extern "C" fn youly_free_pinch_mesh(mesh: YouLyPinchMeshFFI) {
    unsafe {
        if !mesh.vertices.is_null() && mesh.vertex_floats > 0 {
            let _ = Box::from_raw(std::ptr::slice_from_raw_parts_mut(
                mesh.vertices,
                mesh.vertex_floats,
            ));
        }
        if !mesh.indices.is_null() && mesh.index_count > 0 {
            let _ = Box::from_raw(std::ptr::slice_from_raw_parts_mut(
                mesh.indices,
                mesh.index_count,
            ));
        }
    }
}

/// Opaque per-renderer animation state (spectrum envelopes, warp clock, blur and
/// saturation easing, crossfade). The Qt renderer owns one and never reads it:
/// every number the GPU gets comes out of `youly_mesh_step`.
pub struct YouLyMeshState {
    state: MeshPipelineState,
}

#[unsafe(no_mangle)]
pub extern "C" fn youly_mesh_state_new() -> *mut YouLyMeshState {
    Box::into_raw(Box::new(YouLyMeshState {
        state: MeshPipelineState::default(),
    }))
}

/// # Safety
/// `state` must come from `youly_mesh_state_new` and must not be used afterwards.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn youly_mesh_state_free(state: *mut YouLyMeshState) {
    if !state.is_null() {
        drop(unsafe { Box::from_raw(state) });
    }
}

/// A new artwork was swapped in: restart the crossfade at 0.
///
/// # Safety
/// `state` must be a live pointer from `youly_mesh_state_new`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn youly_mesh_state_begin_transition(state: *mut YouLyMeshState) {
    if let Some(s) = unsafe { state.as_mut() } {
        s.state.begin_artwork_transition();
    }
}

#[repr(C)]
pub struct YouLyFrameInput {
    pub canvas_w: u32,
    pub canvas_h: u32,
    pub css_w: f64,
    pub dt_sec: f64,
    pub lightweight: bool,
    pub reduced_motion: bool,
    pub pinch_enabled: bool,
    pub playing: bool,
    /// `[low, mid, high, overall]`, each 0..1.
    pub audio_energy: [f64; 4],
    pub black_scrim: f64,
    pub white_scrim: f64,
    pub brightness: f64,
    pub contrast: f64,
    pub saturate: f64,
    pub hue_rotate: f64,
    pub opacity: f64,
    pub blur_scale: f64,
    pub pinch_strength: f64,
    pub mesh_warp_time_scale: f64,
}

#[repr(C)]
pub struct YouLyFrameOutput {
    pub models: [f32; 48],
    pub mix: f32,
    pub black_scrim: f32,
    pub instance_step: f32,
    pub contrast: f32,
    pub saturation: f32,
    pub blur_sigma: f32,
    pub blur_radius: i32,
    pub pinch_mix: f32,
    pub warp_mix: f32,
    pub white_scrim: f32,
    pub brightness: f32,
    pub grade: f32,
    pub dither_step: f32,
    pub hue_rotate: f32,
    pub opacity: f32,
}

/// Advances one frame and fills `out` with what the three passes need.
///
/// # Safety
/// All three pointers must be valid; `state` from `youly_mesh_state_new`.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn youly_mesh_step(
    state: *mut YouLyMeshState,
    input: *const YouLyFrameInput,
    out: *mut YouLyFrameOutput,
) {
    let (Some(state), Some(input), Some(out)) = (
        unsafe { state.as_mut() },
        unsafe { input.as_ref() },
        unsafe { out.as_mut() },
    ) else {
        return;
    };
    let post = MeshPostParams {
        brightness: input.brightness,
        saturate: input.saturate,
        pre_saturate: 1.0,
        contrast: input.contrast,
        hue_rotate: input.hue_rotate,
        opacity: input.opacity,
        black_scrim: input.black_scrim,
        white_scrim: input.white_scrim,
        blur_scale: input.blur_scale,
        pinch_strength: input.pinch_strength,
        mesh_warp_time_scale: input.mesh_warp_time_scale,
    };
    let frame = MeshFrameInput {
        canvas_w: input.canvas_w,
        canvas_h: input.canvas_h,
        css_w: input.css_w,
        dt_sec: input.dt_sec,
        lightweight: input.lightweight,
        reduced_motion: input.reduced_motion,
        pinch_enabled: input.pinch_enabled,
        playing: input.playing,
        audio_energy: input.audio_energy,
    };
    let u = step_mesh_frame(&mut state.state, &post, &frame);
    for (m, model) in u.models.iter().enumerate() {
        out.models[m * 16..(m + 1) * 16].copy_from_slice(model);
    }
    out.mix = u.mix;
    out.black_scrim = u.black_scrim;
    out.instance_step = u.instance_step;
    out.contrast = u.contrast;
    out.saturation = u.saturation;
    out.blur_sigma = u.blur_sigma;
    out.blur_radius = u.blur_radius;
    out.pinch_mix = u.pinch_mix;
    out.warp_mix = u.warp_mix;
    out.white_scrim = u.white_scrim;
    out.brightness = u.brightness;
    out.grade = u.grade;
    out.dither_step = u.dither_step;
    out.hue_rotate = u.hue_rotate;
    out.opacity = u.opacity;
}

/// The freshest backdrop lanes from yourLyrics' analyzer, `[low, mid, high,
/// overall]`, each 0..1; all zero when playback is stopped or the sample is
/// older than 200 ms.
///
/// # Safety
/// `out` must point to four writable `f64`s.
#[unsafe(no_mangle)]
pub unsafe extern "C" fn youly_audio_energy(out: *mut f64) {
    if out.is_null() {
        return;
    }
    const AUDIO_RELEASE_TAU: f64 = 0.28;
    const AUDIO_BASELINE_TAU: f64 = 0.65;

    struct AudioPulseState {
        base: [f64; 4],
        env: [f64; 4],
        last: Option<std::time::Instant>,
    }

    static PULSE: std::sync::Mutex<AudioPulseState> = std::sync::Mutex::new(AudioPulseState {
        base: [0.0; 4],
        env: [0.0; 4],
        last: None,
    });

    let raw = amuseic_playback::loudness::current_backdrop_energy();
    let mut out_lanes = [0.0_f64; 4];
    if let Ok(mut st) = PULSE.lock() {
        let now = std::time::Instant::now();
        let dt = st
            .last
            .replace(now)
            .map(|prev| now.duration_since(prev).as_secs_f64().clamp(0.0, 0.1))
            .unwrap_or(1.0 / 30.0);
        let release = (-dt / AUDIO_RELEASE_TAU).exp();
        let base_alpha = 1.0 - (-dt / AUDIO_BASELINE_TAU).exp();
        for i in 0..4 {
            let level = raw[i].clamp(0.0, 1.0);
            let base = st.base[i] + (level - st.base[i]) * base_alpha;
            st.base[i] = base;
            let flux = if level > base {
                (level - base) * 2.2
            } else {
                0.0
            };
            let driven = (level * 0.6 + flux).min(1.0);
            let prev = st.env[i];
            let next = if driven > prev {
                driven
            } else {
                prev * release + driven * (1.0 - release)
            };
            st.env[i] = if next > 0.0001 { next } else { 0.0 };
            out_lanes[i] = st.env[i];
        }
    } else {
        out_lanes = raw;
    }
    unsafe { std::ptr::copy_nonoverlapping(out_lanes.as_ptr(), out, 4) };
}
