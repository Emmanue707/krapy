use std::fs;
use std::path::{Path, PathBuf};

use anyhow::{Context, Result};
use krapy_decode::{Frame, yuv_to_rgb};

use crate::pm_time::filename_stamp;

pub fn save_frame_png(dir: &Path, device_slug: &str, frame: &Frame) -> Result<PathBuf> {
    fs::create_dir_all(dir).with_context(|| format!("create {}", dir.display()))?;
    let stamp = filename_stamp();
    let safe: String = device_slug
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || c == '-' || c == '_' {
                c
            } else {
                '_'
            }
        })
        .collect();
    let name = format!("krapy_{safe}_{stamp}.png");
    let path = dir.join(name);
    let w = frame.width;
    let h = frame.height;
    let mut rgba = Vec::with_capacity((w * h * 4) as usize);
    for row in 0..h {
        for col in 0..w {
            let y = frame.y[(row * w + col) as usize];
            let uv_col = col / 2;
            let uv_row = row / 2;
            let u = frame.u[(uv_row * (w / 2) + uv_col) as usize];
            let v = frame.v[(uv_row * (w / 2) + uv_col) as usize];
            let (r, g, b) = yuv_to_rgb(frame.color, y, u, v);
            rgba.push((r * 255.0).round() as u8);
            rgba.push((g * 255.0).round() as u8);
            rgba.push((b * 255.0).round() as u8);
            rgba.push(255);
        }
    }
    let file = fs::File::create(&path).context("create png")?;
    let mut enc = png::Encoder::new(file, w, h);
    enc.set_color(png::ColorType::Rgba);
    enc.set_depth(png::BitDepth::Eight);
    let mut writer = enc.write_header().context("png header")?;
    writer.write_image_data(&rgba).context("png data")?;
    Ok(path)
}

#[cfg(test)]
mod tests {
    use super::*;
    use krapy_decode::{ColorSpec, Frame};
    use tempfile::tempdir;

    #[test]
    fn writes_small_png() {
        let dir = tempdir().unwrap();
        let frame = Frame {
            width: 2,
            height: 2,
            stride_y: 2,
            stride_uv: 1,
            color: ColorSpec::DEFAULT,
            y: vec![16, 235, 81, 16],
            u: vec![128],
            v: vec![128],
        };
        let p = save_frame_png(dir.path(), "phone", &frame).unwrap();
        assert!(p.exists());
        let bytes = fs::read(p).unwrap();
        assert!(bytes.starts_with(&[137, 80, 78, 71]));
    }
}
