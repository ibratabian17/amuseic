use crate::traits::PlaybackError;
use ort::session::Session;
use ort::value::Tensor;
use rustfft::num_complex::Complex32;
use rustfft::{Fft, FftPlanner};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU8, AtomicU32, Ordering};
use std::sync::{Arc, Mutex, OnceLock};

static ORT_ENV: OnceLock<ort::environment::Environment> = OnceLock::new();
static ORT_INIT_LOCK: Mutex<()> = Mutex::new(());

fn get_ort_env() -> Result<&'static ort::environment::Environment, PlaybackError> {
    if let Some(env) = ORT_ENV.get() {
        return Ok(env);
    }
    let _guard = ORT_INIT_LOCK
        .lock()
        .map_err(|_| PlaybackError::Decode("ONNX Runtime init lock poisoned".into()))?;
    if let Some(env) = ORT_ENV.get() {
        return Ok(env);
    }
    let env = ort::init()
        .build()
        .map_err(|e| PlaybackError::Decode(format!("ONNX Runtime init failed: {e}")))?;
    let _ = ORT_ENV.set(env);
    Ok(ORT_ENV.get().expect("ORT_ENV initialized"))
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Default)]
#[repr(u8)]
pub enum SingBackendMode {
    Ane = 0,
    #[default]
    OnnxGpu = 1,
    OnnxCpu = 2,
}

impl SingBackendMode {
    pub fn from_str_key(s: &str) -> Self {
        match s.trim().to_ascii_lowercase().as_str() {
            "ane" => Self::Ane,
            "onnx_cpu" | "cpu" => Self::OnnxCpu,
            _ => Self::OnnxGpu,
        }
    }

    pub fn from_u8(v: u8) -> Self {
        match v {
            0 => Self::Ane,
            2 => Self::OnnxCpu,
            _ => Self::OnnxGpu,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
#[repr(u8)]
pub enum SingModelKind {
    HtDemucs = 0,
    UvrMdxNet = 1,
}

impl Default for SingModelKind {
    fn default() -> Self {
        Self::default_for_platform()
    }
}

impl SingModelKind {
    pub fn default_for_platform() -> Self {
        Self::HtDemucs
    }

    pub fn from_str_key(s: &str) -> Self {
        match s.trim().to_ascii_lowercase().as_str() {
            "uvr" | "uvr_mdx" | "mdx" | "fast" => Self::UvrMdxNet,
            _ => Self::HtDemucs,
        }
    }

    pub fn as_str_key(self) -> &'static str {
        match self {
            Self::HtDemucs => "htdemucs",
            Self::UvrMdxNet => "uvr",
        }
    }

    pub fn from_u8(v: u8) -> Self {
        match v {
            1 => Self::UvrMdxNet,
            _ => Self::HtDemucs,
        }
    }
}

pub const DEMUCS_SAMPLE_RATE: u32 = 44_100;
pub const DEMUCS_SEGMENT_SAMPLES: usize = 343_980;
pub const DEMUCS_N_FFT: usize = 4_096;
pub const DEMUCS_HOP_LENGTH: usize = 1_024;
pub const DEMUCS_FREQ_BINS: usize = 2_048;
pub const DEMUCS_SPEC_FRAMES: usize = 336;
/// Demucs vocal output: spectrogram stem plus left and right time-domain channels.
type VocalStems = (Vec<f32>, (Vec<f32>, Vec<f32>));

const DEMUCS_PAD_LEFT: usize = 1_536;
const DEMUCS_PAD_RIGHT: usize = 1_620;
const DEMUCS_VOCAL_STEM_IDX: usize = 3;

// UVR-MDX-NET-Voc_FT.onnx parameters (44.1 kHz, primary stem = Vocals)
pub const MDX_N_FFT: usize = 7_680;
pub const MDX_HOP_LENGTH: usize = 1_024;
pub const MDX_DIM_F: usize = 3_072;
pub const MDX_DIM_T: usize = 256;
pub const MDX_SEGMENT_SAMPLES: usize = MDX_HOP_LENGTH * (MDX_DIM_T - 1);
const MDX_PAD: usize = MDX_N_FFT / 2;
const MDX_COMPENSATE: f32 = 1.021;

struct MdxNetRuntime {
    input_name: String,
    output_name: String,
    n_fft: usize,
    hop_length: usize,
    dim_f: usize,
    dim_t: usize,
    segment_samples: usize,
    compensate: f32,
    hann_window: Vec<f32>,
    istft_win_sum: Vec<f32>,
    fft_fwd: Arc<dyn Fft<f32>>,
    fft_inv: Arc<dyn Fft<f32>>,
}

impl MdxNetRuntime {
    fn new(input_name: String, output_name: String) -> Self {
        let n_fft = MDX_N_FFT;
        let hop_length = MDX_HOP_LENGTH;
        let dim_f = MDX_DIM_F;
        let dim_t = MDX_DIM_T;
        let segment_samples = MDX_SEGMENT_SAMPLES;
        let hann_window: Vec<f32> = (0..n_fft)
            .map(|i| {
                let phase = (2.0 * std::f64::consts::PI * (i as f64)) / (n_fft as f64);
                (0.5 * (1.0 - phase.cos())) as f32
            })
            .collect();
        let padded_len = (dim_t - 1) * hop_length + n_fft;
        let mut istft_win_sum = vec![0.0f32; padded_len];
        for frame in 0..dim_t {
            let start = frame * hop_length;
            for k in 0..n_fft {
                let w = hann_window[k];
                istft_win_sum[start + k] += w * w;
            }
        }
        let mut planner = FftPlanner::<f32>::new();
        let fft_fwd = planner.plan_fft_forward(n_fft);
        let fft_inv = planner.plan_fft_inverse(n_fft);
        Self {
            input_name,
            output_name,
            n_fft,
            hop_length,
            dim_f,
            dim_t,
            segment_samples,
            compensate: MDX_COMPENSATE,
            hann_window,
            istft_win_sum,
            fft_fwd,
            fft_inv,
        }
    }
}

#[cfg(target_os = "macos")]
unsafe extern "C" {
    fn amuseic_coreml_load(
        mlmodelc_path: *const std::ffi::c_char,
        err_buf: *mut std::ffi::c_char,
        err_len: usize,
    ) -> *mut std::ffi::c_void;
    fn amuseic_coreml_unload(handle: *mut std::ffi::c_void);
    fn amuseic_coreml_run(
        handle: *mut std::ffi::c_void,
        time_in: *const f32,
        time_len: usize,
        spec_in: *const f32,
        spec_len: usize,
        out_spec: *mut f32,
        out_spec_len: usize,
        out_time: *mut f32,
        out_time_len: usize,
        err_buf: *mut std::ffi::c_char,
        err_len: usize,
    ) -> i32;
    fn amuseic_coreml_input_count(handle: *mut std::ffi::c_void) -> i32;
    fn amuseic_coreml_run_mdx(
        handle: *mut std::ffi::c_void,
        spec_in: *const f32,
        dim_f: usize,
        dim_t: usize,
        out_spec: *mut f32,
        out_spec_len: usize,
        err_buf: *mut std::ffi::c_char,
        err_len: usize,
    ) -> i32;
}

#[cfg(target_os = "macos")]
struct CoreMlModelHandle(*mut std::ffi::c_void);

#[cfg(target_os = "macos")]
unsafe impl Send for CoreMlModelHandle {}

#[cfg(target_os = "macos")]
impl Drop for CoreMlModelHandle {
    fn drop(&mut self) {
        if !self.0.is_null() {
            unsafe { amuseic_coreml_unload(self.0) };
            self.0 = std::ptr::null_mut();
        }
    }
}

#[derive(Default)]
struct SingScratch {
    left: Vec<f32>,
    right: Vec<f32>,
    padded_l: Vec<f32>,
    padded_r: Vec<f32>,
    buf_l: Vec<Complex32>,
    buf_r: Vec<Complex32>,
    acc_l: Vec<f32>,
    acc_r: Vec<f32>,
}

pub struct SingModeEngine {
    model_path: Mutex<Option<PathBuf>>,
    session: Mutex<Option<Session>>,
    mdx_runtime: Mutex<Option<MdxNetRuntime>>,
    #[cfg(target_os = "macos")]
    coreml_model: Mutex<Option<CoreMlModelHandle>>,
    load_lock: Mutex<()>,
    available: AtomicBool,
    enabled: AtomicBool,
    backend_mode: AtomicU8,
    model_kind: AtomicU8,
    active_backend: Mutex<String>,
    vocal_level: AtomicU32,
    hann_window: Vec<f32>,
    istft_win_sum: Vec<f32>,
    fft_fwd: Arc<dyn Fft<f32>>,
    fft_inv: Arc<dyn Fft<f32>>,
    scratch: Mutex<SingScratch>,
}

impl Default for SingModeEngine {
    fn default() -> Self {
        Self::new()
    }
}

impl SingModeEngine {
    pub fn new() -> Self {
        let hann_window: Vec<f32> = (0..DEMUCS_N_FFT)
            .map(|i| {
                let phase = (2.0 * std::f64::consts::PI * (i as f64)) / (DEMUCS_N_FFT as f64);
                (0.5 * (1.0 - phase.cos())) as f32
            })
            .collect();
        let padded_len = (DEMUCS_SPEC_FRAMES - 1) * DEMUCS_HOP_LENGTH + DEMUCS_N_FFT;
        let mut istft_win_sum = vec![0.0f32; padded_len];
        for frame in 0..DEMUCS_SPEC_FRAMES {
            let start = frame * DEMUCS_HOP_LENGTH;
            for k in 0..DEMUCS_N_FFT {
                let w = hann_window[k];
                istft_win_sum[start + k] += w * w;
            }
        }
        let mut planner = FftPlanner::<f32>::new();
        let fft_fwd = planner.plan_fft_forward(DEMUCS_N_FFT);
        let fft_inv = planner.plan_fft_inverse(DEMUCS_N_FFT);
        Self {
            model_path: Mutex::new(None),
            session: Mutex::new(None),
            mdx_runtime: Mutex::new(None),
            #[cfg(target_os = "macos")]
            coreml_model: Mutex::new(None),
            load_lock: Mutex::new(()),
            available: AtomicBool::new(false),
            enabled: AtomicBool::new(false),
            backend_mode: AtomicU8::new(SingBackendMode::OnnxGpu as u8),
            model_kind: AtomicU8::new(SingModelKind::default_for_platform() as u8),
            active_backend: Mutex::new(String::new()),
            vocal_level: AtomicU32::new(0.15f32.to_bits()),
            hann_window,
            istft_win_sum,
            fft_fwd,
            fft_inv,
            scratch: Mutex::new(SingScratch::default()),
        }
    }

    fn is_valid_model_path(path: &Path) -> bool {
        let is_mlmodelc = path.is_dir()
            && path
                .extension()
                .and_then(|e| e.to_str())
                .is_some_and(|e| e.eq_ignore_ascii_case("mlmodelc"));
        is_mlmodelc || path.is_file()
    }

    pub fn register_model_path(&self, path: &Path) -> Result<(), PlaybackError> {
        if !Self::is_valid_model_path(path) {
            return Err(PlaybackError::Io(format!(
                "Sing model not found: {}",
                path.display()
            )));
        }
        let changed = self
            .model_path
            .lock()
            .map(|mut p| {
                let diff = p.as_deref() != Some(path);
                *p = Some(path.to_path_buf());
                diff
            })
            .unwrap_or(false);
        if changed {
            self.unload_model();
        }
        self.available.store(true, Ordering::SeqCst);
        Ok(())
    }

    pub fn load_model(&self, path: &Path) -> Result<(), PlaybackError> {
        self.register_model_path(path)?;
        self.ensure_loaded()
    }

    pub fn ensure_loaded(&self) -> Result<(), PlaybackError> {
        let _load_guard = self.load_lock.lock().unwrap_or_else(|e| e.into_inner());
        #[cfg(target_os = "macos")]
        if let Ok(g) = self.coreml_model.lock()
            && g.is_some()
        {
            return Ok(());
        }
        if let Ok(g) = self.session.lock()
            && g.is_some()
        {
            return Ok(());
        }
        let path_buf = self
            .model_path
            .lock()
            .ok()
            .and_then(|p| p.clone())
            .ok_or_else(|| PlaybackError::Io("Sing model path not configured".into()))?;
        let path = path_buf.as_path();
        if !Self::is_valid_model_path(path) {
            return Err(PlaybackError::Io(format!(
                "Sing model not found: {}",
                path.display()
            )));
        }

        #[cfg(target_os = "macos")]
        if path.is_dir()
            && path
                .extension()
                .and_then(|e| e.to_str())
                .is_some_and(|e| e.eq_ignore_ascii_case("mlmodelc"))
        {
            let c_path = std::ffi::CString::new(path.to_string_lossy().as_bytes())
                .map_err(|e| PlaybackError::Io(format!("Invalid CoreML path: {e}")))?;
            let mut err_buf = vec![0i8; 512];
            let handle = unsafe {
                amuseic_coreml_load(c_path.as_ptr(), err_buf.as_mut_ptr(), err_buf.len())
            };
            if handle.is_null() {
                let msg = unsafe { std::ffi::CStr::from_ptr(err_buf.as_ptr()) }
                    .to_string_lossy()
                    .into_owned();
                return Err(PlaybackError::Decode(format!(
                    "Failed to load CoreML {}: {msg}",
                    path.display()
                )));
            }
            let model_handle = CoreMlModelHandle(handle);
            let is_mdx = unsafe { amuseic_coreml_input_count(model_handle.0) == 1 };
            if is_mdx {
                if let Ok(mut m) = self.mdx_runtime.lock() {
                    *m = Some(MdxNetRuntime::new("input".into(), "output".into()));
                }
                self.model_kind
                    .store(SingModelKind::UvrMdxNet as u8, Ordering::SeqCst);
            } else {
                if let Ok(mut m) = self.mdx_runtime.lock() {
                    *m = None;
                }
                self.model_kind
                    .store(SingModelKind::HtDemucs as u8, Ordering::SeqCst);
            }
            if let Ok(mut g) = self.session.lock() {
                g.take();
            }
            if let Ok(mut g) = self.coreml_model.lock() {
                *g = Some(model_handle);
            }
            if let Ok(mut b) = self.active_backend.lock() {
                *b = "Apple ANE".into();
            }
            self.available.store(true, Ordering::SeqCst);
            let arch_name = if is_mdx { "UVR-MDX-NET" } else { "HTDemucs" };
            eprintln!(
                "[amuseic-sing] loaded {arch_name} native CoreML model (ANE/GPU): {}",
                path.display()
            );
            return Ok(());
        }
        let env = get_ort_env()?;

        let cpu_threads = std::thread::available_parallelism()
            .map(|n| (n.get() / 2).clamp(2, 8))
            .unwrap_or(4);

        let build_cpu = || {
            Session::builder(env)?
                .with_optimization_level(ort::session::builder::GraphOptimizationLevel::Level3)?
                .with_parallel_execution(false)?
                .with_memory_pattern(true)?
                .with_inter_threads(1)?
                .with_intra_threads(cpu_threads)?
                .commit_from_file(path)
        };

        #[cfg(target_os = "macos")]
        let (session, backend_label) = {
            let mode = self.backend_mode();
            if mode == SingBackendMode::OnnxCpu {
                let s = build_cpu().map_err(|e| {
                    PlaybackError::Decode(format!("Failed to load {}: {e}", path.display()))
                })?;
                (s, "ONNX CPU")
            } else {
                // Explicitly use CPUAndGPU (not All) for ONNX so Apple's ANECCompile is not invoked.
                let ep = ort::ep::CoreML::default()
                    .with_compute_units(ort::ep::coreml::ComputeUnits::CPUAndGPU)
                    .with_subgraphs(true)
                    .with_static_input_shapes(true)
                    .build();
                let try_coreml = || -> ort::Result<Session> {
                    Session::builder(env)?
                        .with_optimization_level(
                            ort::session::builder::GraphOptimizationLevel::Level3,
                        )?
                        .with_memory_pattern(false)?
                        .with_execution_providers([ep])?
                        .with_inter_threads(1)?
                        .with_intra_threads(4)?
                        .commit_from_file(path)
                };
                match try_coreml() {
                    Ok(s) => (s, "ONNX CoreML (GPU)"),
                    Err(err) => {
                        eprintln!("[amuseic-sing] CoreML GPU EP unavailable ({err}), using CPU");
                        let s = build_cpu().map_err(|e| {
                            PlaybackError::Decode(format!("Failed to load {}: {e}", path.display()))
                        })?;
                        (s, "ONNX CPU")
                    }
                }
            }
        };

        #[cfg(target_os = "windows")]
        let (session, backend_label) = {
            if self.backend_mode() == SingBackendMode::OnnxCpu {
                let s = build_cpu().map_err(|e| {
                    PlaybackError::Decode(format!("Failed to load {}: {e}", path.display()))
                })?;
                (s, "ONNX CPU".to_owned())
            } else {
                let try_cuda = || -> ort::Result<Session> {
                    let ep = ort::ep::CUDA::default().build().error_on_failure();
                    Session::builder(&env)?
                        .with_optimization_level(
                            ort::session::builder::GraphOptimizationLevel::Level3,
                        )?
                        .with_parallel_execution(false)?
                        .with_memory_pattern(true)?
                        .with_execution_providers([ep])?
                        .with_inter_threads(1)?
                        .with_intra_threads(cpu_threads)?
                        .commit_from_file(path)
                };
                let (dml_device_id, dml_gpu_name) = {
                    unsafe extern "C" {
                        fn amuseic_best_dml_adapter(
                            name_buf: *mut std::ffi::c_char,
                            name_len: usize,
                        ) -> i32;
                    }
                    let mut name_buf = [0u8; 256];
                    let id = unsafe {
                        amuseic_best_dml_adapter(
                            name_buf.as_mut_ptr() as *mut std::ffi::c_char,
                            name_buf.len(),
                        )
                    };
                    let nul = name_buf
                        .iter()
                        .position(|&b| b == 0)
                        .unwrap_or(name_buf.len());
                    let name = String::from_utf8_lossy(&name_buf[..nul]).trim().to_owned();
                    (id.max(0), name)
                };
                let try_dml = || -> ort::Result<Session> {
                    let ep = ort::ep::DirectML::default()
                        .with_device_id(dml_device_id)
                        .build()
                        .error_on_failure();
                    Session::builder(&env)?
                        .with_optimization_level(
                            ort::session::builder::GraphOptimizationLevel::Level3,
                        )?
                        .with_parallel_execution(false)?
                        .with_memory_pattern(false)?
                        .with_execution_providers([ep])?
                        .with_inter_threads(1)?
                        .with_intra_threads(cpu_threads)?
                        .commit_from_file(path)
                };
                match try_cuda() {
                    Ok(s) => (s, "CUDA (GPU)".to_owned()),
                    Err(cuda_err) => {
                        eprintln!(
                            "[amuseic-sing] CUDA EP unavailable ({cuda_err}), trying DirectML adapter #{dml_device_id} ({dml_gpu_name})"
                        );
                        match try_dml() {
                            Ok(s) => {
                                let lbl = if dml_gpu_name.is_empty() {
                                    format!("DirectML (GPU #{dml_device_id})")
                                } else {
                                    format!("DirectML ({dml_gpu_name})")
                                };
                                (s, lbl)
                            }
                            Err(dml_err) => {
                                eprintln!(
                                    "[amuseic-sing] DirectML EP unavailable ({dml_err}), using CPU"
                                );
                                let s = build_cpu().map_err(|e| {
                                    PlaybackError::Decode(format!(
                                        "Failed to load {}: {e}",
                                        path.display()
                                    ))
                                })?;
                                (s, "ONNX CPU".to_owned())
                            }
                        }
                    }
                }
            }
        };

        #[cfg(target_os = "linux")]
        let (session, backend_label) = {
            if self.backend_mode() == SingBackendMode::OnnxCpu {
                let s = build_cpu().map_err(|e| {
                    PlaybackError::Decode(format!("Failed to load {}: {e}", path.display()))
                })?;
                (s, "ONNX CPU")
            } else {
                let eps = [
                    ort::ep::CUDA::default().build(),
                    ort::ep::ROCm::default().build(),
                    ort::ep::OpenVINO::default().build(),
                ];
                let try_linux_hw = || -> ort::Result<Session> {
                    Session::builder(&env)?
                        .with_optimization_level(
                            ort::session::builder::GraphOptimizationLevel::Level3,
                        )?
                        .with_parallel_execution(false)?
                        .with_inter_threads(1)?
                        .with_intra_threads(cpu_threads)?
                        .with_execution_providers(eps)?
                        .commit_from_file(path)
                };
                match try_linux_hw() {
                    Ok(s) => (s, "Linux GPU/NPU (CUDA/ROCm/OpenVINO)"),
                    Err(err) => {
                        eprintln!("[amuseic-sing] Linux HW EP unavailable ({err}), using CPU");
                        let s = build_cpu().map_err(|e| {
                            PlaybackError::Decode(format!("Failed to load {}: {e}", path.display()))
                        })?;
                        (s, "ONNX CPU")
                    }
                }
            }
        };

        #[cfg(not(any(target_os = "macos", target_os = "windows", target_os = "linux")))]
        let (session, backend_label) = {
            let s = build_cpu().map_err(|e| {
                PlaybackError::Decode(format!("Failed to load {}: {e}", path.display()))
            })?;
            (s, "CPU")
        };

        let is_mdx = session.inputs().len() == 1;
        if is_mdx {
            let in_name = session
                .inputs()
                .first()
                .map(|o| o.name().to_owned())
                .unwrap_or_else(|| "input".to_owned());
            let out_name = session
                .outputs()
                .first()
                .map(|o| o.name().to_owned())
                .unwrap_or_else(|| "output".to_owned());
            if let Ok(mut m) = self.mdx_runtime.lock() {
                *m = Some(MdxNetRuntime::new(in_name, out_name));
            }
            self.model_kind
                .store(SingModelKind::UvrMdxNet as u8, Ordering::SeqCst);
        } else {
            if let Ok(mut m) = self.mdx_runtime.lock() {
                *m = None;
            }
            self.model_kind
                .store(SingModelKind::HtDemucs as u8, Ordering::SeqCst);
        }

        #[cfg(target_os = "macos")]
        if let Ok(mut g) = self.coreml_model.lock() {
            g.take();
        }
        if let Ok(mut g) = self.session.lock() {
            *g = Some(session);
        }
        if let Ok(mut b) = self.active_backend.lock() {
            *b = backend_label.to_owned();
        }
        self.available.store(true, Ordering::SeqCst);
        let arch_name = if is_mdx { "UVR-MDX-NET" } else { "HTDemucs" };
        eprintln!(
            "[amuseic-sing] loaded {arch_name} ONNX model ({backend_label}): {}",
            path.display()
        );
        Ok(())
    }

    pub fn unload_model(&self) {
        let mut unloaded = false;
        #[cfg(target_os = "macos")]
        if let Ok(mut g) = self.coreml_model.lock()
            && g.take().is_some()
        {
            unloaded = true;
        }
        if let Ok(mut g) = self.session.lock()
            && g.take().is_some()
        {
            unloaded = true;
        }
        if let Ok(mut m) = self.mdx_runtime.lock() {
            m.take();
        }
        if unloaded {
            eprintln!("[amuseic-sing] offloaded Sing Mode model from RAM");
            if let Ok(mut s) = self.scratch.lock() {
                *s = SingScratch::default();
            }
            #[cfg(target_os = "macos")]
            unsafe {
                unsafe extern "C" {
                    fn malloc_zone_pressure_relief(
                        zone: *mut std::ffi::c_void,
                        goal: usize,
                    ) -> usize;
                }
                malloc_zone_pressure_relief(std::ptr::null_mut(), 0);
            }
        }
    }

    pub fn clear_model(&self) {
        self.enabled.store(false, Ordering::SeqCst);
        self.available.store(false, Ordering::SeqCst);
        if let Ok(mut p) = self.model_path.lock() {
            *p = None;
        }
        self.unload_model();
    }

    pub fn backend_mode(&self) -> SingBackendMode {
        SingBackendMode::from_u8(self.backend_mode.load(Ordering::Relaxed))
    }

    pub fn set_backend_mode(&self, mode: SingBackendMode) {
        let prev = self.backend_mode.swap(mode as u8, Ordering::SeqCst);
        if prev != mode as u8 {
            self.unload_model();
        }
    }

    pub fn model_kind(&self) -> SingModelKind {
        SingModelKind::from_u8(self.model_kind.load(Ordering::Relaxed))
    }

    pub fn set_model_kind(&self, kind: SingModelKind) {
        let prev = self.model_kind.swap(kind as u8, Ordering::SeqCst);
        if prev != kind as u8 {
            self.unload_model();
        }
    }

    pub fn segment_samples(&self) -> usize {
        if let Ok(g) = self.mdx_runtime.lock()
            && let Some(rt) = g.as_ref()
        {
            return rt.segment_samples;
        }
        if self.model_kind() == SingModelKind::UvrMdxNet {
            MDX_SEGMENT_SAMPLES
        } else {
            DEMUCS_SEGMENT_SAMPLES
        }
    }

    pub fn active_backend_label(&self) -> String {
        self.active_backend
            .lock()
            .map(|g| g.clone())
            .unwrap_or_default()
    }

    pub fn is_available(&self) -> bool {
        self.available.load(Ordering::Relaxed)
    }

    pub fn is_enabled(&self) -> bool {
        self.available.load(Ordering::Relaxed) && self.enabled.load(Ordering::Relaxed)
    }

    pub fn set_enabled(&self, enabled: bool) {
        if enabled && self.is_available() {
            match self.ensure_loaded() {
                Ok(()) => self.enabled.store(true, Ordering::SeqCst),
                Err(err) => {
                    eprintln!("[amuseic-sing] lazy load failed: {err}");
                    self.enabled.store(false, Ordering::SeqCst);
                }
            }
        } else {
            self.enabled.store(false, Ordering::SeqCst);
            self.unload_model();
        }
    }

    pub fn vocal_level(&self) -> f32 {
        f32::from_bits(self.vocal_level.load(Ordering::Relaxed))
    }

    pub fn set_vocal_level(&self, level: f32) {
        self.vocal_level
            .store(level.clamp(0.0, 1.0).to_bits(), Ordering::SeqCst);
    }

    pub fn separate_chunk_44100(
        &self,
        stereo_in: &[f32],
    ) -> Result<(Vec<f32>, Vec<f32>), PlaybackError> {
        let has_mdx = self
            .mdx_runtime
            .lock()
            .map(|g| g.is_some())
            .unwrap_or(false);
        if has_mdx {
            return self.separate_chunk_mdx_44100(stereo_in);
        }
        let in_frames = (stereo_in.len() / 2).min(DEMUCS_SEGMENT_SAMPLES);
        if in_frames == 0 {
            return Ok((Vec::new(), Vec::new()));
        }

        let mut scratch = self
            .scratch
            .lock()
            .map_err(|_| PlaybackError::Decode("Sing scratch lock poisoned".into()))?;
        scratch.left.resize(DEMUCS_SEGMENT_SAMPLES, 0.0);
        scratch.right.resize(DEMUCS_SEGMENT_SAMPLES, 0.0);
        if in_frames < DEMUCS_SEGMENT_SAMPLES {
            scratch.left[in_frames..].fill(0.0);
            scratch.right[in_frames..].fill(0.0);
        }
        for i in 0..in_frames {
            scratch.left[i] = stereo_in[i * 2];
            scratch.right[i] = stereo_in[i * 2 + 1];
        }

        let mut time_data = Vec::with_capacity(2 * DEMUCS_SEGMENT_SAMPLES);
        time_data.extend_from_slice(&scratch.left);
        time_data.extend_from_slice(&scratch.right);

        let spec_data = Self::compute_cac_stft_with(&self.fft_fwd, &self.hann_window, &mut scratch);

        #[cfg(target_os = "macos")]
        let coreml_out: Option<VocalStems> = {
            let guard = self
                .coreml_model
                .lock()
                .map_err(|_| PlaybackError::Decode("CoreML model lock poisoned".into()))?;
            if let Some(handle) = guard.as_ref() {
                let plane = DEMUCS_FREQ_BINS * DEMUCS_SPEC_FRAMES;
                let spec_stem_size = 4 * plane;
                let time_stem_size = 2 * DEMUCS_SEGMENT_SAMPLES;
                let mut v_spec = vec![0.0f32; spec_stem_size];
                let mut v_time = vec![0.0f32; time_stem_size];
                let mut err_buf = vec![0i8; 512];
                let rc = unsafe {
                    amuseic_coreml_run(
                        handle.0,
                        time_data.as_ptr(),
                        time_data.len(),
                        spec_data.as_ptr(),
                        spec_data.len(),
                        v_spec.as_mut_ptr(),
                        v_spec.len(),
                        v_time.as_mut_ptr(),
                        v_time.len(),
                        err_buf.as_mut_ptr(),
                        err_buf.len(),
                    )
                };
                if rc != 0 {
                    let msg = unsafe { std::ffi::CStr::from_ptr(err_buf.as_ptr()) }
                        .to_string_lossy()
                        .into_owned();
                    return Err(PlaybackError::Decode(format!(
                        "CoreML inference failed ({rc}): {msg}"
                    )));
                }
                let v_time_r = v_time.split_off(DEMUCS_SEGMENT_SAMPLES);
                Some((v_spec, (v_time, v_time_r)))
            } else {
                None
            }
        };
        #[cfg(not(target_os = "macos"))]
        let coreml_out: Option<VocalStems> = None;

        let (vocal_spec, vocal_time) = if let Some(out) = coreml_out {
            out
        } else {
            let input_tensor = Tensor::from_array(([1usize, 2, DEMUCS_SEGMENT_SAMPLES], time_data))
                .map_err(|e| PlaybackError::Decode(format!("ONNX input tensor error: {e}")))?;
            let spec_tensor =
                Tensor::from_array(([1usize, 4, DEMUCS_FREQ_BINS, DEMUCS_SPEC_FRAMES], spec_data))
                    .map_err(|e| PlaybackError::Decode(format!("ONNX spec tensor error: {e}")))?;

            let mut guard = self
                .session
                .lock()
                .map_err(|_| PlaybackError::Decode("ONNX session lock poisoned".into()))?;
            let Some(session) = guard.as_mut() else {
                return Err(PlaybackError::Decode("Sing model not loaded".into()));
            };
            let outputs = session
                .run(ort::inputs![
                    "input" => input_tensor,
                    "x" => spec_tensor,
                ])
                .map_err(|e| PlaybackError::Decode(format!("ONNX inference failed: {e}")))?;

            let (spec_shape, spec_slice) = outputs["output"]
                .try_extract_tensor::<f32>()
                .map_err(|e| PlaybackError::Decode(format!("ONNX output extract: {e}")))?;
            if spec_shape.len() != 5 || spec_shape[1] <= DEMUCS_VOCAL_STEM_IDX as i64 {
                return Err(PlaybackError::Decode(format!(
                    "unexpected ONNX output shape: {:?}",
                    &**spec_shape
                )));
            }

            let (time_shape, time_slice) = outputs["add_67"]
                .try_extract_tensor::<f32>()
                .map_err(|e| PlaybackError::Decode(format!("ONNX add_67 extract: {e}")))?;
            if time_shape.len() != 4 || time_shape[1] <= DEMUCS_VOCAL_STEM_IDX as i64 {
                return Err(PlaybackError::Decode(format!(
                    "unexpected ONNX add_67 shape: {:?}",
                    &**time_shape
                )));
            }

            let plane = DEMUCS_FREQ_BINS * DEMUCS_SPEC_FRAMES;
            let spec_stem_size = 4 * plane;
            let spec_off = DEMUCS_VOCAL_STEM_IDX * spec_stem_size;
            let v_spec = spec_slice[spec_off..spec_off + spec_stem_size].to_vec();

            let time_stem_size = 2 * DEMUCS_SEGMENT_SAMPLES;
            let time_off = DEMUCS_VOCAL_STEM_IDX * time_stem_size;
            let v_time_l = time_slice[time_off..time_off + DEMUCS_SEGMENT_SAMPLES].to_vec();
            let v_time_r = time_slice
                [time_off + DEMUCS_SEGMENT_SAMPLES..time_off + 2 * DEMUCS_SEGMENT_SAMPLES]
                .to_vec();
            (v_spec, (v_time_l, v_time_r))
        };

        let (spec_l, spec_r) = Self::compute_cac_istft_with(
            &self.fft_inv,
            &self.hann_window,
            &self.istft_win_sum,
            &vocal_spec,
            &mut scratch,
        );

        let mut vocals = Vec::with_capacity(in_frames * 2);
        let mut instrumental = Vec::with_capacity(in_frames * 2);
        for i in 0..in_frames {
            let raw_vl = vocal_time.0[i] + spec_l[i];
            let raw_vr = vocal_time.1[i] + spec_r[i];
            let vl = if raw_vl.is_finite() { raw_vl } else { 0.0 };
            let vr = if raw_vr.is_finite() { raw_vr } else { 0.0 };
            vocals.push(vl);
            vocals.push(vr);
            instrumental.push(scratch.left[i] - vl);
            instrumental.push(scratch.right[i] - vr);
        }
        Ok((vocals, instrumental))
    }

    fn compute_cac_stft_with(
        fft: &Arc<dyn rustfft::Fft<f32>>,
        hann_window: &[f32],
        scratch: &mut SingScratch,
    ) -> Vec<f32> {
        let norm = 1.0f32 / (DEMUCS_N_FFT as f32).sqrt();
        let plane = DEMUCS_FREQ_BINS * DEMUCS_SPEC_FRAMES;
        let mut out = vec![0.0f32; 4 * plane];

        reflect_pad_into(
            &scratch.left,
            DEMUCS_PAD_LEFT,
            DEMUCS_PAD_RIGHT,
            &mut scratch.padded_l,
        );
        reflect_pad_into(
            &scratch.right,
            DEMUCS_PAD_LEFT,
            DEMUCS_PAD_RIGHT,
            &mut scratch.padded_r,
        );
        let min_len = (DEMUCS_SPEC_FRAMES - 1) * DEMUCS_HOP_LENGTH + DEMUCS_N_FFT;
        if scratch.padded_l.len() < min_len {
            scratch.padded_l.resize(min_len, 0.0);
            scratch.padded_r.resize(min_len, 0.0);
        }

        scratch.buf_l.resize(DEMUCS_N_FFT, Complex32::default());
        scratch.buf_r.resize(DEMUCS_N_FFT, Complex32::default());

        for frame in 0..DEMUCS_SPEC_FRAMES {
            let start = frame * DEMUCS_HOP_LENGTH;
            for k in 0..DEMUCS_N_FFT {
                let w = hann_window[k];
                scratch.buf_l[k] = Complex32::new(scratch.padded_l[start + k] * w, 0.0);
                scratch.buf_r[k] = Complex32::new(scratch.padded_r[start + k] * w, 0.0);
            }
            fft.process(&mut scratch.buf_l);
            fft.process(&mut scratch.buf_r);

            for bin in 0..DEMUCS_FREQ_BINS {
                let idx = bin * DEMUCS_SPEC_FRAMES + frame;
                out[idx] = scratch.buf_l[bin].re * norm;
                out[plane + idx] = scratch.buf_l[bin].im * norm;
                out[2 * plane + idx] = scratch.buf_r[bin].re * norm;
                out[3 * plane + idx] = scratch.buf_r[bin].im * norm;
            }
        }
        out
    }

    fn compute_cac_istft_with(
        ifft: &Arc<dyn rustfft::Fft<f32>>,
        hann_window: &[f32],
        istft_win_sum: &[f32],
        spec: &[f32],
        scratch: &mut SingScratch,
    ) -> (Vec<f32>, Vec<f32>) {
        let scale = 1.0f32 / (DEMUCS_N_FFT as f32).sqrt();
        let plane = DEMUCS_FREQ_BINS * DEMUCS_SPEC_FRAMES;
        let padded_len = (DEMUCS_SPEC_FRAMES - 1) * DEMUCS_HOP_LENGTH + DEMUCS_N_FFT;

        scratch.acc_l.resize(padded_len, 0.0);
        scratch.acc_r.resize(padded_len, 0.0);
        scratch.acc_l.fill(0.0);
        scratch.acc_r.fill(0.0);

        scratch.buf_l.resize(DEMUCS_N_FFT, Complex32::default());
        scratch.buf_r.resize(DEMUCS_N_FFT, Complex32::default());

        for frame in 0..DEMUCS_SPEC_FRAMES {
            scratch.buf_l.fill(Complex32::default());
            scratch.buf_r.fill(Complex32::default());

            for bin in 0..DEMUCS_FREQ_BINS {
                let idx = bin * DEMUCS_SPEC_FRAMES + frame;
                let cl = Complex32::new(spec[idx], spec[plane + idx]);
                let cr = Complex32::new(spec[2 * plane + idx], spec[3 * plane + idx]);
                scratch.buf_l[bin] = cl;
                scratch.buf_r[bin] = cr;
                if bin > 0 {
                    scratch.buf_l[DEMUCS_N_FFT - bin] = cl.conj();
                    scratch.buf_r[DEMUCS_N_FFT - bin] = cr.conj();
                }
            }

            ifft.process(&mut scratch.buf_l);
            ifft.process(&mut scratch.buf_r);

            let start = frame * DEMUCS_HOP_LENGTH;
            for k in 0..DEMUCS_N_FFT {
                let w = hann_window[k];
                scratch.acc_l[start + k] += scratch.buf_l[k].re * scale * w;
                scratch.acc_r[start + k] += scratch.buf_r[k].re * scale * w;
            }
        }

        let mut out_l = vec![0.0f32; DEMUCS_SEGMENT_SAMPLES];
        let mut out_r = vec![0.0f32; DEMUCS_SEGMENT_SAMPLES];
        for i in 0..DEMUCS_SEGMENT_SAMPLES {
            let p = DEMUCS_PAD_LEFT + i;
            let denom = istft_win_sum[p].max(1e-8);
            out_l[i] = scratch.acc_l[p] / denom;
            out_r[i] = scratch.acc_r[p] / denom;
        }
        (out_l, out_r)
    }

    fn separate_chunk_mdx_44100(
        &self,
        stereo_in: &[f32],
    ) -> Result<(Vec<f32>, Vec<f32>), PlaybackError> {
        let mdx_guard = self
            .mdx_runtime
            .lock()
            .map_err(|_| PlaybackError::Decode("MDX runtime lock poisoned".into()))?;
        let Some(mdx) = mdx_guard.as_ref() else {
            return Err(PlaybackError::Decode("MDX runtime not loaded".into()));
        };

        let in_frames = (stereo_in.len() / 2).min(mdx.segment_samples);
        if in_frames == 0 {
            return Ok((Vec::new(), Vec::new()));
        }

        let mut scratch = self
            .scratch
            .lock()
            .map_err(|_| PlaybackError::Decode("Sing scratch lock poisoned".into()))?;
        scratch.left.resize(mdx.segment_samples, 0.0);
        scratch.right.resize(mdx.segment_samples, 0.0);
        if in_frames < mdx.segment_samples {
            scratch.left[in_frames..].fill(0.0);
            scratch.right[in_frames..].fill(0.0);
        }
        for i in 0..in_frames {
            scratch.left[i] = stereo_in[i * 2];
            scratch.right[i] = stereo_in[i * 2 + 1];
        }

        let spec_data = Self::compute_mdx_stft_with(mdx, &mut scratch);
        let expected = 4 * mdx.dim_f * mdx.dim_t;

        #[cfg(target_os = "macos")]
        let coreml_vocal_spec: Option<Vec<f32>> = {
            let guard = self
                .coreml_model
                .lock()
                .map_err(|_| PlaybackError::Decode("CoreML model lock poisoned".into()))?;
            if let Some(handle) = guard.as_ref() {
                let mut out_spec = vec![0.0f32; expected];
                let mut err_buf = vec![0i8; 512];
                let rc = unsafe {
                    amuseic_coreml_run_mdx(
                        handle.0,
                        spec_data.as_ptr(),
                        mdx.dim_f,
                        mdx.dim_t,
                        out_spec.as_mut_ptr(),
                        out_spec.len(),
                        err_buf.as_mut_ptr(),
                        err_buf.len(),
                    )
                };
                if rc != 0 {
                    let msg = unsafe { std::ffi::CStr::from_ptr(err_buf.as_ptr()) }
                        .to_string_lossy()
                        .into_owned();
                    return Err(PlaybackError::Decode(format!(
                        "CoreML MDX inference failed ({rc}): {msg}"
                    )));
                }
                Some(out_spec)
            } else {
                None
            }
        };
        #[cfg(not(target_os = "macos"))]
        let coreml_vocal_spec: Option<Vec<f32>> = None;

        let vocal_spec = if let Some(out) = coreml_vocal_spec {
            out
        } else {
            let spec_tensor = Tensor::from_array(([1usize, 4, mdx.dim_f, mdx.dim_t], spec_data))
                .map_err(|e| PlaybackError::Decode(format!("MDX ONNX input tensor error: {e}")))?;
            let mut guard = self
                .session
                .lock()
                .map_err(|_| PlaybackError::Decode("ONNX session lock poisoned".into()))?;
            let Some(session) = guard.as_mut() else {
                return Err(PlaybackError::Decode("Sing model not loaded".into()));
            };
            let outputs = session
                .run(ort::inputs![mdx.input_name.as_str() => spec_tensor])
                .map_err(|e| PlaybackError::Decode(format!("MDX ONNX inference failed: {e}")))?;

            let (out_shape, out_slice) = outputs[mdx.output_name.as_str()]
                .try_extract_tensor::<f32>()
                .map_err(|e| PlaybackError::Decode(format!("MDX ONNX output extract: {e}")))?;
            if out_shape.len() != 4 || out_slice.len() < expected {
                return Err(PlaybackError::Decode(format!(
                    "unexpected MDX ONNX output shape: {:?}",
                    &**out_shape
                )));
            }
            out_slice[..expected].to_vec()
        };

        let (spec_l, spec_r) = Self::compute_mdx_istft_with(mdx, &vocal_spec, &mut scratch);
        let comp = mdx.compensate;

        let mut vocals = Vec::with_capacity(in_frames * 2);
        let mut instrumental = Vec::with_capacity(in_frames * 2);
        for i in 0..in_frames {
            let raw_vl = spec_l[i] * comp;
            let raw_vr = spec_r[i] * comp;
            let vl = if raw_vl.is_finite() { raw_vl } else { 0.0 };
            let vr = if raw_vr.is_finite() { raw_vr } else { 0.0 };
            vocals.push(vl);
            vocals.push(vr);
            instrumental.push(scratch.left[i] - vl);
            instrumental.push(scratch.right[i] - vr);
        }
        Ok((vocals, instrumental))
    }

    fn compute_mdx_stft_with(mdx: &MdxNetRuntime, scratch: &mut SingScratch) -> Vec<f32> {
        let plane = mdx.dim_f * mdx.dim_t;
        let mut out = vec![0.0f32; 4 * plane];

        reflect_pad_into(&scratch.left, MDX_PAD, MDX_PAD, &mut scratch.padded_l);
        reflect_pad_into(&scratch.right, MDX_PAD, MDX_PAD, &mut scratch.padded_r);
        let min_len = (mdx.dim_t - 1) * mdx.hop_length + mdx.n_fft;
        if scratch.padded_l.len() < min_len {
            scratch.padded_l.resize(min_len, 0.0);
            scratch.padded_r.resize(min_len, 0.0);
        }

        scratch.buf_l.resize(mdx.n_fft, Complex32::default());
        scratch.buf_r.resize(mdx.n_fft, Complex32::default());

        for frame in 0..mdx.dim_t {
            let start = frame * mdx.hop_length;
            for k in 0..mdx.n_fft {
                let w = mdx.hann_window[k];
                scratch.buf_l[k] = Complex32::new(scratch.padded_l[start + k] * w, 0.0);
                scratch.buf_r[k] = Complex32::new(scratch.padded_r[start + k] * w, 0.0);
            }
            mdx.fft_fwd.process(&mut scratch.buf_l);
            mdx.fft_fwd.process(&mut scratch.buf_r);

            for bin in 0..mdx.dim_f {
                let idx = bin * mdx.dim_t + frame;
                out[idx] = scratch.buf_l[bin].re;
                out[plane + idx] = scratch.buf_l[bin].im;
                out[2 * plane + idx] = scratch.buf_r[bin].re;
                out[3 * plane + idx] = scratch.buf_r[bin].im;
            }
        }
        out
    }

    fn compute_mdx_istft_with(
        mdx: &MdxNetRuntime,
        spec: &[f32],
        scratch: &mut SingScratch,
    ) -> (Vec<f32>, Vec<f32>) {
        let scale = 1.0f32 / (mdx.n_fft as f32);
        let plane = mdx.dim_f * mdx.dim_t;
        let padded_len = (mdx.dim_t - 1) * mdx.hop_length + mdx.n_fft;

        scratch.acc_l.resize(padded_len, 0.0);
        scratch.acc_r.resize(padded_len, 0.0);
        scratch.acc_l.fill(0.0);
        scratch.acc_r.fill(0.0);

        scratch.buf_l.resize(mdx.n_fft, Complex32::default());
        scratch.buf_r.resize(mdx.n_fft, Complex32::default());

        for frame in 0..mdx.dim_t {
            scratch.buf_l.fill(Complex32::default());
            scratch.buf_r.fill(Complex32::default());

            for bin in 0..mdx.dim_f {
                let idx = bin * mdx.dim_t + frame;
                let cl = Complex32::new(spec[idx], spec[plane + idx]);
                let cr = Complex32::new(spec[2 * plane + idx], spec[3 * plane + idx]);
                scratch.buf_l[bin] = cl;
                scratch.buf_r[bin] = cr;
                if bin > 0 {
                    scratch.buf_l[mdx.n_fft - bin] = cl.conj();
                    scratch.buf_r[mdx.n_fft - bin] = cr.conj();
                }
            }

            mdx.fft_inv.process(&mut scratch.buf_l);
            mdx.fft_inv.process(&mut scratch.buf_r);

            let start = frame * mdx.hop_length;
            for k in 0..mdx.n_fft {
                let w = mdx.hann_window[k];
                scratch.acc_l[start + k] += scratch.buf_l[k].re * scale * w;
                scratch.acc_r[start + k] += scratch.buf_r[k].re * scale * w;
            }
        }

        let mut out_l = vec![0.0f32; mdx.segment_samples];
        let mut out_r = vec![0.0f32; mdx.segment_samples];
        for i in 0..mdx.segment_samples {
            let p = MDX_PAD + i;
            let denom = mdx.istft_win_sum[p].max(1e-8);
            out_l[i] = scratch.acc_l[p] / denom;
            out_r[i] = scratch.acc_r[p] / denom;
        }
        (out_l, out_r)
    }
}

fn reflect_pad_into(src: &[f32], pad_left: usize, pad_right: usize, out: &mut Vec<f32>) {
    let n = src.len();
    out.clear();
    out.reserve(pad_left + n + pad_right);
    for i in (1..=pad_left).rev() {
        let idx = i.min(n.saturating_sub(1));
        out.push(src[idx]);
    }
    out.extend_from_slice(src);
    for i in 1..=pad_right {
        let idx = n.saturating_sub(1 + i.min(n.saturating_sub(1)));
        out.push(src[idx]);
    }
}

pub fn resample_stereo_interleaved(src: &[f32], src_rate: u32, dst_rate: u32) -> Vec<f32> {
    crate::resampler::resample_stereo_windowed_sinc(src, src_rate, dst_rate)
}

pub type SharedSingEngine = Arc<SingModeEngine>;

#[cfg(test)]
mod tests {
    use super::SingModeEngine;

    #[test]
    fn register_model_path_is_lazy_and_unload_clears_session() {
        let dir = std::env::temp_dir();
        let fake_model = dir.join("amuseic_lazy_sing_test.onnx");
        std::fs::write(&fake_model, b"not-an-onnx").unwrap();

        let eng = SingModeEngine::new();
        eng.register_model_path(&fake_model).unwrap();
        assert!(eng.is_available());
        assert!(!eng.is_enabled());
        assert!(eng.session.lock().unwrap().is_none());

        eng.set_enabled(true);
        assert!(!eng.is_enabled());
        assert!(eng.session.lock().unwrap().is_none());

        eng.set_enabled(false);
        assert!(!eng.is_enabled());
        let _ = std::fs::remove_file(&fake_model);
    }

    #[test]
    fn mdx_stft_istft_roundtrip_reconstructs_signal() {
        use super::{MDX_SEGMENT_SAMPLES, MdxNetRuntime, SingScratch};
        let rt = MdxNetRuntime::new("input".into(), "output".into());
        let mut scratch = SingScratch::default();
        scratch.left.resize(MDX_SEGMENT_SAMPLES, 0.0);
        scratch.right.resize(MDX_SEGMENT_SAMPLES, 0.0);
        for i in 0..MDX_SEGMENT_SAMPLES {
            let t = (i as f32) / 44_100.0;
            scratch.left[i] = (2.0 * std::f32::consts::PI * 440.0 * t).sin() * 0.5;
            scratch.right[i] = (2.0 * std::f32::consts::PI * 880.0 * t).cos() * 0.4;
        }
        let spec = SingModeEngine::compute_mdx_stft_with(&rt, &mut scratch);
        let (out_l, out_r) = SingModeEngine::compute_mdx_istft_with(&rt, &spec, &mut scratch);
        assert_eq!(out_l.len(), MDX_SEGMENT_SAMPLES);
        assert_eq!(out_r.len(), MDX_SEGMENT_SAMPLES);
        // Check interior samples away from boundary padding
        let max_err_l = (4_096..MDX_SEGMENT_SAMPLES - 4_096)
            .map(|i| (out_l[i] - scratch.left[i]).abs())
            .fold(0.0f32, f32::max);
        let max_err_r = (4_096..MDX_SEGMENT_SAMPLES - 4_096)
            .map(|i| (out_r[i] - scratch.right[i]).abs())
            .fold(0.0f32, f32::max);
        assert!(
            max_err_l < 1e-3,
            "MDX left STFT/ISTFT error too large: {max_err_l}"
        );
        assert!(
            max_err_r < 1e-3,
            "MDX right STFT/ISTFT error too large: {max_err_r}"
        );
    }
}
