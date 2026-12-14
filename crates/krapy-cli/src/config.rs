use std::fs;
use std::path::PathBuf;

use anyhow::{Context, Result};
use krapy_core::device::Store;
use serde::Deserialize;

use crate::args::{DecoderArg, PresetArg, StreamArgs};

#[derive(Debug, Default, Deserialize)]
#[serde(default)]
pub struct FileConfig {
    pub port: Option<u16>,
    pub preset: Option<String>,
    pub decoder: Option<String>,
    pub max_size: Option<u16>,
    pub bitrate: Option<u32>,
    pub fps: Option<u8>,
    pub stats: Option<bool>,
    pub no_window: Option<bool>,
    pub no_audio: Option<bool>,
    pub window_title: Option<String>,
    pub borderless: Option<bool>,
    pub always_on_top: Option<bool>,
    pub max_fps_display: Option<u32>,
    pub screenshot_dir: Option<String>,
}

pub fn path() -> Result<PathBuf> {
    Ok(Store::config_dir()?.join("config.toml"))
}

pub fn load() -> Result<FileConfig> {
    let p = path()?;
    if !p.exists() {
        return Ok(FileConfig::default());
    }
    let raw = fs::read_to_string(&p).with_context(|| format!("read {}", p.display()))?;
    toml::from_str(&raw).context("parse config.toml")
}

pub fn apply_stream(args: &mut StreamArgs, file: &FileConfig) {
    if args.port == 27183
        && let Some(p) = file.port
    {
        args.port = p;
    }
    if args.preset.is_none() {
        args.preset = file
            .preset
            .as_deref()
            .and_then(parse_preset)
            .or(Some(PresetArg::Balanced));
    }
    if args.decoder.is_none() {
        args.decoder = file.decoder.as_deref().and_then(parse_decoder);
    }
    if args.max_size.is_none() {
        args.max_size = file.max_size;
    }
    if args.bitrate.is_none() {
        args.bitrate = file.bitrate;
    }
    if args.fps.is_none() {
        args.fps = file.fps;
    }
    if !args.stats {
        args.stats = file.stats.unwrap_or(false);
    }
    if !args.no_window {
        args.no_window = file.no_window.unwrap_or(false);
    }
    if !args.no_audio {
        args.no_audio = file.no_audio.unwrap_or(false);
    }
    apply_window_fields(args, file);
}

fn apply_window_fields(args: &mut StreamArgs, file: &FileConfig) {
    if args.window_title.is_none() {
        args.window_title.clone_from(&file.window_title);
    }
    if !args.borderless {
        args.borderless = file.borderless.unwrap_or(false);
    }
    if !args.always_on_top {
        args.always_on_top = file.always_on_top.unwrap_or(false);
    }
    if args.max_fps_display.is_none() {
        args.max_fps_display = file.max_fps_display;
    }
    if args.screenshot_dir.is_none() {
        args.screenshot_dir = file.screenshot_dir.as_deref().map(PathBuf::from);
    }
}

fn parse_preset(s: &str) -> Option<PresetArg> {
    match s.to_ascii_lowercase().as_str() {
        "high-quality" | "high_quality" | "sharp" => Some(PresetArg::HighQuality),
        "balanced" => Some(PresetArg::Balanced),
        "low-latency" | "low_latency" | "smooth" => Some(PresetArg::LowLatency),
        "hotspot" => Some(PresetArg::Hotspot),
        _ => None,
    }
}

fn parse_decoder(s: &str) -> Option<DecoderArg> {
    match s.to_ascii_lowercase().as_str() {
        "ffmpeg" => Some(DecoderArg::Ffmpeg),
        "openh264" => Some(DecoderArg::Openh264),
        _ => None,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parse_preset_names() {
        assert!(matches!(
            parse_preset("high-quality"),
            Some(PresetArg::HighQuality)
        ));
        assert!(matches!(
            parse_preset("smooth"),
            Some(PresetArg::LowLatency)
        ));
        assert!(parse_preset("nope").is_none());
    }

    #[test]
    fn empty_config_default() {
        let c: FileConfig = toml::from_str("").unwrap();
        assert!(c.preset.is_none());
    }
}
