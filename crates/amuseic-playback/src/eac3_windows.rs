//! Windows Media Foundation AC-3 / E-AC-3 decoder.
//!
//! Uses the Dolby Digital Plus decoder MFT when it is installed (Dolby Audio
//! extension). Every failure is reported as an `Err` so the caller can fall
//! back to the pure-Rust software decoder.

use crate::traits::PlaybackError;
use std::sync::OnceLock;
use windows::Win32::Media::MediaFoundation::*;
use windows::Win32::System::Com::{
    CLSCTX_INPROC_SERVER, COINIT_MULTITHREADED, CoInitializeEx, CoUninitialize,
};
use windows::core::{GUID, Interface};

fn err(msg: impl Into<String>) -> PlaybackError {
    PlaybackError::Decode(msg.into())
}

pub struct MfDolbyDecoder {
    mft: IMFTransform,
    is_eac3: bool,
    sample_rate: u32,
    out_buf_size: u32,
    com_initialized: bool,
}

fn ensure_mf_started() -> Result<(), PlaybackError> {
    static MF_INIT: OnceLock<Result<(), String>> = OnceLock::new();
    MF_INIT
        .get_or_init(|| unsafe {
            MFStartup(MF_VERSION, MFSTARTUP_FULL).map_err(|e| format!("MFStartup: {e}"))
        })
        .clone()
        .map_err(err)
}

// The MFT is only ever used from the decoder thread that owns it.
unsafe impl Send for MfDolbyDecoder {}

impl MfDolbyDecoder {
    pub fn new(is_eac3: bool, sample_rate: u32, in_channels: u32) -> Result<Self, PlaybackError> {
        unsafe {
            let com_hr = CoInitializeEx(None, COINIT_MULTITHREADED);
            let com_initialized = com_hr.is_ok();
            struct ComGuard(bool);
            impl Drop for ComGuard {
                fn drop(&mut self) {
                    if self.0 {
                        unsafe {
                            CoUninitialize();
                        }
                    }
                }
            }
            let mut com_guard = ComGuard(com_initialized);
            ensure_mf_started()?;

            let subtype: GUID = if is_eac3 {
                MFAudioFormat_Dolby_DDPlus
            } else {
                MFAudioFormat_Dolby_AC3
            };
            let in_info = MFT_REGISTER_TYPE_INFO {
                guidMajorType: MFMediaType_Audio,
                guidSubtype: subtype,
            };

            let mut activates: *mut Option<IMFActivate> = std::ptr::null_mut();
            let mut count = 0u32;
            MFTEnumEx(
                MFT_CATEGORY_AUDIO_DECODER,
                MFT_ENUM_FLAG_SYNCMFT | MFT_ENUM_FLAG_LOCALMFT | MFT_ENUM_FLAG_SORTANDFILTER,
                Some(&in_info),
                None,
                &mut activates,
                &mut count,
            )
            .map_err(|e| err(format!("MFTEnumEx: {e}")))?;
            if count == 0 || activates.is_null() {
                return Err(err("no Dolby decoder MFT installed"));
            }
            let first = (*activates).clone();
            for i in 0..count as usize {
                std::ptr::drop_in_place(activates.add(i));
            }
            windows::Win32::System::Com::CoTaskMemFree(Some(activates as *const _));
            let activate = first.ok_or_else(|| err("null MFT activate"))?;
            let mft: IMFTransform = activate
                .ActivateObject()
                .map_err(|e| err(format!("ActivateObject: {e}")))?;

            let in_type = MFCreateMediaType().map_err(|e| err(format!("{e}")))?;
            in_type
                .SetGUID(&MF_MT_MAJOR_TYPE, &MFMediaType_Audio)
                .map_err(|e| err(format!("{e}")))?;
            in_type
                .SetGUID(&MF_MT_SUBTYPE, &subtype)
                .map_err(|e| err(format!("{e}")))?;
            in_type
                .SetUINT32(&MF_MT_AUDIO_SAMPLES_PER_SECOND, sample_rate)
                .map_err(|e| err(format!("{e}")))?;
            in_type
                .SetUINT32(&MF_MT_AUDIO_NUM_CHANNELS, in_channels.max(2))
                .map_err(|e| err(format!("{e}")))?;
            mft.SetInputType(0, &in_type, 0)
                .map_err(|e| err(format!("SetInputType: {e}")))?;

            // Pick a float PCM output type offered by the decoder, forcing stereo.
            let mut chosen = false;
            let mut idx = 0u32;
            while let Ok(t) = mft.GetOutputAvailableType(0, idx) {
                idx += 1;
                if t.GetGUID(&MF_MT_SUBTYPE).ok() != Some(MFAudioFormat_Float) {
                    continue;
                }
                let _ = t.SetUINT32(&MF_MT_AUDIO_NUM_CHANNELS, 2);
                let _ = t.SetUINT32(&MF_MT_AUDIO_CHANNEL_MASK, 0x3);
                let _ = t.SetUINT32(&MF_MT_AUDIO_BLOCK_ALIGNMENT, 8);
                let _ = t.SetUINT32(&MF_MT_AUDIO_AVG_BYTES_PER_SECOND, sample_rate * 8);
                let _ = t.SetUINT32(&MF_MT_AUDIO_SAMPLES_PER_SECOND, sample_rate);
                if mft.SetOutputType(0, &t, 0).is_ok() {
                    chosen = true;
                    break;
                }
            }
            if !chosen {
                return Err(err("Dolby MFT offers no float stereo output"));
            }

            let info = mft
                .GetOutputStreamInfo(0)
                .map_err(|e| err(format!("GetOutputStreamInfo: {e}")))?;
            let _ = mft.ProcessMessage(MFT_MESSAGE_NOTIFY_BEGIN_STREAMING, 0);
            let _ = mft.ProcessMessage(MFT_MESSAGE_NOTIFY_START_OF_STREAM, 0);

            com_guard.0 = false;
            Ok(Self {
                mft,
                is_eac3,
                sample_rate,
                out_buf_size: info.cbSize.max(1536 * 8 * 4),
                com_initialized,
            })
        }
    }

    pub fn reset(&mut self) {
        unsafe {
            let _ = self.mft.ProcessMessage(MFT_MESSAGE_COMMAND_FLUSH, 0);
        }
    }

    fn decode(&mut self, frame: &[u8]) -> Result<Vec<f32>, PlaybackError> {
        unsafe {
            let buf = MFCreateMemoryBuffer(frame.len() as u32)
                .map_err(|e| err(format!("MFCreateMemoryBuffer: {e}")))?;
            let mut ptr = std::ptr::null_mut();
            buf.Lock(&mut ptr, None, None)
                .map_err(|e| err(format!("Lock: {e}")))?;
            std::ptr::copy_nonoverlapping(frame.as_ptr(), ptr, frame.len());
            buf.Unlock().map_err(|e| err(format!("Unlock: {e}")))?;
            buf.SetCurrentLength(frame.len() as u32)
                .map_err(|e| err(format!("{e}")))?;
            let sample = MFCreateSample().map_err(|e| err(format!("{e}")))?;
            sample.AddBuffer(&buf).map_err(|e| err(format!("{e}")))?;
            self.mft
                .ProcessInput(0, &sample, 0)
                .map_err(|e| err(format!("ProcessInput: {e}")))?;

            let mut out = Vec::new();
            loop {
                let out_buf =
                    MFCreateMemoryBuffer(self.out_buf_size).map_err(|e| err(format!("{e}")))?;
                let out_sample = MFCreateSample().map_err(|e| err(format!("{e}")))?;
                out_sample
                    .AddBuffer(&out_buf)
                    .map_err(|e| err(format!("{e}")))?;
                let mut data = [MFT_OUTPUT_DATA_BUFFER {
                    dwStreamID: 0,
                    pSample: std::mem::ManuallyDrop::new(Some(out_sample)),
                    dwStatus: 0,
                    pEvents: std::mem::ManuallyDrop::new(None),
                }];
                let mut status = 0u32;
                let res = self.mft.ProcessOutput(0, &mut data, &mut status);
                let produced = std::mem::ManuallyDrop::take(&mut data[0].pSample);
                let _ = std::mem::ManuallyDrop::take(&mut data[0].pEvents);
                match res {
                    Ok(()) => {
                        if let Some(s) = produced {
                            let b = s
                                .ConvertToContiguousBuffer()
                                .map_err(|e| err(format!("{e}")))?;
                            let mut p = std::ptr::null_mut();
                            let mut len = 0u32;
                            b.Lock(&mut p, None, Some(&mut len))
                                .map_err(|e| err(format!("{e}")))?;
                            let floats = std::slice::from_raw_parts(
                                p as *const f32,
                                (len as usize) / std::mem::size_of::<f32>(),
                            );
                            out.extend_from_slice(floats);
                            let _ = b.Unlock();
                        }
                    }
                    Err(e) if e.code() == MF_E_TRANSFORM_NEED_MORE_INPUT => break,
                    Err(e) if e.code() == MF_E_TRANSFORM_STREAM_CHANGE => {
                        let mut renegotiated = false;
                        let mut idx = 0u32;
                        while let Ok(t) = self.mft.GetOutputAvailableType(0, idx) {
                            idx += 1;
                            if t.GetGUID(&MF_MT_SUBTYPE).ok() != Some(MFAudioFormat_Float) {
                                continue;
                            }
                            let _ = t.SetUINT32(&MF_MT_AUDIO_NUM_CHANNELS, 2);
                            let _ = t.SetUINT32(&MF_MT_AUDIO_CHANNEL_MASK, 0x3);
                            let _ = t.SetUINT32(&MF_MT_AUDIO_BLOCK_ALIGNMENT, 8);
                            let _ = t
                                .SetUINT32(&MF_MT_AUDIO_AVG_BYTES_PER_SECOND, self.sample_rate * 8);
                            let _ = t.SetUINT32(&MF_MT_AUDIO_SAMPLES_PER_SECOND, self.sample_rate);
                            if self.mft.SetOutputType(0, &t, 0).is_ok() {
                                renegotiated = true;
                                break;
                            }
                        }
                        if !renegotiated {
                            return Err(err("Dolby MFT stream change renegotiation failed"));
                        }
                        if let Ok(info) = self.mft.GetOutputStreamInfo(0) {
                            self.out_buf_size = info.cbSize.max(1536 * 8 * 4);
                        }
                        continue;
                    }
                    Err(e) => return Err(err(format!("ProcessOutput: {e}"))),
                }
            }
            Ok(out)
        }
    }
}

impl Drop for MfDolbyDecoder {
    fn drop(&mut self) {
        unsafe {
            let _ = self.mft.ProcessMessage(MFT_MESSAGE_NOTIFY_END_OF_STREAM, 0);
            let _ = self.mft.ProcessMessage(MFT_MESSAGE_NOTIFY_END_STREAMING, 0);
            if self.com_initialized {
                CoUninitialize();
            }
        }
        let _ = CLSCTX_INPROC_SERVER;
    }
}

pub fn decode_frame(
    slot: &mut Option<MfDolbyDecoder>,
    frame: &[u8],
    is_eac3: bool,
    sample_rate: u32,
    in_channels: u32,
) -> Result<Vec<f32>, PlaybackError> {
    let needs_recreate = match slot {
        Some(d) => d.is_eac3 != is_eac3 || d.sample_rate != sample_rate,
        None => true,
    };
    if needs_recreate {
        *slot = Some(MfDolbyDecoder::new(is_eac3, sample_rate, in_channels)?);
    }
    slot.as_mut().unwrap().decode(frame)
}
