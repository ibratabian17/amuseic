use crate::state::{log_error, log_info, shared_hls_backend};
use amuseic_playback::{SongFileError, read_song_file};
use std::path::Path;

pub const UNSUPPORTED: &str = "Amuseic.SongUpload.Unsupported";
pub const TOO_LARGE: &str = "Amuseic.SongUpload.TooLarge";
pub const UNREADABLE: &str = "Amuseic.SongUpload.Unreadable";
pub const FAILED: &str = "Amuseic.SongUpload.Failed";
pub const COVER_FAILED: &str = "Amuseic.SongUpload.CoverFailed";

/// The Apple Account that uploads go to. `None` without one, as with a web sign-in.
pub fn upload_account() -> Option<String> {
    let (id, _) = shared_hls_backend().apple_store().account_summary()?;
    Some(id)
}

/// Uploads one file, or returns the string key of what to tell the user.
/// [`COVER_FAILED`] means that the song itself was uploaded.
pub fn upload_song_file(path: &Path, account_id: Option<&str>) -> Result<(), &'static str> {
    let fail = |key, err: &dyn std::fmt::Display| {
        log_error("library", &format!("Upload of {}: {err}", path.display()));
        key
    };
    let song = read_song_file(path).map_err(|err| {
        let key = match err {
            SongFileError::Unsupported => UNSUPPORTED,
            SongFileError::TooLarge => TOO_LARGE,
            SongFileError::Unreadable(_) => UNREADABLE,
        };
        fail(key, &err)
    })?;
    let store = shared_hls_backend().apple_store();
    let cloud_id = store
        .upload_song(&song.upload, account_id)
        .map_err(|err| fail(FAILED, &err))?;
    log_info("library", &format!("Uploaded a song as {cloud_id}"));
    if let Some(cover) = &song.cover
        && upload_account().as_deref() == account_id
    {
        store
            .upload_song_artwork(&[cloud_id], cover)
            .map_err(|err| fail(COVER_FAILED, &err))?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn names_the_reason_when_a_file_cannot_be_uploaded() {
        let path = std::env::temp_dir().join(format!("amuseic-test-{}.txt", std::process::id()));
        assert_eq!(upload_song_file(&path, None), Err(UNREADABLE));

        std::fs::write(&path, b"not a song").unwrap();
        let result = upload_song_file(&path, None);
        std::fs::remove_file(&path).unwrap();
        assert_eq!(result, Err(UNSUPPORTED));
    }
}
