use crate::civil_time::unix_secs_from_utc;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ArtworkFormat {
    Webp,
    Jpeg,
    Png,
}

impl ArtworkFormat {
    pub fn ext(self) -> &'static str {
        match self {
            Self::Webp => "webp",
            Self::Jpeg => "jpg",
            Self::Png => "png",
        }
    }
}

pub const DEFAULT_ARTWORK_QUALITY: u8 = 60;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ArtworkBreakpoint {
    XLarge,
    Large,
    Medium,
    Small,
    XSmall,
}

impl ArtworkBreakpoint {
    pub fn from_viewport_width(viewport_width: u32) -> Self {
        match viewport_width {
            0..=739 => Self::XSmall,
            740..=999 => Self::Small,
            1000..=1319 => Self::Medium,
            1320..=1679 => Self::Large,
            _ => Self::XLarge,
        }
    }

    fn index(self) -> usize {
        match self {
            Self::XLarge => 0,
            Self::Large => 1,
            Self::Medium => 2,
            Self::Small => 3,
            Self::XSmall => 4,
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum ArtworkProfile {
    Standard,
    Product,
    EllipseLockup,
    EllipseAlbum,
    Hero,
    SuperHeroWide,
    SuperHeroTall,
    SuperHeroLockup,
    Brick,
    EditorialCard,
    EditorialCardCover,
    EditorialCardVideo,
    PowerSwoosh,
    PowerSwooshTall,
    TrackList,
    InfoFullscreen,
    Uber,
    CategoryBrick,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct ResolvedProfileSpec {
    pub width: u32,
    pub height: u32,
    pub crop: &'static str,
}

impl ArtworkProfile {
    fn definition(self) -> (&'static [u32], f64, &'static str) {
        const HD: f64 = 16.0 / 9.0;
        const HERO: f64 = 68.0 / 39.0;
        const THREE_QUARTERS: f64 = 3.0 / 4.0;
        const SUPER_HERO_WIDE: f64 = 22.0 / 9.0;

        match self {
            Self::Standard => (&[243, 243, 220, 190, 160], 1.0, "bb"),
            Self::Product => (&[500, 500, 300, 270], 1.0, "bb"),
            Self::EllipseLockup => (&[243, 243, 220, 190, 160], 1.0, "cc"),
            Self::EllipseAlbum => (&[243, 243, 220, 190, 160], 1.0, "ac"),
            Self::Hero => (&[530, 530, 600, 450], HERO, "sr"),
            Self::SuperHeroWide => (&[1200, 1200, 900, 600, 450], SUPER_HERO_WIDE, "sr"),
            Self::SuperHeroTall => (&[600, 600, 450], THREE_QUARTERS, "sr"),
            Self::SuperHeroLockup => (&[330, 330, 305, 295], THREE_QUARTERS, "bb"),
            Self::Brick => (&[340, 340, 290, 290], HD, "sr"),
            Self::EditorialCard => (&[530, 530, 480, 300, 300], HERO, "fa"),
            Self::EditorialCardCover => (&[60], 1.0, "cc"),
            Self::EditorialCardVideo => (&[88], HD, "mv"),
            Self::PowerSwoosh => (&[300], 1.0, "cc"),
            Self::PowerSwooshTall => (&[600, 450], THREE_QUARTERS, "sr"),
            Self::TrackList => (&[40], 1.0, "bb"),
            Self::InfoFullscreen => (&[600, 600, 450], 1.0, "bb"),
            Self::Uber => (&[1200], 4.0, "bb"),
            Self::CategoryBrick => (&[1040, 1040, 1040, 680], 3.0, "sr"),
        }
    }

    pub fn resolve(
        self,
        breakpoint: ArtworkBreakpoint,
        dpr: f32,
        max_width: Option<u32>,
    ) -> ResolvedProfileSpec {
        let (widths, aspect, crop) = self.definition();
        let idx = breakpoint.index().min(widths.len().saturating_sub(1));
        let css_w = widths[idx].max(1);
        let css_h = ((css_w as f64) * (1.0 / aspect)).round().max(1.0) as u32;

        let scale: u32 = if dpr >= 1.5 { 2 } else { 1 };
        let scaled_w = css_w.saturating_mul(scale);

        let final_w = if crop == "bf" {
            scaled_w
        } else if let Some(max_w) = max_width.filter(|&m| m > 0) {
            scaled_w.min(max_w)
        } else {
            scaled_w
        };
        let final_h = (((final_w as f64) * (css_h as f64)) / (css_w as f64))
            .round()
            .max(1.0) as u32;

        ResolvedProfileSpec {
            width: final_w,
            height: final_h,
            crop,
        }
    }
}

pub fn format_artwork_url_js(
    url: &str,
    width: u32,
    height: u32,
    crop: Option<&str>,
    quality: Option<u8>,
    format: ArtworkFormat,
    dpr: f32,
) -> String {
    let effective_quality = match (format, quality) {
        (ArtworkFormat::Webp, None) | (ArtworkFormat::Webp, Some(DEFAULT_ARTWORK_QUALITY)) => None,
        (ArtworkFormat::Webp, Some(q)) => Some(q),
        (ArtworkFormat::Jpeg, None) => Some(DEFAULT_ARTWORK_QUALITY),
        (ArtworkFormat::Jpeg, Some(q)) => Some(q),
        (ArtworkFormat::Png, q) => q,
    };
    format_artwork_url(url, width, height, crop, effective_quality, format, dpr)
}

pub fn format_artwork_for_profile(
    url: &str,
    profile: ArtworkProfile,
    viewport_width: u32,
    dpr: f32,
    max_width: Option<u32>,
    format: ArtworkFormat,
) -> String {
    let bp = ArtworkBreakpoint::from_viewport_width(viewport_width);
    let spec = profile.resolve(bp, dpr, max_width);
    format_artwork_url_js(
        url,
        spec.width,
        spec.height,
        Some(spec.crop),
        None,
        format,
        1.0,
    )
}

pub fn format_artwork_url(
    url: &str,
    width: u32,
    height: u32,
    crop: Option<&str>,
    quality: Option<u8>,
    format: ArtworkFormat,
    dpr: f32,
) -> String {
    if url.is_empty() {
        return String::new();
    }

    let scale = if dpr >= 1.5 { 2 } else { 1 };
    let w = width.max(1) * scale;
    let h = height.max(1) * scale;

    let (base, query) = match url.split_once('?') {
        Some((b, q)) => (b, Some(q)),
        None => (url, None),
    };

    let has_template = base.contains("{w}") || base.contains("{h}");

    // Signed generated covers (`/image/thumb/gen/...?signature=...`) and presigned
    // blobstore URLs (`X-Amz-Signature=...`) reject path/extension rewrites with 404/403.
    if !has_template
        && (base.contains("/image/thumb/gen/")
            || query.is_some_and(|q| q.contains("signature=") || q.contains("X-Amz-Signature=")))
    {
        return url.to_owned();
    }

    let formatted_base = if has_template {
        let mut out = base
            .replace("{w}", &w.to_string())
            .replace("{h}", &h.to_string())
            .replace("{f}", format.ext());
        if let Some(c) = crop {
            out = out.replace("{c}", c);
        } else {
            out = out.replace("{c}", "bb");
        }
        if ((!base.contains("{c}") && crop.is_some()) || !base.contains("{f}"))
            && let Some((prefix, last_seg)) = out.rsplit_once('/')
            && let Some(rewritten) = rewrite_concrete_segment(last_seg, w, h, crop, quality, format)
        {
            out = format!("{prefix}/{rewritten}");
        }
        apply_quality(&out, quality)
    } else if let Some((prefix, last_seg)) = base.rsplit_once('/') {
        if let Some(rewritten) = rewrite_concrete_segment(last_seg, w, h, crop, quality, format) {
            format!("{prefix}/{rewritten}")
        } else {
            base.to_owned()
        }
    } else {
        base.to_owned()
    };

    match query {
        Some(q) => format!("{formatted_base}?{q}"),
        None => formatted_base,
    }
}

/// Whether `url` is a cover someone uploaded, or an image on this computer, rather than one
/// from the Apple Music catalog.
pub fn is_custom_artwork(url: &str) -> bool {
    url.starts_with("file:")
        || url
            .split('/')
            .nth(2)
            .is_some_and(|host| host.ends_with(".blobstore.apple.com"))
}

/// When a presigned upload cover (`X-Amz-Date` + `X-Amz-Expires`) stops loading.
/// `None` for covers that never expire.
pub fn signed_artwork_expiry_unix(url: &str) -> Option<u64> {
    let (_, query) = url.split_once('?')?;
    let param = |name: &str| {
        query
            .split('&')
            .filter_map(|pair| pair.split_once('='))
            .find_map(|(key, value)| (key == name).then_some(value))
    };
    let date = param("X-Amz-Date")?;
    let num = |range: std::ops::Range<usize>| date.get(range)?.parse::<i64>().ok();
    let signed_at = unix_secs_from_utc(
        num(0..4)?,
        num(4..6)?,
        num(6..8)?,
        num(9..11)?,
        num(11..13)?,
        num(13..15)?,
    )?;
    Some(signed_at + param("X-Amz-Expires")?.parse::<u64>().ok()?)
}

fn rewrite_concrete_segment(
    seg: &str,
    w: u32,
    h: u32,
    crop_override: Option<&str>,
    quality: Option<u8>,
    format: ArtworkFormat,
) -> Option<String> {
    let (stem, _ext) = seg.rsplit_once('.')?;
    let x_pos = stem.find('x')?;
    let after_x = &stem[x_pos + 1..];
    let digits_end = after_x
        .find(|c: char| !c.is_ascii_digit())
        .unwrap_or(after_x.len());
    if x_pos == 0 || digits_end == 0 || !stem[..x_pos].chars().all(|c| c.is_ascii_digit()) {
        return None;
    }
    let existing_crop = &after_x[digits_end..];
    let existing_base_crop = existing_crop.split('-').next().filter(|s| !s.is_empty());
    let is_composite_crop = existing_base_crop.is_some_and(|c| c.contains('.'));
    let crop = if is_composite_crop {
        existing_base_crop.unwrap()
    } else {
        let normalized_existing = match existing_base_crop {
            Some("bf") => Some("bb"),
            other => other,
        };
        crop_override.or(normalized_existing).unwrap_or("bb")
    };
    let qual_suffix = quality.map(|q| format!("-{q}")).unwrap_or_default();
    Some(format!("{w}x{h}{crop}{qual_suffix}.{}", format.ext()))
}

fn apply_quality(url: &str, quality: Option<u8>) -> String {
    let Some((prefix, last)) = url.rsplit_once('/') else {
        return url.to_owned();
    };
    let Some((stem, ext)) = last.rsplit_once('.') else {
        return url.to_owned();
    };
    let base_stem = stem.split('-').next().unwrap_or(stem);
    match quality {
        Some(q) => format!("{prefix}/{base_stem}-{q}.{ext}"),
        None => format!("{prefix}/{base_stem}.{ext}"),
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn formats_template_urls_with_dpr_and_quality() {
        let tpl = "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/cover.jpg/{w}x{h}{c}.{f}";
        assert_eq!(
            format_artwork_url(
                tpl,
                300,
                300,
                Some("bb"),
                Some(60),
                ArtworkFormat::Webp,
                2.0
            ),
            "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/cover.jpg/600x600bb-60.webp"
        );
        assert_eq!(
            format_artwork_url(tpl, 80, 80, None, None, ArtworkFormat::Jpeg, 1.0),
            "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/cover.jpg/80x80bb.jpg"
        );
    }

    #[test]
    fn formats_js_parity_webp_and_jpeg_quality() {
        let tpl = "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/cover.jpg/{w}x{h}{c}.{f}";
        assert_eq!(
            format_artwork_url_js(tpl, 243, 243, Some("bb"), None, ArtworkFormat::Webp, 2.0),
            "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/cover.jpg/486x486bb.webp"
        );
        assert_eq!(
            format_artwork_url_js(
                tpl,
                243,
                243,
                Some("bb"),
                Some(60),
                ArtworkFormat::Webp,
                2.0
            ),
            "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/cover.jpg/486x486bb.webp"
        );
        assert_eq!(
            format_artwork_url_js(tpl, 243, 243, Some("bb"), None, ArtworkFormat::Jpeg, 2.0),
            "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/cover.jpg/486x486bb-60.jpg"
        );
    }

    #[test]
    fn resolves_js_profiles_and_clamps_max_width() {
        let tpl = "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/cover.jpg/{w}x{h}{c}.{f}";
        assert_eq!(
            format_artwork_for_profile(
                tpl,
                ArtworkProfile::Standard,
                1440,
                2.0,
                Some(3000),
                ArtworkFormat::Webp,
            ),
            "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/cover.jpg/486x486bb.webp"
        );
        assert_eq!(
            format_artwork_for_profile(
                tpl,
                ArtworkProfile::Standard,
                1440,
                2.0,
                Some(300),
                ArtworkFormat::Webp,
            ),
            "https://is1-ssl.mzstatic.com/image/thumb/Music126/v4/cover.jpg/300x300bb.webp"
        );
    }

    #[test]
    fn reads_expiry_of_signed_upload_covers_only() {
        let signed = "https://store-033.blobstore.apple.com/a/image?X-Amz-Date=20261222T111401Z&X-Amz-Expires=86400&X-Amz-Signature=x";
        assert_eq!(signed_artwork_expiry_unix(signed), Some(1_798_024_441));
        assert_eq!(
            signed_artwork_expiry_unix("https://is1-ssl.mzstatic.com/image/thumb/a/632x632bb.webp"),
            None
        );
        assert_eq!(signed_artwork_expiry_unix(""), None);
    }

    #[test]
    fn rewrites_concrete_mzstatic_urls_and_preserves_query() {
        let concrete = "https://is1-ssl.mzstatic.com/image/thumb/Features126/mzl.jpg/632x632bb.webp?imgLeft=a&imgRight=b";
        assert_eq!(
            format_artwork_url(
                concrete,
                200,
                200,
                Some("cc"),
                None,
                ArtworkFormat::Webp,
                1.0
            ),
            "https://is1-ssl.mzstatic.com/image/thumb/Features126/mzl.jpg/200x200cc.webp?imgLeft=a&imgRight=b"
        );
    }

    #[test]
    fn preserves_signed_generated_artwork_urls() {
        let gen_url = "https://is1-ssl.mzstatic.com/image/thumb/gen/1200x1200AM.PDCXS11.jpg?c1=EEEEEE&signature=deadbeef&vkey=1";
        let out = format_artwork_url(
            gen_url,
            220,
            220,
            Some("bb"),
            None,
            ArtworkFormat::Jpeg,
            2.0,
        );
        assert_eq!(out, gen_url);
    }

    #[test]
    fn preserves_composite_editorial_crop_codes() {
        let concrete = "https://is1-ssl.mzstatic.com/image/thumb/Features126/mzl.jpg/632x632AM.RSMA04.webp?imgLeft=a&imgRight=b";
        assert_eq!(
            format_artwork_url(
                concrete,
                200,
                200,
                Some("cc"),
                None,
                ArtworkFormat::Webp,
                1.0
            ),
            "https://is1-ssl.mzstatic.com/image/thumb/Features126/mzl.jpg/200x200AM.RSMA04.webp?imgLeft=a&imgRight=b"
        );
    }
}
