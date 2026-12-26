//! Reads a local song file for an upload to the cloud library.

use amuseic_apple_auth::{SongUpload, SongUploadFormat};
use std::io::Cursor;
use std::path::Path;
use symphonia::core::codecs::CodecParameters;
use symphonia::core::codecs::audio::AudioDecoderOptions;
use symphonia::core::codecs::audio::well_known::{CODEC_ID_AAC, CODEC_ID_MP3};
use symphonia::core::errors::Error as SymphoniaError;
use symphonia::core::formats::probe::Hint;
use symphonia::core::formats::well_known::{FORMAT_ID_ISOMP4, FORMAT_ID_MP3};
use symphonia::core::formats::{FormatOptions, FormatReader, Track, TrackType};
use symphonia::core::io::MediaSourceStream;
use symphonia::core::meta::{
    MetadataOptions, MetadataRevision, StandardTag, StandardVisualKey, Visual,
};

/// Apple's limits for a song in the cloud library.
const MAX_BYTES: u64 = 200_000_000;
const MAX_DURATION_MS: u64 = 2 * 60 * 60 * 1000;

#[derive(Debug, thiserror::Error)]
pub enum SongFileError {
    #[error("only MP3 and AAC (M4A) files can be uploaded")]
    Unsupported,
    #[error("the song is over 200 MB or 2 hours")]
    TooLarge,
    #[error("{0}")]
    Unreadable(String),
}

pub struct SongFile {
    pub upload: SongUpload,
    /// The embedded cover, which Apple takes separately from the song.
    pub cover: Option<Vec<u8>>,
}

pub fn read_song_file(path: &Path) -> Result<SongFile, SongFileError> {
    let unreadable = |err: std::io::Error| SongFileError::Unreadable(err.to_string());
    if std::fs::metadata(path).map_err(unreadable)?.len() > MAX_BYTES {
        return Err(SongFileError::TooLarge);
    }
    let file_name = path
        .file_name()
        .ok_or_else(|| SongFileError::Unreadable("not a file".into()))?
        .to_string_lossy();
    parse(&file_name, std::fs::read(path).map_err(unreadable)?)
}

fn parse(file_name: &str, audio: Vec<u8>) -> Result<SongFile, SongFileError> {
    let source = MediaSourceStream::new(Box::new(Cursor::new(audio.clone())), Default::default());
    let mut reader = symphonia::default::get_probe()
        .probe(
            &Hint::new(),
            source,
            FormatOptions::default(),
            MetadataOptions::default(),
        )
        .map_err(|_| SongFileError::Unsupported)?;
    let is_video = |track: &Track| matches!(track.codec_params, Some(CodecParameters::Video(_)));
    if reader.tracks().iter().any(is_video) {
        return Err(SongFileError::Unsupported);
    }
    let track = reader
        .default_track(TrackType::Audio)
        .ok_or(SongFileError::Unsupported)?;
    let track_id = track.id;
    let time_base = track.time_base;
    let params = track
        .codec_params
        .as_ref()
        .and_then(|params| params.audio())
        .ok_or(SongFileError::Unsupported)?;
    let format = match (reader.format_info().format, params.codec) {
        (FORMAT_ID_MP3, CODEC_ID_MP3) => SongUploadFormat::Mp3,
        (FORMAT_ID_ISOMP4, CODEC_ID_AAC) => SongUploadFormat::M4a,
        _ => return Err(SongFileError::Unsupported),
    };
    // An MP4 file cannot name a rate over 65535 Hz, so 96 kHz AAC reports a wrong one there.
    let decoder_rate = symphonia::default::get_codecs()
        .make_audio_decoder(params, &AudioDecoderOptions::default())
        .ok()
        .and_then(|decoder| decoder.codec_params().sample_rate);
    let sample_rate = params
        .sample_rate
        .max(decoder_rate)
        .filter(|rate| *rate > 0)
        .ok_or_else(|| SongFileError::Unreadable("no sample rate".into()))?;

    let (audio_bytes, ticks) = measure(reader.as_mut(), track_id)?;
    let duration_ms = time_base
        .and_then(|base| base.calc_duration(ticks.into()))
        .and_then(|time| u64::try_from(time.as_millis()).ok())
        .filter(|ms| *ms > 0)
        .ok_or_else(|| SongFileError::Unreadable("no audio".into()))?;
    if duration_ms > MAX_DURATION_MS {
        return Err(SongFileError::TooLarge);
    }

    let title = Path::new(file_name)
        .file_stem()
        .map(|stem| stem.to_string_lossy().into_owned())
        .unwrap_or_default();
    let mut upload = SongUpload {
        file_name: file_name.to_owned(),
        format,
        audio,
        duration_ms,
        sample_rate,
        bit_rate_kbps: u32::try_from((audio_bytes * 8 + duration_ms / 2) / duration_ms)
            .unwrap_or(u32::MAX),
        title,
        artist: String::new(),
        album: String::new(),
        album_artist: String::new(),
        genre: String::new(),
        composer: String::new(),
        comment: String::new(),
        year: 0,
        track_number: 0,
        track_count: 0,
        disc_number: 0,
        disc_count: 0,
        compilation: false,
    };
    let mut cover = None;
    if let Some(metadata) = reader.metadata().skip_to_latest() {
        apply_tags(&mut upload, metadata);
        cover = front_cover(metadata);
    }
    Ok(SongFile { upload, cover })
}

/// Bytes of audio and their length in ticks. Reads the whole file, so a damaged one fails
/// here and not at Apple.
fn measure(reader: &mut dyn FormatReader, track_id: u32) -> Result<(u64, u64), SongFileError> {
    let (mut bytes, mut ticks) = (0u64, 0u64);
    loop {
        match reader.next_packet() {
            Ok(Some(packet)) if packet.track_id == track_id => {
                bytes += packet.data.len() as u64;
                ticks += packet.dur.get();
            }
            Ok(Some(_)) => {}
            Ok(None) => return Ok((bytes, ticks)),
            Err(SymphoniaError::IoError(err))
                if err.kind() == std::io::ErrorKind::UnexpectedEof =>
            {
                return Ok((bytes, ticks));
            }
            Err(err) => return Err(SongFileError::Unreadable(err.to_string())),
        }
    }
}

fn apply_tags(song: &mut SongUpload, metadata: &MetadataRevision) {
    let per_track = metadata.per_track.iter().map(|track| &track.metadata);
    let tags = std::iter::once(&metadata.media)
        .chain(per_track)
        .flat_map(|container| &container.tags)
        .filter_map(|tag| tag.std.as_ref());
    let number = |value: &u64| u16::try_from(*value).unwrap_or(0);
    for tag in tags {
        match tag {
            StandardTag::TrackTitle(value) if !value.trim().is_empty() => {
                song.title = value.to_string();
            }
            StandardTag::Artist(value) => song.artist = value.to_string(),
            StandardTag::Album(value) => song.album = value.to_string(),
            StandardTag::AlbumArtist(value) => song.album_artist = value.to_string(),
            StandardTag::Genre(value) => song.genre = value.to_string(),
            StandardTag::Composer(value) => song.composer = value.to_string(),
            StandardTag::Comment(value) => song.comment = value.to_string(),
            StandardTag::TrackNumber(value) => song.track_number = number(value),
            StandardTag::TrackTotal(value) => song.track_count = number(value),
            StandardTag::DiscNumber(value) => song.disc_number = number(value),
            StandardTag::DiscTotal(value) => song.disc_count = number(value),
            StandardTag::CompilationFlag(value) => song.compilation = *value,
            StandardTag::RecordingYear(year) | StandardTag::ReleaseYear(year) => song.year = *year,
            StandardTag::RecordingDate(date) | StandardTag::ReleaseDate(date) => {
                if let Some(Ok(year)) = date.get(..4).map(str::parse) {
                    song.year = year;
                }
            }
            _ => {}
        }
    }
}

fn front_cover(metadata: &MetadataRevision) -> Option<Vec<u8>> {
    let per_track = metadata
        .per_track
        .iter()
        .flat_map(|track| &track.metadata.visuals);
    let visuals: Vec<&Visual> = metadata.media.visuals.iter().chain(per_track).collect();
    visuals
        .iter()
        .find(|visual| visual.usage == Some(StandardVisualKey::FrontCover))
        .or(visuals.first())
        .map(|visual| visual.data.to_vec())
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Silent 128 kbps, 44.1 kHz stereo MP3 frames after an ID3v2.3 tag.
    fn mp3(tags: &[(&[u8; 4], &str)], frames: usize) -> Vec<u8> {
        let mut body = Vec::new();
        for (id, value) in tags {
            body.extend_from_slice(*id);
            body.extend_from_slice(&(value.len() as u32 + 1).to_be_bytes());
            body.extend_from_slice(&[0, 0, 0]);
            body.extend_from_slice(value.as_bytes());
        }
        let size = body.len() as u32;
        let mut file = b"ID3\x03\x00\x00".to_vec();
        file.extend([21, 14, 7, 0].map(|shift| (size >> shift & 0x7f) as u8));
        file.extend(body);
        for _ in 0..frames {
            file.extend_from_slice(&[0xff, 0xfb, 0x90, 0x00]);
            file.extend(std::iter::repeat_n(0, 413));
        }
        file
    }

    #[test]
    fn reads_the_tags_and_length_of_an_mp3() {
        let file = mp3(
            &[
                (b"TIT2", "Title"),
                (b"TPE1", "Artist"),
                (b"TALB", "Album"),
                (b"TRCK", "3/12"),
                (b"TYER", "1999"),
            ],
            100,
        );
        let song = parse("file.mp3", file).unwrap().upload;
        assert_eq!(song.format, SongUploadFormat::Mp3);
        assert_eq!(
            (&*song.title, &*song.artist, &*song.album),
            ("Title", "Artist", "Album")
        );
        assert_eq!(
            (song.track_number, song.track_count, song.year),
            (3, 12, 1999)
        );
        assert_eq!((song.sample_rate, song.bit_rate_kbps), (44_100, 128));
        assert!((2_500..=2_700).contains(&song.duration_ms));
    }

    #[test]
    fn names_an_untagged_song_after_its_file() {
        let song = parse("Some Song.mp3", mp3(&[], 50)).unwrap().upload;
        assert_eq!(song.title, "Some Song");
    }

    #[test]
    fn refuses_formats_that_apple_would_want_converted() {
        let mut wav = b"RIFF\x2c\x01\x00\x00WAVEfmt \x10\x00\x00\x00\x01\x00\x02\x00".to_vec();
        wav.extend_from_slice(&44_100u32.to_le_bytes());
        wav.extend_from_slice(&176_400u32.to_le_bytes());
        wav.extend_from_slice(&[4, 0, 16, 0]);
        wav.extend_from_slice(b"data\x08\x01\x00\x00");
        wav.extend_from_slice(&[0; 264]);
        for file in [wav, b"fLaC".to_vec(), b"not audio".to_vec()] {
            assert!(matches!(
                parse("song.mp3", file),
                Err(SongFileError::Unsupported)
            ));
        }
    }
}
