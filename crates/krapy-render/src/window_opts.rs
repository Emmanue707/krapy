use std::path::PathBuf;

use krapy_core::window_geom::WindowGeom;

#[derive(Clone, Debug, Default)]
pub struct WindowOpts {
    pub title_override: Option<String>,
    pub borderless: bool,
    pub always_on_top: bool,
    pub max_fps_display: u32,
    pub screenshot_dir: Option<PathBuf>,
    pub device_id: Option<String>,
    pub initial_geom: WindowGeom,
}

impl WindowOpts {
    pub fn max_fps_display(&self) -> Option<std::time::Duration> {
        if self.max_fps_display == 0 {
            None
        } else {
            Some(std::time::Duration::from_secs_f64(
                1.0 / self.max_fps_display as f64,
            ))
        }
    }
}
