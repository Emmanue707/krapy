use serde::{Deserialize, Serialize};

#[derive(Debug, Clone, Copy, Default, PartialEq, Eq, Serialize, Deserialize)]
pub struct WindowGeom {
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub x: Option<i32>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub y: Option<i32>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub w: Option<u32>,
    #[serde(default, skip_serializing_if = "Option::is_none")]
    pub h: Option<u32>,
    #[serde(default, skip_serializing_if = "is_false")]
    pub fullscreen: bool,
    #[serde(default, skip_serializing_if = "is_false")]
    pub always_on_top: bool,
}

fn is_false(v: &bool) -> bool {
    !*v
}

impl WindowGeom {
    pub fn is_empty(&self) -> bool {
        self.x.is_none()
            && self.y.is_none()
            && self.w.is_none()
            && self.h.is_none()
            && !self.fullscreen
            && !self.always_on_top
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn default_empty() {
        assert!(WindowGeom::default().is_empty());
    }

    #[test]
    fn fullscreen_not_empty() {
        let g = WindowGeom {
            fullscreen: true,
            ..Default::default()
        };
        assert!(!g.is_empty());
    }
}
