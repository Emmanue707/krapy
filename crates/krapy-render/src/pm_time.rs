/// wall clock in Pacific/Port_Moresby (UTC+10, no dst)
pub fn filename_stamp() -> String {
    let secs = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .unwrap_or_default()
        .as_secs();
    let local = secs.saturating_add(10 * 3600);
    format_utc(local)
}

fn format_utc(secs: u64) -> String {
    let days = secs / 86_400;
    let tod = secs % 86_400;
    let h = tod / 3600;
    let m = (tod % 3600) / 60;
    let s = tod % 60;
    let (y, mo, d) = civil_from_days(days);
    format!("{y:04}-{mo:02}-{d:02}_{h:02}-{m:02}-{s:02}")
}

fn civil_from_days(z: u64) -> (u32, u32, u32) {
    let z = z as i64 + 719_468;
    let era = if z >= 0 { z } else { z - 146_096 } / 146_097;
    let doe = z - era * 146_097;
    let yoe = (doe - doe / 1460 + doe / 36524 - doe / 146_096) / 365;
    let y = (yoe + era * 400) as u32;
    let doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    let mp = (5 * doy + 2) / 153;
    let d = (doy - (153 * mp + 2) / 5 + 1) as u32;
    let mo = (mp + if mp < 10 { 3 } else { -9 }) as u32;
    let year = if mo <= 2 { y + 1 } else { y };
    (year, mo, d)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn epoch_day_format() {
        assert_eq!(format_utc(0), "1970-01-01_00-00-00");
    }

    #[test]
    fn pm_offset_adds_ten_hours() {
        assert_eq!(format_utc(36_000), "1970-01-01_10-00-00");
    }
}
