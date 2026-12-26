use serde::Deserialize;
use std::path::{Path, PathBuf};

const REPO_OWNER: &str = "ibratabian17";
const REPO_NAME: &str = "amuseic";

pub fn releases_web_url() -> String {
    format!("https://github.com/{REPO_OWNER}/{REPO_NAME}/releases")
}

fn releases_api_url() -> String {
    format!(
        "https://{host}/repos/{REPO_OWNER}/{REPO_NAME}/releases?per_page=20",
        host = "api.github.com"
    )
}

#[allow(dead_code)]
#[derive(Debug, Clone, PartialEq, Eq)]
pub enum InstallTarget {
    /// macOS packaged `.app` bundle (e.g. `/Applications/AMuseic.app`).
    MacosAppBundle(PathBuf),
    /// Windows portable bundle directory containing `AMuseic.exe` + `qt.conf`.
    WindowsPortableDir(PathBuf),
    /// Linux AppImage file path (from `APPIMAGE` env var).
    LinuxAppImage(PathBuf),
    /// Linux portable AppDir directory (contains `AppRun` and `usr/bin/AMuseic`).
    LinuxPortableAppDir(PathBuf),
    /// Linux `.deb` package managed by dpkg/apt (installed under `/opt/amuseic`).
    LinuxDebPackage,
    /// Linux `.rpm` package managed by rpm/dnf/zypper (installed under `/opt/amuseic`).
    LinuxRpmPackage,
    /// Linux Flatpak sandbox (`FLATPAK_ID` set) — downloads `.flatpak` and opens via portal.
    LinuxFlatpak,
}

impl InstallTarget {
    pub fn supports_asset_url(&self, url: &str) -> bool {
        let lower = url.trim().to_ascii_lowercase();
        if !lower.starts_with("https://") {
            return false;
        }
        match self {
            Self::MacosAppBundle(_) | Self::WindowsPortableDir(_) => lower.ends_with(".zip"),
            Self::LinuxAppImage(_) => lower.ends_with(".appimage"),
            Self::LinuxPortableAppDir(_) => lower.ends_with(".tar.gz"),
            Self::LinuxDebPackage => lower.ends_with(".deb"),
            Self::LinuxRpmPackage => lower.ends_with(".rpm"),
            Self::LinuxFlatpak => lower.ends_with(".flatpak"),
        }
    }
}

#[allow(dead_code)]
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum InstallOutcome {
    /// Detached updater helper is waiting for this process to exit, will replace files, and relaunch.
    ExitAndRelaunch,
    /// Handed off to an external desktop installer (e.g. Flatpak software center); keep app alive.
    HandedOffToInstaller,
}

/// Returns the `.app` bundle root if `exe` lives at `<Bundle>.app/Contents/MacOS/<bin>`.
#[cfg(any(target_os = "macos", test))]
pub fn detect_macos_app_bundle_from_exe(exe: &Path) -> Option<PathBuf> {
    let macos_dir = exe.parent()?;
    if macos_dir.file_name().and_then(|n| n.to_str()) != Some("MacOS") {
        return None;
    }
    let contents_dir = macos_dir.parent()?;
    if contents_dir.file_name().and_then(|n| n.to_str()) != Some("Contents") {
        return None;
    }
    let bundle_dir = contents_dir.parent()?;
    let ext = bundle_dir.extension().and_then(|e| e.to_str())?;
    if !ext.eq_ignore_ascii_case("app") {
        return None;
    }
    Some(bundle_dir.to_path_buf())
}

/// Returns the Windows portable bundle directory if `exe` sits next to `qt.conf`
/// and is not inside a Cargo `target/debug` or `target/release` build output.
#[cfg(any(target_os = "windows", test))]
pub fn detect_windows_portable_dir_from_exe(exe: &Path, has_qt_conf: bool) -> Option<PathBuf> {
    if !has_qt_conf {
        return None;
    }
    let dir = exe.parent()?;
    let dir_name = dir
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    let parent_name = dir
        .parent()
        .and_then(|p| p.file_name())
        .and_then(|n| n.to_str())
        .unwrap_or("")
        .to_ascii_lowercase();
    if parent_name == "target" && matches!(dir_name.as_str(), "debug" | "release") {
        return None;
    }
    Some(dir.to_path_buf())
}

/// Returns the Linux portable AppDir root if `exe` lives at `<AppDir>/usr/bin/<bin>`,
/// `<AppDir>/AppRun` exists, and `<AppDir>` is not a system package path (`/opt/amuseic` or `/`).
#[cfg(any(target_os = "linux", test))]
pub fn detect_linux_portable_appdir_from_exe(exe: &Path, has_apprun: bool) -> Option<PathBuf> {
    if !has_apprun {
        return None;
    }
    let bin_dir = exe.parent()?;
    if bin_dir.file_name().and_then(|n| n.to_str()) != Some("bin") {
        return None;
    }
    let usr_dir = bin_dir.parent()?;
    if usr_dir.file_name().and_then(|n| n.to_str()) != Some("usr") {
        return None;
    }
    let appdir = usr_dir.parent()?;
    if appdir == Path::new("/") || appdir == Path::new("/opt/amuseic") {
        return None;
    }
    Some(appdir.to_path_buf())
}

#[cfg(target_os = "macos")]
pub fn detect_install_target() -> Option<InstallTarget> {
    let exe = std::env::current_exe().ok()?;
    let canonical = std::fs::canonicalize(&exe).unwrap_or(exe);
    detect_macos_app_bundle_from_exe(&canonical).map(InstallTarget::MacosAppBundle)
}

#[cfg(target_os = "windows")]
pub fn detect_install_target() -> Option<InstallTarget> {
    let exe = std::env::current_exe().ok()?;
    let canonical = std::fs::canonicalize(&exe).unwrap_or(exe);
    let has_qt_conf = canonical
        .parent()
        .is_some_and(|p| p.join("qt.conf").is_file());
    detect_windows_portable_dir_from_exe(&canonical, has_qt_conf)
        .map(InstallTarget::WindowsPortableDir)
}

#[cfg(target_os = "linux")]
pub fn detect_install_target() -> Option<InstallTarget> {
    if std::env::var_os("FLATPAK_ID").is_some() {
        return Some(InstallTarget::LinuxFlatpak);
    }
    if let Some(appimage) = std::env::var_os("APPIMAGE") {
        let path = PathBuf::from(appimage);
        if !path.as_os_str().is_empty() && path.is_file() {
            return Some(InstallTarget::LinuxAppImage(path));
        }
    }
    let exe = std::env::current_exe().ok()?;
    let canonical = std::fs::canonicalize(&exe).unwrap_or(exe);
    if canonical.starts_with("/opt/amuseic") {
        if std::process::Command::new("dpkg-query")
            .args(["-W", "-f=${Status}", "amuseic"])
            .output()
            .is_ok_and(|o| {
                o.status.success()
                    && String::from_utf8_lossy(&o.stdout).contains("install ok installed")
            })
        {
            return Some(InstallTarget::LinuxDebPackage);
        }
        if std::process::Command::new("rpm")
            .args(["-q", "amuseic"])
            .output()
            .is_ok_and(|o| o.status.success())
        {
            return Some(InstallTarget::LinuxRpmPackage);
        }
    }
    let has_apprun = canonical
        .parent()
        .and_then(|b| b.parent())
        .and_then(|u| u.parent())
        .is_some_and(|appdir| appdir.join("AppRun").is_file());
    detect_linux_portable_appdir_from_exe(&canonical, has_apprun)
        .map(InstallTarget::LinuxPortableAppDir)
}

#[cfg(not(any(target_os = "macos", target_os = "windows", target_os = "linux")))]
pub fn detect_install_target() -> Option<InstallTarget> {
    None
}

pub fn can_self_update() -> bool {
    detect_install_target().is_some()
}

pub fn can_self_update_for_url(download_url: &str) -> bool {
    detect_install_target().is_some_and(|target| target.supports_asset_url(download_url))
}

#[derive(Debug, Clone)]
pub enum InstallProgress {
    Downloading { downloaded: u64, total: Option<u64> },
    Extracting,
    Installing,
}

#[cfg(any(unix, test))]
fn shell_single_quote(raw: &str) -> String {
    format!("'{}'", raw.replace('\'', "'\\''"))
}

#[cfg(any(windows, test))]
fn powershell_single_quote(raw: &str) -> String {
    format!("'{}'", raw.replace('\'', "''"))
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum UpdateChannel {
    Stable,
    Nightly,
}

impl UpdateChannel {
    pub fn from_str_lossy(raw: &str) -> Self {
        if raw.trim().eq_ignore_ascii_case("nightly") {
            Self::Nightly
        } else {
            Self::Stable
        }
    }

    pub fn as_str(self) -> &'static str {
        match self {
            Self::Stable => "stable",
            Self::Nightly => "nightly",
        }
    }
}

pub fn current_app_version() -> &'static str {
    env!("CARGO_PKG_VERSION")
}

pub fn current_git_sha() -> &'static str {
    option_env!("AMUSEIC_GIT_SHA").unwrap_or("")
}

pub fn current_build_channel() -> &'static str {
    option_env!("AMUSEIC_BUILD_CHANNEL").unwrap_or("stable")
}

pub fn current_version_display() -> String {
    let ver = current_app_version();
    let sha = current_git_sha().trim();
    if current_build_channel() == "nightly" && sha.len() >= 7 {
        format!("v{ver}+{}", &sha[..7])
    } else {
        format!("v{ver}")
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct UpdateCheckResult {
    pub channel: String,
    pub update_available: bool,
    pub latest_version: String,
    pub tag_name: String,
    pub published_at: String,
    pub release_notes: String,
    pub release_url: String,
    pub download_url: String,
    pub asset_name: String,
}

#[derive(Debug, Clone, Deserialize)]
struct GitHubRelease {
    #[serde(default)]
    tag_name: String,
    #[serde(default)]
    name: Option<String>,
    #[serde(default)]
    body: Option<String>,
    #[serde(default)]
    draft: bool,
    #[serde(default)]
    prerelease: bool,
    #[serde(default)]
    target_commitish: Option<String>,
    #[serde(default)]
    html_url: String,
    #[serde(default)]
    published_at: Option<String>,
    #[serde(default)]
    created_at: Option<String>,
    #[serde(default)]
    assets: Vec<GitHubAsset>,
}

#[derive(Debug, Clone, Deserialize)]
struct GitHubAsset {
    #[serde(default)]
    name: String,
    #[serde(default)]
    browser_download_url: String,
}

fn parse_semver(raw: &str) -> Option<(u64, u64, u64)> {
    let trimmed = raw.trim().trim_start_matches(['v', 'V']);
    let core = trimmed.split(['+', '-']).next().unwrap_or(trimmed);
    let mut parts = core.split('.');
    let major = parts.next()?.parse::<u64>().ok()?;
    let minor = parts.next()?.parse::<u64>().ok()?;
    let patch = parts.next()?.parse::<u64>().ok()?;
    if parts.next().is_some() {
        return None;
    }
    Some((major, minor, patch))
}

fn is_hex_sha(s: &str, min_len: usize) -> bool {
    s.len() >= min_len && s.len() <= 40 && s.bytes().all(|b| b.is_ascii_hexdigit())
}

fn extract_nightly_sha(release: &GitHubRelease) -> Option<String> {
    if let Some(body) = release.body.as_deref() {
        if let Some(idx) = body.find("built from [") {
            let rest = &body[idx + "built from [".len()..];
            if let Some(end) = rest.find(']') {
                let candidate = rest[..end].trim();
                if is_hex_sha(candidate, 7) {
                    return Some(candidate.to_ascii_lowercase());
                }
            }
        }
        if let Some(ver_line) = extract_nightly_version_token(body)
            && let Some((_, sha_part)) = ver_line.split_once('+')
            && is_hex_sha(sha_part, 7)
        {
            return Some(sha_part.to_ascii_lowercase());
        }
    }
    if let Some(commitish) = release.target_commitish.as_deref() {
        let trimmed = commitish.trim();
        if is_hex_sha(trimmed, 7) {
            return Some(trimmed.to_ascii_lowercase());
        }
    }
    None
}

fn extract_nightly_version_token(body: &str) -> Option<String> {
    let first_line = body.lines().next()?.trim();
    let rest = first_line
        .strip_prefix("Version ")
        .or_else(|| first_line.strip_prefix("version "))?;
    let token = rest
        .split(|c: char| c.is_whitespace() || c == ',' || c == ')')
        .next()?
        .trim();
    if token.is_empty() {
        None
    } else {
        Some(token.to_owned())
    }
}

fn format_date_short(iso: Option<&str>) -> String {
    let raw = iso.unwrap_or("").trim();
    if raw.len() >= 10 && raw.as_bytes()[4] == b'-' && raw.as_bytes()[7] == b'-' {
        raw[..10].to_owned()
    } else {
        raw.to_owned()
    }
}

fn select_asset_for_platform<'a>(
    assets: &'a [GitHubAsset],
    os: &str,
    arch: &str,
    linux_pkg_hint: Option<&str>,
) -> Option<&'a GitHubAsset> {
    let expected_names: Vec<&str> = match (os, arch) {
        ("macos", "aarch64") => vec!["AMuseic-macos-arm64.zip"],
        ("macos", "x86_64") => vec!["AMuseic-macos-x86_64.zip"],
        ("windows", "x86_64") => vec!["AMuseic-windows-x64.zip"],
        ("windows", "aarch64") => vec!["AMuseic-windows-arm64.zip"],
        ("linux", "x86_64") => match linux_pkg_hint {
            Some("flatpak") => vec![
                "AMuseic-linux-x86_64.flatpak",
                "AMuseic-linux-x86_64.AppImage",
                "AMuseic-linux-x86_64.tar.gz",
            ],
            Some("deb") => vec![
                "AMuseic-linux-x86_64.deb",
                "AMuseic-linux-x86_64.AppImage",
                "AMuseic-linux-x86_64.tar.gz",
            ],
            Some("rpm") => vec![
                "AMuseic-linux-x86_64.rpm",
                "AMuseic-linux-x86_64.AppImage",
                "AMuseic-linux-x86_64.tar.gz",
            ],
            Some("tarball") => vec![
                "AMuseic-linux-x86_64.tar.gz",
                "AMuseic-linux-x86_64.AppImage",
            ],
            _ => vec![
                "AMuseic-linux-x86_64.AppImage",
                "AMuseic-linux-x86_64.tar.gz",
                "AMuseic-linux-x86_64.deb",
                "AMuseic-linux-x86_64.rpm",
                "AMuseic-linux-x86_64.flatpak",
            ],
        },
        ("linux", "aarch64") => match linux_pkg_hint {
            Some("flatpak") => vec![
                "AMuseic-linux-aarch64.flatpak",
                "AMuseic-linux-aarch64.AppImage",
                "AMuseic-linux-aarch64.tar.gz",
            ],
            Some("deb") => vec![
                "AMuseic-linux-aarch64.deb",
                "AMuseic-linux-aarch64.AppImage",
                "AMuseic-linux-aarch64.tar.gz",
            ],
            Some("rpm") => vec![
                "AMuseic-linux-aarch64.rpm",
                "AMuseic-linux-aarch64.AppImage",
                "AMuseic-linux-aarch64.tar.gz",
            ],
            Some("tarball") => vec![
                "AMuseic-linux-aarch64.tar.gz",
                "AMuseic-linux-aarch64.AppImage",
            ],
            _ => vec![
                "AMuseic-linux-aarch64.AppImage",
                "AMuseic-linux-aarch64.tar.gz",
                "AMuseic-linux-aarch64.deb",
                "AMuseic-linux-aarch64.rpm",
                "AMuseic-linux-aarch64.flatpak",
            ],
        },
        _ => Vec::new(),
    };

    for expected in expected_names {
        if let Some(found) = assets
            .iter()
            .find(|a| a.name.eq_ignore_ascii_case(expected) && !a.browser_download_url.is_empty())
        {
            return Some(found);
        }
    }

    let os_token = match os {
        "macos" => "macos",
        "windows" => "windows",
        "linux" => "linux",
        _ => return None,
    };
    let arch_token = match (os, arch) {
        ("macos", "aarch64") | ("windows", "aarch64") => "arm64",
        ("linux", "aarch64") => "aarch64",
        ("windows", "x86_64") => "x64",
        (_, "x86_64") => "x86_64",
        _ => arch,
    };
    assets.iter().find(|a| {
        let lower = a.name.to_ascii_lowercase();
        lower.contains(os_token) && lower.contains(arch_token) && !a.browser_download_url.is_empty()
    })
}

fn detect_linux_pkg_hint() -> Option<&'static str> {
    #[cfg(target_os = "linux")]
    {
        match detect_install_target() {
            Some(InstallTarget::LinuxFlatpak) => Some("flatpak"),
            Some(InstallTarget::LinuxAppImage(_)) => Some("appimage"),
            Some(InstallTarget::LinuxDebPackage) => Some("deb"),
            Some(InstallTarget::LinuxRpmPackage) => Some("rpm"),
            Some(InstallTarget::LinuxPortableAppDir(_)) => Some("tarball"),
            _ => None,
        }
    }
    #[cfg(not(target_os = "linux"))]
    {
        None
    }
}

#[allow(clippy::too_many_arguments)]
fn evaluate_releases(
    releases: &[GitHubRelease],
    channel: UpdateChannel,
    current_version: &str,
    current_sha: &str,
    running_channel: &str,
    os: &str,
    arch: &str,
    linux_pkg_hint: Option<&str>,
) -> Result<UpdateCheckResult, String> {
    let published: Vec<&GitHubRelease> = releases.iter().filter(|r| !r.draft).collect();

    let selected = match channel {
        UpdateChannel::Stable => {
            let mut stable_candidates: Vec<&GitHubRelease> = published
                .iter()
                .copied()
                .filter(|r| !r.prerelease && !r.tag_name.eq_ignore_ascii_case("nightly"))
                .collect();
            if stable_candidates.is_empty() {
                return Err("No stable release found on GitHub yet.".to_owned());
            }
            stable_candidates.sort_by(|a, b| {
                let va = parse_semver(&a.tag_name);
                let vb = parse_semver(&b.tag_name);
                vb.cmp(&va)
            });
            stable_candidates[0]
        }
        UpdateChannel::Nightly => published
            .iter()
            .copied()
            .find(|r| r.tag_name.eq_ignore_ascii_case("nightly"))
            .or_else(|| published.iter().copied().find(|r| r.prerelease))
            .ok_or_else(|| "No nightly release found on GitHub yet.".to_owned())?,
    };

    let release_url = if selected.html_url.trim().is_empty() {
        releases_web_url()
    } else {
        selected.html_url.trim().to_owned()
    };
    let asset = select_asset_for_platform(&selected.assets, os, arch, linux_pkg_hint);
    let download_url = asset
        .map(|a| a.browser_download_url.clone())
        .unwrap_or_else(|| release_url.clone());
    let asset_name = asset.map(|a| a.name.clone()).unwrap_or_default();
    let published_at = format_date_short(
        selected
            .published_at
            .as_deref()
            .or(selected.created_at.as_deref()),
    );
    let release_notes = selected.body.as_deref().unwrap_or("").trim().to_owned();

    let (latest_version, update_available) = match channel {
        UpdateChannel::Stable => {
            let remote_ver = parse_semver(&selected.tag_name);
            let local_ver = parse_semver(current_version);
            let display = if !selected.tag_name.trim().is_empty() {
                selected.tag_name.trim().to_owned()
            } else {
                selected
                    .name
                    .as_deref()
                    .unwrap_or("Stable")
                    .trim()
                    .to_owned()
            };
            let is_newer = match (remote_ver, local_ver) {
                (Some(r), Some(l)) => {
                    r > l || (running_channel.eq_ignore_ascii_case("nightly") && r >= l)
                }
                _ => false,
            };
            (display, is_newer)
        }
        UpdateChannel::Nightly => {
            let remote_sha = extract_nightly_sha(selected);
            let display = selected
                .body
                .as_deref()
                .and_then(extract_nightly_version_token)
                .map(|tok| {
                    if tok.starts_with('v') || tok.starts_with('V') {
                        tok
                    } else {
                        format!("v{tok}")
                    }
                })
                .or_else(|| {
                    remote_sha
                        .as_deref()
                        .map(|s| format!("nightly ({})", &s[..s.len().min(7)]))
                })
                .unwrap_or_else(|| {
                    selected
                        .name
                        .as_deref()
                        .unwrap_or("Nightly")
                        .trim()
                        .to_owned()
                });

            let cur_sha_clean = current_sha.trim().to_ascii_lowercase();
            let is_newer = if !running_channel.eq_ignore_ascii_case("nightly") {
                true
            } else if let Some(ref rsha) = remote_sha
                && cur_sha_clean.len() >= 7
            {
                let short_cur = &cur_sha_clean[..7];
                let short_rem = &rsha[..rsha.len().min(7)];
                short_cur != short_rem
            } else {
                false
            };
            (display, is_newer)
        }
    };

    Ok(UpdateCheckResult {
        channel: channel.as_str().to_owned(),
        update_available,
        latest_version,
        tag_name: selected.tag_name.clone(),
        published_at,
        release_notes,
        release_url,
        download_url,
        asset_name,
    })
}

pub async fn check_for_updates(
    http: &reqwest::Client,
    channel: UpdateChannel,
) -> Result<UpdateCheckResult, String> {
    let ua = format!("AMuseic/{} (Desktop Updater)", current_app_version());
    let resp = http
        .get(releases_api_url())
        .header("User-Agent", ua)
        .header("Accept", "application/vnd.github+json")
        .send()
        .await
        .map_err(|e| format!("Network error: {e}"))?;

    let status = resp.status();
    if status == reqwest::StatusCode::FORBIDDEN {
        return Err("GitHub API rate limit reached. Try again later.".to_owned());
    }
    if !status.is_success() {
        return Err(format!("GitHub returned HTTP {}", status.as_u16()));
    }

    let releases: Vec<GitHubRelease> = resp
        .json()
        .await
        .map_err(|e| format!("Failed to parse GitHub releases: {e}"))?;

    evaluate_releases(
        &releases,
        channel,
        current_app_version(),
        current_git_sha(),
        current_build_channel(),
        std::env::consts::OS,
        std::env::consts::ARCH,
        detect_linux_pkg_hint(),
    )
}

fn unix_timestamp_secs() -> u64 {
    std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_secs())
        .unwrap_or(0)
}

#[cfg(any(target_os = "macos", target_os = "windows", target_os = "linux"))]
fn probe_dir_writable(dir: &Path, pid: u32, ts: u64, hint: &str) -> Result<(), String> {
    let probe = dir.join(format!(".amuseic-update-probe-{pid}-{ts}"));
    std::fs::write(&probe, b"probe")
        .map_err(|e| format!("Cannot write to {} ({e}). {hint}", dir.display()))?;
    let _ = std::fs::remove_file(&probe);
    Ok(())
}

async fn download_to_file<F>(
    http: &reqwest::Client,
    url: &str,
    dest: &Path,
    on_progress: &F,
) -> Result<(), String>
where
    F: Fn(InstallProgress),
{
    on_progress(InstallProgress::Downloading {
        downloaded: 0,
        total: None,
    });

    let ua = format!("AMuseic/{} (Desktop Updater)", current_app_version());
    let mut resp = http
        .get(url)
        .header("User-Agent", ua)
        .send()
        .await
        .map_err(|e| format!("Failed to download update: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!(
            "Update download failed with HTTP {}",
            resp.status().as_u16()
        ));
    }

    let total = resp.content_length();
    let mut file = std::fs::File::create(dest)
        .map_err(|e| format!("Failed to create temporary update file: {e}"))?;
    let mut downloaded: u64 = 0;
    let mut last_reported: u64 = 0;

    use std::io::Write as _;
    while let Some(chunk) = resp
        .chunk()
        .await
        .map_err(|e| format!("Download interrupted: {e}"))?
    {
        file.write_all(&chunk)
            .map_err(|e| format!("Failed to write update file: {e}"))?;
        downloaded = downloaded.saturating_add(chunk.len() as u64);
        if downloaded.saturating_sub(last_reported) >= 262_144 || total == Some(downloaded) {
            last_reported = downloaded;
            on_progress(InstallProgress::Downloading { downloaded, total });
        }
    }
    file.flush()
        .map_err(|e| format!("Failed to flush update file: {e}"))?;
    Ok(())
}

pub async fn install_update<F>(
    http: &reqwest::Client,
    download_url: &str,
    on_progress: F,
) -> Result<InstallOutcome, String>
where
    F: Fn(InstallProgress) + Send + Sync + 'static,
{
    let target = detect_install_target()
        .ok_or_else(|| "Auto-update is only available in packaged AMuseic builds.".to_owned())?;
    let trimmed_url = download_url.trim();
    if !trimmed_url.starts_with("https://") {
        return Err("Refusing to download update from a non-HTTPS URL.".to_owned());
    }
    if !target.supports_asset_url(trimmed_url) {
        return Err("Downloaded asset format does not match the current installation.".to_owned());
    }

    match target {
        #[cfg(target_os = "macos")]
        InstallTarget::MacosAppBundle(target_app) => {
            install_macos_app_update(http, trimmed_url, target_app, on_progress).await
        }
        #[cfg(target_os = "windows")]
        InstallTarget::WindowsPortableDir(target_dir) => {
            install_windows_portable_update(http, trimmed_url, target_dir, on_progress).await
        }
        #[cfg(target_os = "linux")]
        InstallTarget::LinuxAppImage(target_appimage) => {
            install_linux_appimage_update(http, trimmed_url, target_appimage, on_progress).await
        }
        #[cfg(target_os = "linux")]
        InstallTarget::LinuxPortableAppDir(target_appdir) => {
            install_linux_tarball_update(http, trimmed_url, target_appdir, on_progress).await
        }
        #[cfg(target_os = "linux")]
        InstallTarget::LinuxDebPackage => {
            install_linux_system_package_update(http, trimmed_url, "deb", on_progress).await
        }
        #[cfg(target_os = "linux")]
        InstallTarget::LinuxRpmPackage => {
            install_linux_system_package_update(http, trimmed_url, "rpm", on_progress).await
        }
        #[cfg(target_os = "linux")]
        InstallTarget::LinuxFlatpak => {
            install_linux_flatpak_update(http, trimmed_url, on_progress).await
        }
        #[allow(unreachable_patterns)]
        _ => Err("In-place auto-update is not supported on this platform.".to_owned()),
    }
}

#[cfg(target_os = "macos")]
async fn install_macos_app_update<F>(
    http: &reqwest::Client,
    download_url: &str,
    target_app: PathBuf,
    on_progress: F,
) -> Result<InstallOutcome, String>
where
    F: Fn(InstallProgress) + Send + Sync + 'static,
{
    let parent_dir = target_app
        .parent()
        .ok_or_else(|| "Cannot determine parent directory of AMuseic.app.".to_owned())?
        .to_path_buf();

    let pid = std::process::id();
    let ts = unix_timestamp_secs();
    probe_dir_writable(
        &parent_dir,
        pid,
        ts,
        "Move AMuseic.app to a writable folder such as /Applications or ~/Applications.",
    )?;

    let staging_dir = std::env::temp_dir().join(format!("amuseic-update-{pid}-{ts}"));
    let extract_dir = staging_dir.join("extracted");
    std::fs::create_dir_all(&extract_dir)
        .map_err(|e| format!("Failed to create staging directory: {e}"))?;
    let zip_path = staging_dir.join("update.zip");

    if let Err(err) = download_to_file(http, download_url, &zip_path, &on_progress).await {
        let _ = std::fs::remove_dir_all(&staging_dir);
        return Err(err);
    }

    on_progress(InstallProgress::Extracting);

    let zip_for_extract = zip_path.clone();
    let extract_for_task = extract_dir.clone();
    let new_app = tokio::task::spawn_blocking(move || -> Result<PathBuf, String> {
        let status = std::process::Command::new("/usr/bin/ditto")
            .args(["-x", "-k"])
            .arg(&zip_for_extract)
            .arg(&extract_for_task)
            .status()
            .map_err(|e| format!("Failed to run ditto: {e}"))?;
        if !status.success() {
            return Err(format!(
                "Failed to extract update archive (exit {:?}).",
                status.code()
            ));
        }

        let preferred = extract_for_task.join("AMuseic.app");
        let app_path = if preferred.is_dir() {
            preferred
        } else {
            let mut found = None;
            if let Ok(entries) = std::fs::read_dir(&extract_for_task) {
                for entry in entries.flatten() {
                    let p = entry.path();
                    if p.is_dir()
                        && p.extension()
                            .and_then(|e| e.to_str())
                            .is_some_and(|e| e.eq_ignore_ascii_case("app"))
                    {
                        found = Some(p);
                        break;
                    }
                }
            }
            found.ok_or_else(|| "No .app bundle found inside the downloaded archive.".to_owned())?
        };

        if !app_path.join("Contents").join("MacOS").is_dir() {
            return Err("Extracted .app bundle is missing Contents/MacOS.".to_owned());
        }

        let _ = std::process::Command::new("/usr/bin/xattr")
            .args(["-dr", "com.apple.quarantine"])
            .arg(&app_path)
            .status();

        Ok(app_path)
    })
    .await
    .map_err(|e| format!("Extraction task failed: {e}"))??;

    on_progress(InstallProgress::Installing);

    let target_name = target_app
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("AMuseic.app");
    let backup_app = parent_dir.join(format!(".{target_name}.backup-{pid}-{ts}"));
    let script_path = staging_dir.join("apply_update.sh");

    let script = format!(
        "#!/bin/sh\n\
         set -u\n\
         OLD_PID={pid}\n\
         TARGET={target}\n\
         NEW_APP={new_app}\n\
         BACKUP={backup}\n\
         STAGING={staging}\n\
         TRIES=0\n\
         while kill -0 \"$OLD_PID\" 2>/dev/null; do\n\
           TRIES=$((TRIES + 1))\n\
           if [ \"$TRIES\" -ge 150 ]; then\n\
             break\n\
           fi\n\
           sleep 0.1\n\
         done\n\
         rm -rf \"$BACKUP\"\n\
         if ! mv \"$TARGET\" \"$BACKUP\"; then\n\
           rm -rf \"$STAGING\"\n\
           exit 1\n\
         fi\n\
         if ! mv \"$NEW_APP\" \"$TARGET\"; then\n\
           mv \"$BACKUP\" \"$TARGET\" 2>/dev/null || true\n\
           rm -rf \"$STAGING\"\n\
           exit 1\n\
         fi\n\
         rm -rf \"$BACKUP\" \"$STAGING\"\n\
         /usr/bin/open -n \"$TARGET\"\n",
        target = shell_single_quote(&target_app.to_string_lossy()),
        new_app = shell_single_quote(&new_app.to_string_lossy()),
        backup = shell_single_quote(&backup_app.to_string_lossy()),
        staging = shell_single_quote(&staging_dir.to_string_lossy()),
    );

    std::fs::write(&script_path, script.as_bytes())
        .map_err(|e| format!("Failed to write installer helper script: {e}"))?;

    std::process::Command::new("/bin/sh")
        .arg(&script_path)
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .spawn()
        .map_err(|e| format!("Failed to launch update installer: {e}"))?;

    Ok(InstallOutcome::ExitAndRelaunch)
}

#[cfg(target_os = "windows")]
async fn install_windows_portable_update<F>(
    http: &reqwest::Client,
    download_url: &str,
    target_dir: PathBuf,
    on_progress: F,
) -> Result<InstallOutcome, String>
where
    F: Fn(InstallProgress) + Send + Sync + 'static,
{
    use std::os::windows::process::CommandExt as _;
    const CREATE_NO_WINDOW: u32 = 0x0800_0000;

    let pid = std::process::id();
    let ts = unix_timestamp_secs();
    probe_dir_writable(
        &target_dir,
        pid,
        ts,
        "Move the AMuseic folder to a writable location or run with appropriate permissions.",
    )?;

    let staging_dir = std::env::temp_dir().join(format!("amuseic-update-{pid}-{ts}"));
    let extract_dir = staging_dir.join("extracted");
    std::fs::create_dir_all(&extract_dir)
        .map_err(|e| format!("Failed to create staging directory: {e}"))?;
    let zip_path = staging_dir.join("update.zip");

    if let Err(err) = download_to_file(http, download_url, &zip_path, &on_progress).await {
        let _ = std::fs::remove_dir_all(&staging_dir);
        return Err(err);
    }

    on_progress(InstallProgress::Extracting);

    let zip_for_extract = zip_path.clone();
    let extract_for_task = extract_dir.clone();
    let payload_dir = tokio::task::spawn_blocking(move || -> Result<PathBuf, String> {
        let cmd = format!(
            "Expand-Archive -LiteralPath {} -DestinationPath {} -Force",
            powershell_single_quote(&zip_for_extract.to_string_lossy()),
            powershell_single_quote(&extract_for_task.to_string_lossy()),
        );
        let status = std::process::Command::new("powershell.exe")
            .args([
                "-NoProfile",
                "-NonInteractive",
                "-ExecutionPolicy",
                "Bypass",
                "-Command",
                &cmd,
            ])
            .creation_flags(CREATE_NO_WINDOW)
            .status()
            .map_err(|e| format!("Failed to run PowerShell Expand-Archive: {e}"))?;
        if !status.success() {
            return Err(format!(
                "Failed to extract Windows update archive (exit {:?}).",
                status.code()
            ));
        }

        if extract_for_task.join("AMuseic.exe").is_file() {
            return Ok(extract_for_task);
        }
        if let Ok(entries) = std::fs::read_dir(&extract_for_task) {
            for entry in entries.flatten() {
                let p = entry.path();
                if p.is_dir() && p.join("AMuseic.exe").is_file() {
                    return Ok(p);
                }
            }
        }
        Err("AMuseic.exe was not found inside the downloaded archive.".to_owned())
    })
    .await
    .map_err(|e| format!("Extraction task failed: {e}"))??;

    on_progress(InstallProgress::Installing);

    let script_path = staging_dir.join("apply_update.ps1");
    let script = format!(
        "$ErrorActionPreference = 'Stop'\n\
         $oldPid = {pid}\n\
         $srcDir = {src}\n\
         $dstDir = {dst}\n\
         $staging = {staging}\n\
         for ($i = 0; $i -lt 200; $i++) {{\n\
           if (-not (Get-Process -Id $oldPid -ErrorAction SilentlyContinue)) {{ break }}\n\
           Start-Sleep -Milliseconds 150\n\
         }}\n\
         Get-ChildItem -LiteralPath $srcDir -Force | ForEach-Object {{\n\
           Copy-Item -LiteralPath $_.FullName -Destination $dstDir -Recurse -Force\n\
         }}\n\
         Start-Process -FilePath (Join-Path $dstDir 'AMuseic.exe') -WorkingDirectory $dstDir\n\
         Start-Sleep -Milliseconds 500\n\
         Remove-Item -LiteralPath $staging -Recurse -Force -ErrorAction SilentlyContinue\n",
        src = powershell_single_quote(&payload_dir.to_string_lossy()),
        dst = powershell_single_quote(&target_dir.to_string_lossy()),
        staging = powershell_single_quote(&staging_dir.to_string_lossy()),
    );

    std::fs::write(&script_path, script.as_bytes())
        .map_err(|e| format!("Failed to write Windows update helper script: {e}"))?;

    std::process::Command::new("powershell.exe")
        .args([
            "-NoProfile",
            "-NonInteractive",
            "-WindowStyle",
            "Hidden",
            "-ExecutionPolicy",
            "Bypass",
            "-File",
        ])
        .arg(&script_path)
        .creation_flags(CREATE_NO_WINDOW)
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .spawn()
        .map_err(|e| format!("Failed to launch Windows update installer: {e}"))?;

    Ok(InstallOutcome::ExitAndRelaunch)
}

#[cfg(target_os = "linux")]
async fn install_linux_appimage_update<F>(
    http: &reqwest::Client,
    download_url: &str,
    target_appimage: PathBuf,
    on_progress: F,
) -> Result<InstallOutcome, String>
where
    F: Fn(InstallProgress) + Send + Sync + 'static,
{
    use std::os::unix::fs::PermissionsExt as _;

    let parent_dir = target_appimage
        .parent()
        .ok_or_else(|| "Cannot determine parent directory of AppImage.".to_owned())?
        .to_path_buf();

    let pid = std::process::id();
    let ts = unix_timestamp_secs();
    probe_dir_writable(
        &parent_dir,
        pid,
        ts,
        "Move the AMuseic AppImage to a writable directory.",
    )?;

    let staging_dir = std::env::temp_dir().join(format!("amuseic-update-{pid}-{ts}"));
    std::fs::create_dir_all(&staging_dir)
        .map_err(|e| format!("Failed to create staging directory: {e}"))?;
    let target_name = target_appimage
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("AMuseic.AppImage");
    let new_appimage = parent_dir.join(format!(".{target_name}.new-{pid}-{ts}"));
    let backup_appimage = parent_dir.join(format!(".{target_name}.backup-{pid}-{ts}"));

    if let Err(err) = download_to_file(http, download_url, &new_appimage, &on_progress).await {
        let _ = std::fs::remove_file(&new_appimage);
        let _ = std::fs::remove_dir_all(&staging_dir);
        return Err(err);
    }

    on_progress(InstallProgress::Extracting);

    let magic_ok = std::fs::File::open(&new_appimage)
        .and_then(|mut f| {
            use std::io::Read as _;
            let mut buf = [0u8; 4];
            f.read_exact(&mut buf)?;
            Ok(buf == [0x7f, b'E', b'L', b'F'])
        })
        .unwrap_or(false);
    if !magic_ok {
        let _ = std::fs::remove_file(&new_appimage);
        let _ = std::fs::remove_dir_all(&staging_dir);
        return Err("Downloaded AppImage is not a valid Linux ELF executable.".to_owned());
    }

    std::fs::set_permissions(&new_appimage, std::fs::Permissions::from_mode(0o755))
        .map_err(|e| format!("Failed to mark downloaded AppImage executable: {e}"))?;

    on_progress(InstallProgress::Installing);

    let script_path = staging_dir.join("apply_update.sh");
    let script = format!(
        "#!/bin/sh\n\
         set -u\n\
         OLD_PID={pid}\n\
         TARGET={target}\n\
         NEW_FILE={new_file}\n\
         BACKUP={backup}\n\
         STAGING={staging}\n\
         TRIES=0\n\
         while kill -0 \"$OLD_PID\" 2>/dev/null; do\n\
           TRIES=$((TRIES + 1))\n\
           if [ \"$TRIES\" -ge 150 ]; then\n\
             break\n\
           fi\n\
           sleep 0.1\n\
         done\n\
         rm -f \"$BACKUP\"\n\
         if ! mv \"$TARGET\" \"$BACKUP\"; then\n\
           rm -f \"$NEW_FILE\"\n\
           rm -rf \"$STAGING\"\n\
           exit 1\n\
         fi\n\
         if ! mv \"$NEW_FILE\" \"$TARGET\"; then\n\
           mv \"$BACKUP\" \"$TARGET\" 2>/dev/null || true\n\
           rm -rf \"$STAGING\"\n\
           exit 1\n\
         fi\n\
         rm -f \"$BACKUP\"\n\
         rm -rf \"$STAGING\"\n\
         \"$TARGET\" >/dev/null 2>&1 &\n",
        target = shell_single_quote(&target_appimage.to_string_lossy()),
        new_file = shell_single_quote(&new_appimage.to_string_lossy()),
        backup = shell_single_quote(&backup_appimage.to_string_lossy()),
        staging = shell_single_quote(&staging_dir.to_string_lossy()),
    );

    std::fs::write(&script_path, script.as_bytes())
        .map_err(|e| format!("Failed to write AppImage update script: {e}"))?;

    std::process::Command::new("/bin/sh")
        .arg(&script_path)
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .spawn()
        .map_err(|e| format!("Failed to launch AppImage updater: {e}"))?;

    Ok(InstallOutcome::ExitAndRelaunch)
}

#[cfg(target_os = "linux")]
async fn install_linux_tarball_update<F>(
    http: &reqwest::Client,
    download_url: &str,
    target_appdir: PathBuf,
    on_progress: F,
) -> Result<InstallOutcome, String>
where
    F: Fn(InstallProgress) + Send + Sync + 'static,
{
    let parent_dir = target_appdir
        .parent()
        .ok_or_else(|| "Cannot determine parent directory of AppDir.".to_owned())?
        .to_path_buf();

    let pid = std::process::id();
    let ts = unix_timestamp_secs();
    probe_dir_writable(
        &parent_dir,
        pid,
        ts,
        "Move the portable AMuseic folder to a writable directory.",
    )?;

    let staging_dir = std::env::temp_dir().join(format!("amuseic-update-{pid}-{ts}"));
    let extract_dir = staging_dir.join("extracted");
    std::fs::create_dir_all(&extract_dir)
        .map_err(|e| format!("Failed to create staging directory: {e}"))?;
    let archive_path = staging_dir.join("update.tar.gz");

    if let Err(err) = download_to_file(http, download_url, &archive_path, &on_progress).await {
        let _ = std::fs::remove_dir_all(&staging_dir);
        return Err(err);
    }

    on_progress(InstallProgress::Extracting);

    let archive_for_task = archive_path.clone();
    let extract_for_task = extract_dir.clone();
    let new_appdir = tokio::task::spawn_blocking(move || -> Result<PathBuf, String> {
        let status = std::process::Command::new("tar")
            .args(["-xzf"])
            .arg(&archive_for_task)
            .arg("-C")
            .arg(&extract_for_task)
            .status()
            .map_err(|e| format!("Failed to run tar: {e}"))?;
        if !status.success() {
            return Err(format!(
                "Failed to extract tarball (exit {:?}).",
                status.code()
            ));
        }

        let preferred = extract_for_task.join("Amuseic.AppDir");
        let appdir = if preferred.is_dir() {
            preferred
        } else {
            let mut found = None;
            if let Ok(entries) = std::fs::read_dir(&extract_for_task) {
                for entry in entries.flatten() {
                    let p = entry.path();
                    if p.is_dir() && p.join("AppRun").is_file() {
                        found = Some(p);
                        break;
                    }
                }
            }
            found.ok_or_else(|| "No AppDir with AppRun found inside the archive.".to_owned())?
        };
        if !appdir.join("usr").join("bin").join("AMuseic").is_file() {
            return Err("Extracted AppDir is missing usr/bin/AMuseic.".to_owned());
        }
        Ok(appdir)
    })
    .await
    .map_err(|e| format!("Extraction task failed: {e}"))??;

    on_progress(InstallProgress::Installing);

    let target_name = target_appdir
        .file_name()
        .and_then(|n| n.to_str())
        .unwrap_or("Amuseic.AppDir");
    let backup_dir = parent_dir.join(format!(".{target_name}.backup-{pid}-{ts}"));
    let script_path = staging_dir.join("apply_update.sh");

    let script = format!(
        "#!/bin/sh\n\
         set -u\n\
         OLD_PID={pid}\n\
         TARGET={target}\n\
         NEW_DIR={new_dir}\n\
         BACKUP={backup}\n\
         STAGING={staging}\n\
         TRIES=0\n\
         while kill -0 \"$OLD_PID\" 2>/dev/null; do\n\
           TRIES=$((TRIES + 1))\n\
           if [ \"$TRIES\" -ge 150 ]; then\n\
             break\n\
           fi\n\
           sleep 0.1\n\
         done\n\
         rm -rf \"$BACKUP\"\n\
         if ! mv \"$TARGET\" \"$BACKUP\"; then\n\
           rm -rf \"$STAGING\"\n\
           exit 1\n\
         fi\n\
         if ! mv \"$NEW_DIR\" \"$TARGET\"; then\n\
           mv \"$BACKUP\" \"$TARGET\" 2>/dev/null || true\n\
           rm -rf \"$STAGING\"\n\
           exit 1\n\
         fi\n\
         rm -rf \"$BACKUP\" \"$STAGING\"\n\
         \"$TARGET/AppRun\" >/dev/null 2>&1 &\n",
        target = shell_single_quote(&target_appdir.to_string_lossy()),
        new_dir = shell_single_quote(&new_appdir.to_string_lossy()),
        backup = shell_single_quote(&backup_dir.to_string_lossy()),
        staging = shell_single_quote(&staging_dir.to_string_lossy()),
    );

    std::fs::write(&script_path, script.as_bytes())
        .map_err(|e| format!("Failed to write tarball update script: {e}"))?;

    std::process::Command::new("/bin/sh")
        .arg(&script_path)
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .spawn()
        .map_err(|e| format!("Failed to launch tarball updater: {e}"))?;

    Ok(InstallOutcome::ExitAndRelaunch)
}

#[cfg(target_os = "linux")]
async fn install_linux_system_package_update<F>(
    http: &reqwest::Client,
    download_url: &str,
    pkg_kind: &str,
    on_progress: F,
) -> Result<InstallOutcome, String>
where
    F: Fn(InstallProgress) + Send + Sync + 'static,
{
    let pid = std::process::id();
    let ts = unix_timestamp_secs();
    let staging_dir = std::env::temp_dir().join(format!("amuseic-update-{pid}-{ts}"));
    std::fs::create_dir_all(&staging_dir)
        .map_err(|e| format!("Failed to create staging directory: {e}"))?;
    let pkg_path = staging_dir.join(format!("AMuseic.{pkg_kind}"));

    if let Err(err) = download_to_file(http, download_url, &pkg_path, &on_progress).await {
        let _ = std::fs::remove_dir_all(&staging_dir);
        return Err(err);
    }

    on_progress(InstallProgress::Installing);

    let install_cmd = match pkg_kind {
        "deb" => {
            "if command -v pkexec >/dev/null 2>&1 && command -v apt-get >/dev/null 2>&1; then\n\
               pkexec apt-get install -y \"$PKG\"\n\
               STATUS=$?\n\
             elif command -v pkexec >/dev/null 2>&1 && command -v dpkg >/dev/null 2>&1; then\n\
               pkexec dpkg -i \"$PKG\"\n\
               STATUS=$?\n\
             elif command -v xdg-open >/dev/null 2>&1; then\n\
               xdg-open \"$PKG\" >/dev/null 2>&1 &\n\
               exit 0\n\
             else\n\
               STATUS=1\n\
             fi"
        }
        _ => {
            "if command -v pkexec >/dev/null 2>&1 && command -v dnf >/dev/null 2>&1; then\n\
               pkexec dnf install -y \"$PKG\"\n\
               STATUS=$?\n\
             elif command -v pkexec >/dev/null 2>&1 && command -v zypper >/dev/null 2>&1; then\n\
               pkexec zypper --non-interactive install --allow-unsigned-rpm \"$PKG\"\n\
               STATUS=$?\n\
             elif command -v pkexec >/dev/null 2>&1 && command -v rpm >/dev/null 2>&1; then\n\
               pkexec rpm -Uvh \"$PKG\"\n\
               STATUS=$?\n\
             elif command -v xdg-open >/dev/null 2>&1; then\n\
               xdg-open \"$PKG\" >/dev/null 2>&1 &\n\
               exit 0\n\
             else\n\
               STATUS=1\n\
             fi"
        }
    };

    let script_path = staging_dir.join("apply_update.sh");
    let script = format!(
        "#!/bin/sh\n\
         set -u\n\
         OLD_PID={pid}\n\
         PKG={pkg}\n\
         STAGING={staging}\n\
         TRIES=0\n\
         while kill -0 \"$OLD_PID\" 2>/dev/null; do\n\
           TRIES=$((TRIES + 1))\n\
           if [ \"$TRIES\" -ge 150 ]; then\n\
             break\n\
           fi\n\
           sleep 0.1\n\
         done\n\
         STATUS=1\n\
         {install_cmd}\n\
         rm -rf \"$STAGING\"\n\
         if [ \"$STATUS\" -eq 0 ]; then\n\
           if [ -x /usr/bin/AMuseic ]; then\n\
             /usr/bin/AMuseic >/dev/null 2>&1 &\n\
           elif command -v amuseic >/dev/null 2>&1; then\n\
             amuseic >/dev/null 2>&1 &\n\
           fi\n\
         fi\n",
        pkg = shell_single_quote(&pkg_path.to_string_lossy()),
        staging = shell_single_quote(&staging_dir.to_string_lossy()),
    );

    std::fs::write(&script_path, script.as_bytes())
        .map_err(|e| format!("Failed to write package update script: {e}"))?;

    std::process::Command::new("/bin/sh")
        .arg(&script_path)
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .spawn()
        .map_err(|e| format!("Failed to launch package updater: {e}"))?;

    Ok(InstallOutcome::ExitAndRelaunch)
}

#[cfg(target_os = "linux")]
async fn install_linux_flatpak_update<F>(
    http: &reqwest::Client,
    download_url: &str,
    on_progress: F,
) -> Result<InstallOutcome, String>
where
    F: Fn(InstallProgress) + Send + Sync + 'static,
{
    let pid = std::process::id();
    let ts = unix_timestamp_secs();
    let staging_dir = std::env::temp_dir().join(format!("amuseic-update-{pid}-{ts}"));
    std::fs::create_dir_all(&staging_dir)
        .map_err(|e| format!("Failed to create staging directory: {e}"))?;
    let bundle_path = staging_dir.join("AMuseic.flatpak");

    if let Err(err) = download_to_file(http, download_url, &bundle_path, &on_progress).await {
        let _ = std::fs::remove_dir_all(&staging_dir);
        return Err(err);
    }

    on_progress(InstallProgress::Installing);

    std::process::Command::new("xdg-open")
        .arg(&bundle_path)
        .stdin(std::process::Stdio::null())
        .stdout(std::process::Stdio::null())
        .stderr(std::process::Stdio::null())
        .spawn()
        .map_err(|e| format!("Failed to open Flatpak bundle in software center: {e}"))?;

    Ok(InstallOutcome::HandedOffToInstaller)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_releases() -> Vec<GitHubRelease> {
        vec![
            GitHubRelease {
                tag_name: "nightly".into(),
                name: Some("AMuseic Nightly".into()),
                body: Some(
                    "Version 0.1.0+abcdef1, built from [abcdef1234567890abcdef1234567890abcdef12](mock://commit/abcdef1). This prerelease may be unstable.\n\n### Changes\n\n- Added updater (abcdef1)"
                        .into(),
                ),
                draft: false,
                prerelease: true,
                target_commitish: Some("abcdef1234567890abcdef1234567890abcdef12".into()),
                html_url: "mock://releases/tag/nightly".into(),
                published_at: Some("2026-12-25T12:00:00Z".into()),
                created_at: None,
                assets: vec![
                    GitHubAsset {
                        name: "AMuseic-macos-arm64.zip".into(),
                        browser_download_url: "mock://download/nightly/AMuseic-macos-arm64.zip"
                            .into(),
                    },
                    GitHubAsset {
                        name: "AMuseic-linux-x86_64.AppImage".into(),
                        browser_download_url:
                            "mock://download/nightly/AMuseic-linux-x86_64.AppImage".into(),
                    },
                    GitHubAsset {
                        name: "AMuseic-linux-x86_64.deb".into(),
                        browser_download_url: "mock://download/nightly/AMuseic-linux-x86_64.deb"
                            .into(),
                    },
                    GitHubAsset {
                        name: "AMuseic-linux-x86_64.rpm".into(),
                        browser_download_url: "mock://download/nightly/AMuseic-linux-x86_64.rpm"
                            .into(),
                    },
                    GitHubAsset {
                        name: "AMuseic-linux-x86_64.flatpak".into(),
                        browser_download_url:
                            "mock://download/nightly/AMuseic-linux-x86_64.flatpak".into(),
                    },
                    GitHubAsset {
                        name: "AMuseic-windows-x64.zip".into(),
                        browser_download_url: "mock://download/nightly/AMuseic-windows-x64.zip"
                            .into(),
                    },
                ],
            },
            GitHubRelease {
                tag_name: "v0.2.0".into(),
                name: Some("AMuseic v0.2.0".into()),
                body: Some("Stable release notes".into()),
                draft: false,
                prerelease: false,
                target_commitish: Some("main".into()),
                html_url: "mock://releases/tag/v0.2.0".into(),
                published_at: Some("2026-12-20T08:00:00Z".into()),
                created_at: None,
                assets: vec![
                    GitHubAsset {
                        name: "AMuseic-macos-arm64.zip".into(),
                        browser_download_url: "mock://download/v0.2.0/AMuseic-macos-arm64.zip"
                            .into(),
                    },
                    GitHubAsset {
                        name: "AMuseic-macos-x86_64.zip".into(),
                        browser_download_url: "mock://download/v0.2.0/AMuseic-macos-x86_64.zip"
                            .into(),
                    },
                ],
            },
            GitHubRelease {
                tag_name: "v0.3.0".into(),
                name: Some("Draft".into()),
                body: None,
                draft: true,
                prerelease: false,
                target_commitish: None,
                html_url: "mock://releases/tag/v0.3.0".into(),
                published_at: None,
                created_at: None,
                assets: vec![],
            },
        ]
    }

    #[test]
    fn stable_detects_newer_semver_and_skips_drafts() {
        let releases = sample_releases();
        let res = evaluate_releases(
            &releases,
            UpdateChannel::Stable,
            "0.1.0",
            "1111111",
            "stable",
            "macos",
            "aarch64",
            None,
        )
        .expect("stable check succeeds");
        assert!(res.update_available);
        assert_eq!(res.latest_version, "v0.2.0");
        assert_eq!(res.published_at, "2026-12-20");
        assert_eq!(res.asset_name, "AMuseic-macos-arm64.zip");
        assert_eq!(
            res.download_url,
            "mock://download/v0.2.0/AMuseic-macos-arm64.zip"
        );
    }

    #[test]
    fn stable_reports_up_to_date_on_same_version() {
        let releases = sample_releases();
        let res = evaluate_releases(
            &releases,
            UpdateChannel::Stable,
            "0.2.0",
            "1111111",
            "stable",
            "macos",
            "x86_64",
            None,
        )
        .expect("stable check succeeds");
        assert!(!res.update_available);
        assert_eq!(res.asset_name, "AMuseic-macos-x86_64.zip");
    }

    #[test]
    fn nightly_compares_commit_sha_and_picks_linux_pkg_format() {
        let releases = sample_releases();
        let same = evaluate_releases(
            &releases,
            UpdateChannel::Nightly,
            "0.1.0",
            "abcdef1234567890",
            "nightly",
            "windows",
            "x86_64",
            None,
        )
        .expect("nightly same sha");
        assert!(!same.update_available);
        assert_eq!(same.latest_version, "v0.1.0+abcdef1");
        assert_eq!(same.asset_name, "AMuseic-windows-x64.zip");

        for (hint, expected) in [
            ("flatpak", "AMuseic-linux-x86_64.flatpak"),
            ("deb", "AMuseic-linux-x86_64.deb"),
            ("rpm", "AMuseic-linux-x86_64.rpm"),
            ("appimage", "AMuseic-linux-x86_64.AppImage"),
        ] {
            let newer = evaluate_releases(
                &releases,
                UpdateChannel::Nightly,
                "0.1.0",
                "9999999abcdef",
                "nightly",
                "linux",
                "x86_64",
                Some(hint),
            )
            .expect("nightly linux check");
            assert!(newer.update_available);
            assert_eq!(newer.asset_name, expected);
        }
    }

    #[test]
    fn detects_packaged_install_targets_across_platforms() {
        assert_eq!(
            detect_macos_app_bundle_from_exe(Path::new(
                "/Applications/AMuseic.app/Contents/MacOS/AMuseic"
            )),
            Some(PathBuf::from("/Applications/AMuseic.app"))
        );
        assert_eq!(
            detect_macos_app_bundle_from_exe(Path::new(
                "/Users/test/Project/amuseic/target/debug/AMuseic"
            )),
            None
        );

        assert_eq!(
            detect_windows_portable_dir_from_exe(Path::new("/Apps/AMuseic/AMuseic.exe"), true),
            Some(PathBuf::from("/Apps/AMuseic"))
        );
        assert_eq!(
            detect_windows_portable_dir_from_exe(
                Path::new("/repo/target/release/AMuseic.exe"),
                true
            ),
            None
        );
        assert_eq!(
            detect_windows_portable_dir_from_exe(Path::new("/Apps/AMuseic/AMuseic.exe"), false),
            None
        );

        assert_eq!(
            detect_linux_portable_appdir_from_exe(
                Path::new("/home/user/Amuseic.AppDir/usr/bin/AMuseic"),
                true
            ),
            Some(PathBuf::from("/home/user/Amuseic.AppDir"))
        );
        assert_eq!(
            detect_linux_portable_appdir_from_exe(Path::new("/opt/amuseic/usr/bin/AMuseic"), true),
            None
        );

        assert_eq!(
            shell_single_quote("/Applications/My 'App'/AMuseic.app"),
            "'/Applications/My '\\''App'\\''/AMuseic.app'"
        );
        assert_eq!(
            powershell_single_quote("C:\\My 'App'\\AMuseic.exe"),
            "'C:\\My ''App''\\AMuseic.exe'"
        );
    }

    #[test]
    fn install_target_validates_matching_asset_extensions() {
        let https_prefix = ["https:", "", "releases.local"].join("/");
        let http_prefix = ["http:", "", "releases.local"].join("/");
        assert!(
            InstallTarget::MacosAppBundle(PathBuf::from("/Applications/AMuseic.app"))
                .supports_asset_url(&format!("{https_prefix}/AMuseic-macos-arm64.zip"))
        );
        assert!(
            InstallTarget::WindowsPortableDir(PathBuf::from("C:/AMuseic"))
                .supports_asset_url(&format!("{https_prefix}/AMuseic-windows-x64.zip"))
        );
        assert!(
            InstallTarget::LinuxAppImage(PathBuf::from("/home/u/AMuseic.AppImage"))
                .supports_asset_url(&format!("{https_prefix}/AMuseic-linux-x86_64.AppImage"))
        );
        assert!(
            InstallTarget::LinuxDebPackage
                .supports_asset_url(&format!("{https_prefix}/AMuseic-linux-x86_64.deb"))
        );
        assert!(
            InstallTarget::LinuxRpmPackage
                .supports_asset_url(&format!("{https_prefix}/AMuseic-linux-x86_64.rpm"))
        );
        assert!(
            InstallTarget::LinuxFlatpak
                .supports_asset_url(&format!("{https_prefix}/AMuseic-linux-x86_64.flatpak"))
        );
        assert!(
            !InstallTarget::LinuxDebPackage
                .supports_asset_url(&format!("{http_prefix}/AMuseic-linux-x86_64.deb"))
        );
    }
}
