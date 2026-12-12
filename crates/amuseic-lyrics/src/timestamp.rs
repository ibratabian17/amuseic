fn parse_int_prefix(s: &str, fallback: i64) -> i64 {
    let trimmed = s.trim();
    if trimmed.is_empty() {
        return fallback;
    }
    let bytes = trimmed.as_bytes();
    let mut i = 0;
    if bytes[0] == b'+' || bytes[0] == b'-' {
        i = 1;
    }
    let start_digits = i;
    while i < bytes.len() && bytes[i].is_ascii_digit() {
        i += 1;
    }
    if i == start_digits {
        return fallback;
    }
    trimmed[..i].parse::<i64>().unwrap_or(fallback)
}

fn parse_float_prefix(s: &str, fallback: f64) -> f64 {
    let trimmed = s.trim();
    if trimmed.is_empty() {
        return fallback;
    }
    let bytes = trimmed.as_bytes();
    let mut i = 0;
    if i < bytes.len() && (bytes[i] == b'+' || bytes[i] == b'-') {
        i += 1;
    }
    let mut has_digits = false;
    while i < bytes.len() && bytes[i].is_ascii_digit() {
        i += 1;
        has_digits = true;
    }
    if i < bytes.len() && bytes[i] == b'.' {
        i += 1;
        while i < bytes.len() && bytes[i].is_ascii_digit() {
            i += 1;
            has_digits = true;
        }
    }
    if !has_digits {
        return fallback;
    }
    if i < bytes.len() && (bytes[i] == b'e' || bytes[i] == b'E') {
        let exp_start = i;
        i += 1;
        if i < bytes.len() && (bytes[i] == b'+' || bytes[i] == b'-') {
            i += 1;
        }
        let exp_digits = i;
        while i < bytes.len() && bytes[i].is_ascii_digit() {
            i += 1;
        }
        if i == exp_digits {
            i = exp_start;
        }
    }
    trimmed[..i]
        .parse::<f64>()
        .ok()
        .filter(|v| v.is_finite())
        .unwrap_or(fallback)
}

fn has_valid_sec_number(s: &str) -> bool {
    let trimmed = s.trim();
    let bytes = trimmed.as_bytes();
    if bytes.is_empty() {
        return false;
    }
    let mut i = 0;
    if bytes[0] == b'+' || bytes[0] == b'-' {
        i = 1;
    }
    if i >= bytes.len() {
        return false;
    }
    if bytes[i].is_ascii_digit() {
        return true;
    }
    bytes[i] == b'.' && i + 1 < bytes.len() && bytes[i + 1].is_ascii_digit()
}

pub fn parse_apple_timestamp_ms(time_str: &str, default_val: i64) -> i64 {
    let raw = time_str.trim();
    if raw.is_empty() {
        return default_val;
    }

    if raw.len() > 2 && raw[raw.len() - 2..].eq_ignore_ascii_case("ms") {
        let num_part = &raw[..raw.len() - 2];
        if let Ok(ms_val) = num_part.parse::<f64>()
            && ms_val.is_finite()
        {
            return ms_val.trunc() as i64;
        }
    }

    let parts: Vec<&str> = raw.split(':').collect();
    if parts.len() >= 4 {
        return default_val;
    }

    let (hours, mins, secs_str) = match parts.len() {
        1 => (0i64, 0i64, parts[0]),
        2 => (0i64, parse_int_prefix(parts[0], 0), parts[1]),
        3 => (
            parse_int_prefix(parts[0], 0),
            parse_int_prefix(parts[1], 0),
            parts[2],
        ),
        _ => return default_val,
    };

    if parts.len() == 1 && !has_valid_sec_number(secs_str) {
        return default_val;
    }

    let secs = parse_float_prefix(secs_str, 0.0);
    let secs_ms = (secs * 1000.0).round() as i64;
    (mins * 60_000) + (hours * 3_600_000) + secs_ms
}

pub fn parse_ttml_timestamp_ms(raw: &str) -> u64 {
    let ms = parse_apple_timestamp_ms(raw, 0);
    ms.max(0) as u64
}

#[cfg(test)]
mod tests {
    use super::{parse_apple_timestamp_ms, parse_ttml_timestamp_ms};

    #[test]
    fn parses_apple_ttml_timestamps_matching_youly_plus() {
        assert_eq!(parse_ttml_timestamp_ms("12.345"), 12_345);
        assert_eq!(parse_ttml_timestamp_ms("1:05.20"), 65_200);
        assert_eq!(parse_ttml_timestamp_ms("0:12.5"), 12_500);
        assert_eq!(parse_ttml_timestamp_ms("1:02:03.400"), 3_723_400);
        assert_eq!(parse_ttml_timestamp_ms("0:30"), 30_000);
        assert_eq!(parse_ttml_timestamp_ms("45s"), 45_000);
        assert_eq!(parse_ttml_timestamp_ms("12.345s"), 12_345);
        assert_eq!(parse_ttml_timestamp_ms("00:00.000"), 0);
        assert_eq!(parse_ttml_timestamp_ms(""), 0);
        assert_eq!(parse_apple_timestamp_ms("-500ms", -1), -500);
        assert_eq!(parse_apple_timestamp_ms("250.9ms", -1), 250);
        assert_eq!(parse_apple_timestamp_ms("invalid", -1), -1);
    }
}
