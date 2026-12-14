mod args;
mod cmd;
mod config;
mod mirror;
mod net;

use anyhow::Result;
use args::{DecoderArg, PresetArg, StreamArgs};
use clap::{Parser, Subcommand};
use clap_complete::Shell;
use mirror::MirrorOpts;
use tracing_subscriber::EnvFilter;

#[derive(Parser)]
#[command(
    name = "krapy",
    version,
    about = "Low-latency Android screen mirroring. Pair with a QR scan, then mirror over Wi-Fi."
)]
struct Cli {
    #[arg(short, long, action = clap::ArgAction::Count, global = true)]
    verbose: u8,
    #[command(subcommand)]
    cmd: Command,
}

#[derive(Subcommand)]
enum Command {
    List {
        #[arg(long)]
        json: bool,
    },
    Pair {
        #[command(flatten)]
        stream: StreamArgs,
        #[arg(long, default_value_t = default_desktop_name())]
        name: String,
        #[arg(long, num_args = 0..=1, default_missing_value = "", value_name = "SERIAL")]
        adb: Option<String>,
    },
    Connect {
        device: Option<String>,
        #[command(flatten)]
        stream: StreamArgs,
        #[arg(long)]
        usb: bool,
        #[arg(long)]
        serial: Option<String>,
    },
    Doctor {
        #[arg(long, default_value_t = 27183)]
        port: u16,
        #[arg(long)]
        json: bool,
    },
    Version,
    Config {
        #[command(subcommand)]
        sub: ConfigSub,
    },
    Completions {
        #[arg(value_enum)]
        shell: Shell,
    },
    Adb {
        device: Option<String>,
        #[command(flatten)]
        stream: StreamArgs,
        #[arg(long, global = true)]
        serial: Option<String>,
        #[command(subcommand)]
        cmd: Option<AdbCommand>,
    },
    Alias {
        device: String,
        name: String,
    },
    Forget {
        device: String,
    },
}

#[derive(Subcommand)]
enum ConfigSub {
    Show,
    Path,
}

#[derive(Subcommand)]
enum AdbCommand {
    Usb,
    Pair {
        #[arg(value_name = "HOST:PORT")]
        host_port: String,
        #[arg(value_name = "CODE")]
        code: String,
    },
    Connect {
        #[arg(value_name = "HOST:PORT")]
        host_port: String,
    },
}

fn default_desktop_name() -> String {
    std::env::var("HOSTNAME")
        .or_else(|_| std::env::var("COMPUTERNAME"))
        .unwrap_or_else(|_| "krapy-desktop".into())
}

fn init_tracing(verbose: u8) {
    let default = match verbose {
        0 => "info,wgpu_hal=error,wgpu_core=error,naga=error,winit=warn",
        1 => "debug,wgpu_hal=warn,wgpu_core=warn,naga=warn,winit=warn",
        _ => "trace",
    };
    let filter = EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new(default));
    tracing_subscriber::fmt().with_env_filter(filter).init();
}

fn apply_file_config(stream: &mut StreamArgs) {
    if let Ok(file) = config::load() {
        config::apply_stream(stream, &file);
    }
}

fn stream_opts(args: &StreamArgs, verbose: bool) -> MirrorOpts {
    MirrorOpts {
        preset: args.preset.unwrap_or(PresetArg::Balanced).into(),
        decoder: args.decoder.map(DecoderArg::name).map(str::to_string),
        max_size: args.max_size,
        bitrate: args.bitrate,
        fps: args.fps,
        stats: args.stats,
        no_window: args.no_window,
        verbose,
        no_audio: args.no_audio,
        show_touches: args.show_touches,
        window_title: args.window_title.clone(),
        borderless: args.borderless,
        always_on_top: args.always_on_top,
        max_fps_display: args.max_fps_display.unwrap_or(0),
        screenshot_dir: args.screenshot_dir.clone(),
        device_id: None,
        window_geom: Default::default(),
    }
}

fn validate_stream(stream: &StreamArgs) -> anyhow::Result<()> {
    stream_opts(stream, false).validate()
}

fn main() -> Result<()> {
    let cli = Cli::parse();
    init_tracing(cli.verbose);
    let verbose = cli.verbose > 0;
    krapy_decode::set_log_verbose(verbose);
    if std::env::var_os("SUDO_USER").is_some() || std::env::var("USER").as_deref() == Ok("root") {
        eprintln!("note: no need for sudo; run krapy as your normal user");
    }
    match cli.cmd {
        Command::List { json } => cmd::list::run(json),
        Command::Version => {
            cmd::version::run();
            Ok(())
        }
        Command::Config { sub } => match sub {
            ConfigSub::Show => cmd::config_cmd::run_show(),
            ConfigSub::Path => cmd::config_cmd::run_path(),
        },
        Command::Completions { shell } => cmd::completions::run(shell).map_err(anyhow::Error::from),
        Command::Pair {
            mut stream,
            name,
            adb,
        } => {
            apply_file_config(&mut stream);
            validate_stream(&stream)?;
            cmd::pair::run(stream.port, &name, stream_opts(&stream, verbose), adb)
        }
        Command::Connect {
            device,
            mut stream,
            usb,
            serial,
        } => {
            apply_file_config(&mut stream);
            validate_stream(&stream)?;
            let opts = stream_opts(&stream, verbose);
            if usb {
                cmd::connect::run_usb(device, serial, stream.port, opts)
            } else {
                cmd::connect::run(device, stream.port, opts)
            }
        }
        Command::Doctor { port, json } => cmd::doctor::run(port, json),
        Command::Adb {
            device,
            mut stream,
            serial,
            cmd,
        } => {
            if matches!(cmd, None | Some(AdbCommand::Usb)) {
                apply_file_config(&mut stream);
            }
            match cmd {
                None | Some(AdbCommand::Usb) => {
                    validate_stream(&stream)?;
                    cmd::adb::usb(device, serial, stream.port, stream_opts(&stream, verbose))
                }
                Some(AdbCommand::Pair { host_port, code }) => cmd::adb::pair(&host_port, &code),
                Some(AdbCommand::Connect { host_port }) => cmd::adb::connect(&host_port),
            }
        }
        Command::Alias { device, name } => cmd::alias::run(&device, &name),
        Command::Forget { device } => cmd::forget::run(&device),
    }
}
