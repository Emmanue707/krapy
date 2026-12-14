use std::path::PathBuf;

use clap::ValueEnum;
use krapy_core::Preset;

#[derive(Clone, Copy, Debug, ValueEnum)]
pub enum PresetArg {
    HighQuality,
    Balanced,
    LowLatency,
    Hotspot,
}

impl From<PresetArg> for Preset {
    fn from(p: PresetArg) -> Self {
        match p {
            PresetArg::HighQuality => Preset::HighQuality,
            PresetArg::Balanced => Preset::Balanced,
            PresetArg::LowLatency => Preset::LowLatency,
            PresetArg::Hotspot => Preset::Hotspot,
        }
    }
}

#[derive(Clone, Copy, Debug, ValueEnum)]
pub enum DecoderArg {
    Ffmpeg,
    Openh264,
}

impl DecoderArg {
    pub fn name(self) -> &'static str {
        match self {
            DecoderArg::Ffmpeg => "ffmpeg",
            DecoderArg::Openh264 => "openh264",
        }
    }
}

#[derive(clap::Args, Clone, Debug)]
pub struct StreamArgs {
    #[arg(long, default_value_t = 27183)]
    pub port: u16,
    #[arg(long, value_enum)]
    pub preset: Option<PresetArg>,
    #[arg(long, value_enum)]
    pub decoder: Option<DecoderArg>,
    #[arg(long)]
    pub max_size: Option<u16>,
    #[arg(long, value_name = "MBPS")]
    pub bitrate: Option<u32>,
    #[arg(long)]
    pub fps: Option<u8>,
    #[arg(long)]
    pub stats: bool,
    #[arg(long)]
    pub no_window: bool,
    #[arg(long)]
    pub no_audio: bool,
    #[arg(long)]
    pub show_touches: bool,
    #[arg(long)]
    pub window_title: Option<String>,
    #[arg(long)]
    pub borderless: bool,
    #[arg(long)]
    pub always_on_top: bool,
    #[arg(long, value_name = "FPS")]
    pub max_fps_display: Option<u32>,
    #[arg(long, value_name = "DIR")]
    pub screenshot_dir: Option<PathBuf>,
}
