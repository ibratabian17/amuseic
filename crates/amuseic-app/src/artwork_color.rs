use std::sync::OnceLock;
use std::time::Duration;

const SAMPLE_SIZE: u32 = 48;
const MAX_IMAGE_BYTES: usize = 8 * 1024 * 1024;
const BUCKETS_PER_CHANNEL: usize = 16;
const TOTAL_BUCKETS: usize = BUCKETS_PER_CHANNEL * BUCKETS_PER_CHANNEL * BUCKETS_PER_CHANNEL;

unsafe extern "C" {
    fn amuseic_decode_image_rgba(
        data: *const u8,
        len: usize,
        target_size: u32,
        out_rgba: *mut u8,
    ) -> i32;
}

fn artwork_http_client() -> &'static reqwest::Client {
    static CLIENT: OnceLock<reqwest::Client> = OnceLock::new();
    CLIENT.get_or_init(|| {
        reqwest::Client::builder()
            .timeout(Duration::from_secs(10))
            .build()
            .unwrap_or_else(|_| reqwest::Client::new())
    })
}

pub fn resolve_artwork_url(url: &str, size: u32) -> String {
    let s = size.to_string();
    url.trim()
        .replace("{w}", &s)
        .replace("{h}", &s)
        .replace("{f}", "jpg")
}

pub async fn extract_dominant_hex_from_url(url: &str) -> Option<String> {
    let bytes = fetch_artwork_bytes(&resolve_artwork_url(url, 128)).await?;
    tokio::task::spawn_blocking(move || extract_dominant_hex_from_bytes(&bytes))
        .await
        .ok()
        .flatten()
}

pub async fn fetch_artwork_bytes(resolved: &str) -> Option<Vec<u8>> {
    if !resolved.starts_with("http://") && !resolved.starts_with("https://") {
        return None;
    }
    let resp = artwork_http_client().get(resolved).send().await.ok()?;
    if !resp.status().is_success() {
        return None;
    }
    if resp
        .content_length()
        .is_some_and(|len| len as usize > MAX_IMAGE_BYTES)
    {
        return None;
    }
    let bytes = resp.bytes().await.ok()?;
    if bytes.is_empty() || bytes.len() > MAX_IMAGE_BYTES {
        return None;
    }
    Some(bytes.into())
}

pub fn extract_dominant_hex_from_bytes(bytes: &[u8]) -> Option<String> {
    if bytes.is_empty() {
        return None;
    }
    let mut rgba = vec![0u8; (SAMPLE_SIZE * SAMPLE_SIZE * 4) as usize];
    let ok = unsafe {
        amuseic_decode_image_rgba(bytes.as_ptr(), bytes.len(), SAMPLE_SIZE, rgba.as_mut_ptr())
    };
    if ok == 0 {
        return None;
    }
    dominant_hex_from_rgba(&rgba)
}

#[derive(Clone, Copy, Default)]
struct Bucket {
    count: u32,
    sum_r: u64,
    sum_g: u64,
    sum_b: u64,
}

pub fn dominant_hex_from_rgba(rgba: &[u8]) -> Option<String> {
    let mut buckets = vec![Bucket::default(); TOTAL_BUCKETS];
    let mut opaque_pixels = 0u32;

    for px in rgba.as_chunks::<4>().0 {
        if px[3] < 128 {
            continue;
        }
        opaque_pixels += 1;
        let idx =
            ((px[0] as usize >> 4) << 8) | ((px[1] as usize >> 4) << 4) | (px[2] as usize >> 4);
        let b = &mut buckets[idx];
        b.count += 1;
        b.sum_r += u64::from(px[0]);
        b.sum_g += u64::from(px[1]);
        b.sum_b += u64::from(px[2]);
    }

    if opaque_pixels == 0 {
        return None;
    }

    let mut best_chromatic: Option<(f64, u8, u8, u8)> = None;
    let mut best_mid_neutral: Option<(u32, u8, u8, u8)> = None;
    let mut best_any: Option<(u32, u8, u8, u8)> = None;

    for b in &buckets {
        if b.count == 0 {
            continue;
        }
        let cnt = u64::from(b.count);
        let r = (b.sum_r / cnt) as u8;
        let g = (b.sum_g / cnt) as u8;
        let bl = (b.sum_b / cnt) as u8;

        if best_any.is_none_or(|(best_c, _, _, _)| b.count > best_c) {
            best_any = Some((b.count, r, g, bl));
        }

        let rf = f64::from(r) / 255.0;
        let gf = f64::from(g) / 255.0;
        let bf = f64::from(bl) / 255.0;
        let max_c = rf.max(gf).max(bf);
        let min_c = rf.min(gf).min(bf);
        let sat = if max_c > 0.0 {
            (max_c - min_c) / max_c
        } else {
            0.0
        };
        let lum = 0.2126 * rf + 0.7152 * gf + 0.0722 * bf;

        if (0.08..=0.92).contains(&lum)
            && best_mid_neutral.is_none_or(|(best_c, _, _, _)| b.count > best_c)
        {
            best_mid_neutral = Some((b.count, r, g, bl));
        }

        if max_c < 0.08 || (max_c > 0.96 && sat < 0.12) || sat < 0.14 {
            continue;
        }

        let midtone_weight = 1.0 - (lum - 0.45).abs().min(0.45) * 0.6;
        let score = f64::from(b.count).powf(0.85) * (0.35 + sat * 1.65) * midtone_weight;
        if best_chromatic.is_none_or(|(best_s, _, _, _)| score > best_s) {
            best_chromatic = Some((score, r, g, bl));
        }
    }

    let (_, r, g, b) = best_chromatic
        .map(|(_, r, g, b)| (0u32, r, g, b))
        .or(best_mid_neutral)
        .or(best_any)?;
    Some(format!("#{r:02x}{g:02x}{b:02x}"))
}

#[cfg(test)]
mod tests {
    use super::*;

    fn fill_pixels(specs: &[([u8; 4], usize)]) -> Vec<u8> {
        let mut out = Vec::new();
        for (px, count) in specs {
            for _ in 0..*count {
                out.extend_from_slice(px);
            }
        }
        out
    }

    #[test]
    fn resolve_artwork_url_replaces_placeholders() {
        assert_eq!(
            resolve_artwork_url("/image/thumb/{w}x{h}bb.{f}", 128),
            "/image/thumb/128x128bb.jpg"
        );
        assert_eq!(
            resolve_artwork_url("/image/thumb/custom-cover.jpeg", 128),
            "/image/thumb/custom-cover.jpeg"
        );
    }

    #[test]
    fn dominant_color_prefers_chromatic_region_over_dark_and_white_borders() {
        let rgba = fill_pixels(&[
            ([10, 10, 12, 255], 600),
            ([248, 248, 248, 255], 500),
            ([72, 132, 224, 255], 900),
            ([210, 40, 40, 255], 40),
        ]);
        let hex = dominant_hex_from_rgba(&rgba).expect("expected color");
        assert_eq!(hex, "#4884e0");
    }

    #[test]
    fn dominant_color_handles_monochrome_artwork() {
        let rgba = fill_pixels(&[
            ([12, 12, 12, 255], 100),
            ([128, 128, 128, 255], 500),
            ([250, 250, 250, 255], 100),
        ]);
        assert_eq!(dominant_hex_from_rgba(&rgba).as_deref(), Some("#808080"));
    }

    #[test]
    fn dominant_color_returns_none_for_transparent_or_empty() {
        assert_eq!(dominant_hex_from_rgba(&[]), None);
        let transparent = fill_pixels(&[([100, 150, 200, 0], 100)]);
        assert_eq!(dominant_hex_from_rgba(&transparent), None);
    }
}
