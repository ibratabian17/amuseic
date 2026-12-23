/// Unix seconds of a UTC calendar date and time, or `None` before 1970.
pub fn unix_secs_from_utc(
    year: i64,
    month: i64,
    day: i64,
    hour: i64,
    min: i64,
    sec: i64,
) -> Option<u64> {
    let y = if month <= 2 { year - 1 } else { year };
    let era = if y >= 0 { y } else { y - 399 } / 400;
    let yoe = y - era * 400;
    let mp = if month > 2 { month - 3 } else { month + 9 };
    let doy = (153 * mp + 2) / 5 + day - 1;
    let doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    let days = era * 146097 + doe - 719468;
    u64::try_from(days * 86400 + hour * 3600 + min * 60 + sec).ok()
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn converts_known_utc_dates() {
        for ((year, month, day, hour, min, sec), expected) in [
            ((1970, 1, 1, 0, 0, 0), Some(0)),
            ((1969, 12, 31, 23, 59, 59), None),
            ((2000, 3, 1, 0, 0, 0), Some(951_868_800)),
            ((2023, 12, 31, 23, 59, 59), Some(1_704_067_199)),
            ((2024, 1, 1, 0, 0, 0), Some(1_704_067_200)),
            ((2024, 2, 29, 12, 30, 15), Some(1_709_209_815)),
            ((2024, 3, 1, 0, 0, 0), Some(1_709_251_200)),
            ((2100, 3, 1, 0, 0, 0), Some(4_107_542_400)),
        ] {
            assert_eq!(
                unix_secs_from_utc(year, month, day, hour, min, sec),
                expected,
                "{year}-{month}-{day}"
            );
        }
    }
}
