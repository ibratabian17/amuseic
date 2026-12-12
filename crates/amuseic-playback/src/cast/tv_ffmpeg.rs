use super::CastVideoConfig;
use super::audio_server::{CastAudioTap, CastVideoTap};
use std::io::{Read, Write};
use std::net::TcpListener;
use std::path::{Path, PathBuf};
use std::process::{Child, Command, Stdio};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, OnceLock};
use std::time::{Duration, Instant};

#[cfg(target_os = "windows")]
use std::os::windows::process::CommandExt;

fn probe_ffmpeg_path() -> Option<PathBuf> {
    let mut candidates: Vec<PathBuf> = Vec::new();
    if let Ok(explicit) = std::env::var("AMUSEIC_FFMPEG_PATH") {
        let trimmed = explicit.trim();
        if !trimmed.is_empty() {
            candidates.push(PathBuf::from(trimmed));
        }
    }
    #[cfg(target_os = "windows")]
    {
        candidates.push(PathBuf::from("ffmpeg.exe"));
    }
    #[cfg(not(target_os = "windows"))]
    {
        candidates.push(PathBuf::from("ffmpeg"));
        candidates.push(PathBuf::from("/opt/homebrew/bin/ffmpeg"));
        candidates.push(PathBuf::from("/usr/local/bin/ffmpeg"));
        candidates.push(PathBuf::from("/usr/bin/ffmpeg"));
    }

    for cand in candidates {
        let mut cmd = Command::new(&cand);
        cmd.arg("-version")
            .stdin(Stdio::null())
            .stdout(Stdio::null())
            .stderr(Stdio::null());
        #[cfg(target_os = "windows")]
        cmd.creation_flags(0x08000000);
        if let Ok(status) = cmd.status()
            && status.success()
        {
            return Some(cand);
        }
    }
    None
}

pub fn find_ffmpeg() -> Option<&'static Path> {
    static FFMPEG_PATH: OnceLock<Option<PathBuf>> = OnceLock::new();
    FFMPEG_PATH.get_or_init(probe_ffmpeg_path).as_deref()
}

pub fn is_ffmpeg_available() -> bool {
    #[cfg(any(target_os = "macos", target_os = "windows"))]
    {
        true
    }
    #[cfg(not(any(target_os = "macos", target_os = "windows")))]
    {
        find_ffmpeg().is_some()
    }
}

pub(super) fn detect_best_h264_encoder(ffmpeg: &Path) -> &'static str {
    static ENCODER: OnceLock<&'static str> = OnceLock::new();
    ENCODER.get_or_init(|| {
        let mut cmd = Command::new(ffmpeg);
        cmd.args(["-hide_banner", "-encoders"])
            .stdin(Stdio::null())
            .stderr(Stdio::null());
        #[cfg(target_os = "windows")]
        cmd.creation_flags(0x08000000);
        let out = cmd
            .output()
            .ok()
            .map(|o| String::from_utf8_lossy(&o.stdout).into_owned())
            .unwrap_or_default();

        #[cfg(target_os = "macos")]
        if out.contains("h264_videotoolbox") {
            return "h264_videotoolbox";
        }
        #[cfg(target_os = "windows")]
        if out.contains("h264_mf") {
            return "h264_mf";
        }
        #[cfg(target_os = "linux")]
        {
            for hw in ["h264_nvenc", "h264_vaapi", "h264_qsv"] {
                if out.contains(hw) {
                    return hw;
                }
            }
        }
        if out.contains("libx264") {
            return "libx264";
        }
        if out.contains("libopenh264") {
            return "libopenh264";
        }
        "mpeg4"
    })
}

pub struct TvFfmpegPipeline {
    stop: Arc<AtomicBool>,
    latest_frame: Arc<Mutex<Vec<u8>>>,
    child: Arc<Mutex<Option<Child>>>,
    width: u32,
    height: u32,
    frame_bytes: usize,
}

impl TvFfmpegPipeline {
    pub fn start(
        tap: Arc<CastAudioTap>,
        video_tap: Arc<CastVideoTap>,
        cfg: CastVideoConfig,
    ) -> Result<Self, String> {
        let ffmpeg = find_ffmpeg().ok_or_else(|| {
            "FFmpeg is not installed on this system. Install FFmpeg to enable Cast TV visuals."
                .to_owned()
        })?;

        let pcm_listener = TcpListener::bind("127.0.0.1:0")
            .map_err(|e| format!("failed to bind local PCM pipe for ffmpeg: {e}"))?;
        let pcm_port = pcm_listener
            .local_addr()
            .map_err(|e| format!("failed to read local PCM pipe port: {e}"))?
            .port();
        let _ = pcm_listener.set_nonblocking(true);

        let sample_rate = tap.sample_rate().max(8_000);
        let encoder = detect_best_h264_encoder(ffmpeg);
        let width = cfg.width;
        let height = cfg.height;
        let fps = cfg.fps;
        let frame_bytes = cfg.frame_bytes();
        let bitrate_arg = format!("{}k", cfg.bitrate_kbps);
        let maxrate_arg = format!("{}k", (cfg.bitrate_kbps * 12) / 10);
        let bufsize_arg = format!("{}k", cfg.bitrate_kbps / 2);

        let mut cmd = Command::new(ffmpeg);
        cmd.args([
            "-hide_banner",
            "-loglevel",
            "error",
            "-f",
            "rawvideo",
            "-pix_fmt",
            "rgba",
            "-video_size",
            &format!("{width}x{height}"),
            "-framerate",
            &fps.to_string(),
            "-i",
            "pipe:0",
            "-f",
            "s16le",
            "-ar",
            &sample_rate.to_string(),
            "-ac",
            "2",
            "-i",
            &format!("tcp://127.0.0.1:{pcm_port}"),
            "-map",
            "0:v:0",
            "-map",
            "1:a:0",
            "-c:v",
            encoder,
        ]);

        match encoder {
            "h264_videotoolbox" => {
                cmd.args([
                    "-realtime",
                    "true",
                    "-profile:v",
                    "high",
                    "-b:v",
                    &bitrate_arg,
                    "-maxrate",
                    &maxrate_arg,
                ]);
            }
            "h264_nvenc" => {
                cmd.args([
                    "-preset",
                    "p4",
                    "-tune",
                    "ll",
                    "-profile:v",
                    "high",
                    "-b:v",
                    &bitrate_arg,
                    "-maxrate",
                    &maxrate_arg,
                    "-bufsize",
                    &bufsize_arg,
                ]);
            }
            "libx264" => {
                let preset = if width >= 1920 && fps >= 60 {
                    "ultrafast"
                } else {
                    "veryfast"
                };
                cmd.args([
                    "-preset",
                    preset,
                    "-tune",
                    "zerolatency",
                    "-profile:v",
                    "high",
                    "-b:v",
                    &bitrate_arg,
                    "-maxrate",
                    &maxrate_arg,
                    "-bufsize",
                    &bufsize_arg,
                ]);
            }
            _ => {
                cmd.args(["-b:v", &bitrate_arg, "-maxrate", &maxrate_arg]);
            }
        }

        cmd.args([
            "-pix_fmt",
            "yuv420p",
            "-g",
            &(fps * 2).to_string(),
            "-c:a",
            "aac",
            "-b:a",
            "192k",
            "-f",
            "mp4",
            "-movflags",
            "frag_keyframe+empty_moov+default_base_moof+omit_tfhd_offset",
            "-flush_packets",
            "1",
            "pipe:1",
        ])
        .stdin(Stdio::piped())
        .stdout(Stdio::piped())
        .stderr(Stdio::inherit());

        #[cfg(target_os = "windows")]
        cmd.creation_flags(0x08000000);

        let mut child = cmd
            .spawn()
            .map_err(|e| format!("failed to launch system ffmpeg: {e}"))?;

        let mut stdin = child
            .stdin
            .take()
            .ok_or_else(|| "ffmpeg stdin unavailable".to_owned())?;
        let mut stdout = child
            .stdout
            .take()
            .ok_or_else(|| "ffmpeg stdout unavailable".to_owned())?;

        let stop = Arc::new(AtomicBool::new(false));
        let mut initial_frame = vec![0u8; frame_bytes];
        for px in initial_frame.as_chunks_mut::<4>().0 {
            px[0] = 14;
            px[1] = 14;
            px[2] = 20;
            px[3] = 255;
        }
        let latest_frame = Arc::new(Mutex::new(initial_frame));
        let child_arc = Arc::new(Mutex::new(Some(child)));

        let audio_stop = Arc::clone(&stop);
        let audio_tap = Arc::clone(&tap);
        std::thread::Builder::new()
            .name("amuseic-cast-tv-audio".to_owned())
            .spawn(move || {
                let deadline = Instant::now() + Duration::from_secs(5);
                let mut stream = loop {
                    if audio_stop.load(Ordering::Relaxed) || Instant::now() >= deadline {
                        return;
                    }
                    match pcm_listener.accept() {
                        Ok((s, _)) => {
                            let _ = s.set_nonblocking(false);
                            let _ = s.set_nodelay(true);
                            break s;
                        }
                        Err(e) if e.kind() == std::io::ErrorKind::WouldBlock => {
                            std::thread::sleep(Duration::from_millis(10));
                        }
                        Err(_) => return,
                    }
                };

                let mut pcm_bytes = Vec::with_capacity(16_384);
                let tick = Duration::from_millis(20);
                let silence_len = ((sample_rate as usize * 20) / 1000).max(256) * 4;
                let silence = vec![0u8; silence_len];
                while !audio_stop.load(Ordering::Relaxed) {
                    pcm_bytes.clear();
                    let n = audio_tap.drain_le_bytes(&mut pcm_bytes, 32_768);
                    if n > 0 {
                        if stream.write_all(&pcm_bytes).is_err() {
                            break;
                        }
                        audio_tap.add_live_bytes_sent(n as u64);
                    } else if stream.write_all(&silence).is_err() {
                        break;
                    }
                    std::thread::sleep(tick);
                }
            })
            .ok();

        let video_stop = Arc::clone(&stop);
        let video_latest = Arc::clone(&latest_frame);
        std::thread::Builder::new()
            .name("amuseic-cast-tv-video".to_owned())
            .spawn(move || {
                let frame_period = Duration::from_micros(1_000_000 / u64::from(fps));
                let mut next_tick = Instant::now();
                let mut scratch = vec![0u8; frame_bytes];
                while !video_stop.load(Ordering::Relaxed) {
                    if let Ok(guard) = video_latest.lock()
                        && guard.len() == frame_bytes
                    {
                        scratch.copy_from_slice(&guard);
                    }
                    if stdin.write_all(&scratch).is_err() {
                        break;
                    }
                    next_tick += frame_period;
                    let now = Instant::now();
                    if next_tick > now {
                        std::thread::sleep(next_tick - now);
                    } else {
                        next_tick = now;
                    }
                }
            })
            .ok();

        let out_stop = Arc::clone(&stop);
        let out_video_tap = Arc::clone(&video_tap);
        std::thread::Builder::new()
            .name("amuseic-cast-tv-mux".to_owned())
            .spawn(move || {
                let mut buf = vec![0u8; 32_768];
                while !out_stop.load(Ordering::Relaxed) {
                    match stdout.read(&mut buf) {
                        Ok(0) => break,
                        Ok(n) => out_video_tap.push_chunk(&buf[..n]),
                        Err(e) if e.kind() == std::io::ErrorKind::Interrupted => continue,
                        Err(_) => break,
                    }
                }
            })
            .ok();

        Ok(Self {
            stop,
            latest_frame,
            child: child_arc,
            width,
            height,
            frame_bytes,
        })
    }

    pub fn push_rgba_frame(&self, rgba: &[u8], width: u32, height: u32) {
        if self.stop.load(Ordering::Relaxed) {
            return;
        }
        if width != self.width || height != self.height || rgba.len() != self.frame_bytes {
            return;
        }
        if let Ok(mut guard) = self.latest_frame.lock() {
            guard.copy_from_slice(rgba);
        }
    }

    pub fn stop(&self) {
        self.stop.store(true, Ordering::SeqCst);
        if let Ok(mut guard) = self.child.lock()
            && let Some(mut c) = guard.take()
        {
            let _ = c.kill();
            let _ = c.wait();
        }
    }
}

impl Drop for TvFfmpegPipeline {
    fn drop(&mut self) {
        self.stop();
    }
}
