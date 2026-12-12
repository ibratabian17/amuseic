use super::ring::{RING_PUSH_BATCH_FRAMES, SING_OVERLAP_FRAMES, StereoFrame};
use super::shared::SharedAudio;
use crate::resampler::StereoResampler;
use crate::sing::DEMUCS_SAMPLE_RATE;
use std::sync::Arc;
use std::sync::atomic::Ordering;
use std::time::Duration;

#[cfg(target_os = "windows")]
fn lower_sing_worker_priority() {
    #[link(name = "kernel32")]
    unsafe extern "system" {
        fn GetCurrentThread() -> *mut std::ffi::c_void;
        fn SetThreadPriority(thread: *mut std::ffi::c_void, priority: i32) -> i32;
    }
    const THREAD_PRIORITY_BELOW_NORMAL: i32 = -1;
    unsafe {
        let _ = SetThreadPriority(GetCurrentThread(), THREAD_PRIORITY_BELOW_NORMAL);
    }
}

pub(super) fn spawn_sing_worker(shared: Arc<SharedAudio>) {
    let _ = std::thread::Builder::new()
        .name("amuseic-sing-worker".into())
        .spawn(move || {
            #[cfg(target_os = "windows")]
            lower_sing_worker_priority();
            let mut local_epoch = 0u64;
            let mut prev_tail_inst: Vec<f32> = Vec::new();
            let mut prev_tail_voc: Vec<f32> = Vec::new();
            let mut resamp_inst = StereoResampler::new();
            let mut resamp_voc = StereoResampler::new();
            let mut emit_inst: Vec<f32> = Vec::new();
            let mut emit_voc: Vec<f32> = Vec::new();
            let mut out_inst: Vec<f32> = Vec::new();
            let mut out_voc: Vec<f32> = Vec::new();
            let mut flush_inst: Vec<f32> = Vec::new();
            let mut flush_voc: Vec<f32> = Vec::new();
            let mut batch_buf: Vec<StereoFrame> = Vec::with_capacity(RING_PUSH_BATCH_FRAMES);

            loop {
                if shared.shutdown.load(Ordering::Relaxed) {
                    return;
                }

                let (chunk, is_final, epoch_for_chunk) = {
                    let Ok(mut pipe) = shared.sing_pipe.lock() else {
                        return;
                    };
                    loop {
                        if shared.shutdown.load(Ordering::Relaxed) {
                            return;
                        }
                        let cur_epoch = shared.sing_epoch.load(Ordering::SeqCst);
                        if pipe.epoch != cur_epoch {
                            pipe.epoch = cur_epoch;
                            pipe.pcm_44100.clear();
                            pipe.eof = false;
                        }
                        if local_epoch != cur_epoch {
                            local_epoch = cur_epoch;
                            prev_tail_inst.clear();
                            prev_tail_voc.clear();
                            resamp_inst.reset();
                            resamp_voc.reset();
                        }

                        if !shared.sing.is_enabled() {
                            let Ok(g) = shared.sing_pipe_cv.wait(pipe) else {
                                return;
                            };
                            pipe = g;
                            continue;
                        }

                        let needed_samples = shared.sing.segment_samples() * 2;

                        if pipe.pcm_44100.len() < needed_samples && !pipe.eof {
                            let Ok((g, _)) = shared
                                .sing_pipe_cv
                                .wait_timeout(pipe, Duration::from_millis(50))
                            else {
                                return;
                            };
                            pipe = g;
                            continue;
                        }

                        if pipe.pcm_44100.len() < 2 && pipe.eof {
                            let out_rate =
                                shared.out_sample_rate.load(Ordering::Relaxed).max(8_000);
                            if !prev_tail_inst.is_empty() {
                                resamp_inst.process_interleaved(
                                    &prev_tail_inst,
                                    2,
                                    DEMUCS_SAMPLE_RATE,
                                    out_rate,
                                    &mut out_inst,
                                );
                                resamp_voc.process_interleaved(
                                    &prev_tail_voc,
                                    2,
                                    DEMUCS_SAMPLE_RATE,
                                    out_rate,
                                    &mut out_voc,
                                );
                                resamp_inst.flush(&mut flush_inst);
                                resamp_voc.flush(&mut flush_voc);
                                out_inst.extend_from_slice(&flush_inst);
                                out_voc.extend_from_slice(&flush_voc);
                                prev_tail_inst.clear();
                                prev_tail_voc.clear();
                                drop(pipe);
                                if shared.sing_epoch.load(Ordering::SeqCst) == local_epoch {
                                    shared.push_separated_batched(
                                        &out_inst,
                                        &out_voc,
                                        local_epoch,
                                        &mut batch_buf,
                                    );
                                    if shared.sing_epoch.load(Ordering::SeqCst) == local_epoch {
                                        shared.seeking.store(false, Ordering::SeqCst);
                                        shared.decode_eof.store(true, Ordering::SeqCst);
                                    }
                                }
                                let Ok(g) = shared.sing_pipe.lock() else {
                                    return;
                                };
                                pipe = g;
                                pipe.eof = false;
                                continue;
                            }
                            pipe.eof = false;
                            if shared.sing_epoch.load(Ordering::SeqCst) == local_epoch {
                                shared.seeking.store(false, Ordering::SeqCst);
                                shared.decode_eof.store(true, Ordering::SeqCst);
                            }
                            continue;
                        }

                        let mut take_samples = pipe.pcm_44100.len().min(needed_samples);
                        take_samples -= take_samples % 2;
                        let is_final = pipe.eof && take_samples == pipe.pcm_44100.len();

                        let mut chunk = Vec::with_capacity(take_samples);
                        for i in 0..take_samples {
                            chunk.push(pipe.pcm_44100[i]);
                        }

                        let drain_samples = if is_final {
                            take_samples
                        } else {
                            let ov = (SING_OVERLAP_FRAMES * 2).min(take_samples / 2);
                            take_samples.saturating_sub(ov)
                        };
                        pipe.pcm_44100.drain(..drain_samples);
                        if is_final {
                            pipe.eof = false;
                        }
                        shared.sing_pipe_space_cv.notify_all();
                        break (chunk, is_final, local_epoch);
                    }
                };

                let out_rate = shared.out_sample_rate.load(Ordering::Relaxed).max(8_000);
                let max_ring = shared.max_buffer_frames(out_rate);
                while shared.active_ring().len() >= max_ring
                    && !shared.shutdown.load(Ordering::Relaxed)
                    && shared.sing_epoch.load(Ordering::SeqCst) == epoch_for_chunk
                {
                    std::thread::sleep(Duration::from_millis(10));
                }

                if shared.shutdown.load(Ordering::Relaxed)
                    || shared.sing_epoch.load(Ordering::SeqCst) != epoch_for_chunk
                {
                    continue;
                }

                let (voc_44100, inst_44100) = match shared.sing.separate_chunk_44100(&chunk) {
                    Ok((v, i)) => (v, i),
                    Err(err) => {
                        eprintln!(
                            "[amuseic-sing] separation error (passing original audio): {err}"
                        );
                        (vec![0.0f32; chunk.len()], chunk)
                    }
                };
                // Give the UI/GPU compositor and audio threads a brief scheduling window
                // between back-to-back inference chunks.
                #[cfg(not(target_os = "macos"))]
                std::thread::sleep(std::time::Duration::from_millis(8));

                if shared.sing_epoch.load(Ordering::SeqCst) != epoch_for_chunk {
                    continue;
                }

                let chunk_frames = voc_44100.len().min(inst_44100.len()) / 2;
                let prev_ov_frames = (prev_tail_inst.len() / 2).min(chunk_frames);
                let keep_tail_frames = if is_final {
                    0
                } else {
                    SING_OVERLAP_FRAMES.min(chunk_frames.saturating_sub(prev_ov_frames))
                };
                let body_end = chunk_frames.saturating_sub(keep_tail_frames);

                emit_inst.clear();
                emit_voc.clear();
                emit_inst.reserve(body_end * 2);
                emit_voc.reserve(body_end * 2);

                if prev_ov_frames > 0 {
                    let denom = prev_ov_frames as f32;
                    for i in 0..prev_ov_frames {
                        let w_new = 0.5 * (1.0 - (std::f32::consts::PI * (i as f32) / denom).cos());
                        let w_old = 1.0 - w_new;
                        let idx = i * 2;
                        emit_inst.push(prev_tail_inst[idx] * w_old + inst_44100[idx] * w_new);
                        emit_inst
                            .push(prev_tail_inst[idx + 1] * w_old + inst_44100[idx + 1] * w_new);
                        emit_voc.push(prev_tail_voc[idx] * w_old + voc_44100[idx] * w_new);
                        emit_voc.push(prev_tail_voc[idx + 1] * w_old + voc_44100[idx + 1] * w_new);
                    }
                }

                if body_end > prev_ov_frames {
                    emit_inst.extend_from_slice(&inst_44100[prev_ov_frames * 2..body_end * 2]);
                    emit_voc.extend_from_slice(&voc_44100[prev_ov_frames * 2..body_end * 2]);
                }

                prev_tail_inst.clear();
                prev_tail_voc.clear();
                if keep_tail_frames > 0 {
                    prev_tail_inst.extend_from_slice(&inst_44100[body_end * 2..chunk_frames * 2]);
                    prev_tail_voc.extend_from_slice(&voc_44100[body_end * 2..chunk_frames * 2]);
                }

                resamp_inst.process_interleaved(
                    &emit_inst,
                    2,
                    DEMUCS_SAMPLE_RATE,
                    out_rate,
                    &mut out_inst,
                );
                resamp_voc.process_interleaved(
                    &emit_voc,
                    2,
                    DEMUCS_SAMPLE_RATE,
                    out_rate,
                    &mut out_voc,
                );

                if is_final {
                    resamp_inst.flush(&mut flush_inst);
                    resamp_voc.flush(&mut flush_voc);
                    out_inst.extend_from_slice(&flush_inst);
                    out_voc.extend_from_slice(&flush_voc);
                }

                if shared.sing_epoch.load(Ordering::SeqCst) != epoch_for_chunk {
                    continue;
                }

                shared.push_separated_batched(&out_inst, &out_voc, epoch_for_chunk, &mut batch_buf);
                if shared.sing_epoch.load(Ordering::SeqCst) == epoch_for_chunk {
                    shared.seeking.store(false, Ordering::SeqCst);
                    if is_final {
                        shared.decode_eof.store(true, Ordering::SeqCst);
                    }
                }
            }
        });
}
