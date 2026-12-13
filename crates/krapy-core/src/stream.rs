pub const MIN_BITRATE_MBPS: u32 = 1;
pub const MAX_BITRATE_MBPS: u32 = 50;
pub const MIN_FPS: u8 = 1;
pub const MAX_FPS: u8 = 120;
pub const MIN_MAX_SIZE: u16 = 320;
pub const MAX_MAX_SIZE: u16 = 65535;

pub fn bitrate_from_mbps(mbps: u32) -> Result<u32, String> {
    if !(MIN_BITRATE_MBPS..=MAX_BITRATE_MBPS).contains(&mbps) {
        return Err(format!(
            "--bitrate must be {MIN_BITRATE_MBPS}-{MAX_BITRATE_MBPS} Mbps"
        ));
    }
    Ok(mbps.saturating_mul(1_000_000))
}

pub fn check_fps(fps: u8) -> Result<(), String> {
    if fps < MIN_FPS || fps > MAX_FPS {
        return Err(format!("--fps must be {MIN_FPS}-{MAX_FPS}"));
    }
    Ok(())
}

pub fn check_max_size(max_size: u16) -> Result<(), String> {
    if max_size < MIN_MAX_SIZE || max_size > MAX_MAX_SIZE {
        return Err(format!(
            "--max-size must be {MIN_MAX_SIZE}-{MAX_MAX_SIZE} pixels"
        ));
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn bitrate_mbps_to_bps() {
        assert_eq!(bitrate_from_mbps(8).unwrap(), 8_000_000);
        assert!(bitrate_from_mbps(0).is_err());
        assert!(bitrate_from_mbps(99).is_err());
    }

    #[test]
    fn fps_and_max_size_bounds() {
        assert!(check_fps(0).is_err());
        assert!(check_fps(60).is_ok());
        assert!(check_fps(200).is_err());
        assert!(check_max_size(100).is_err());
        assert!(check_max_size(1280).is_ok());
    }
}
