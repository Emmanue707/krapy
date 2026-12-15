use std::sync::Arc;
use std::sync::atomic::{AtomicBool, Ordering};
use std::thread;
use std::time::Duration;

use anyhow::{Context, Result, bail};
use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use rand::RngCore;

use krapy_core::device::{Identity, PairedDevice, Store};
use krapy_transport::adb;
use krapy_transport::{Advertiser, Listener};

use super::doctor;
use crate::mirror::{self, MirrorOpts};

fn resolve_device<'a>(store: &'a Store, device: Option<&str>) -> Result<&'a PairedDevice> {
    match device {
        Some(d) => store.find(d).with_context(|| format!("unknown device {d}")),
        None => match store.devices().len() {
            0 => bail!("no paired devices — run krapy pair first"),
            1 => Ok(&store.devices()[0]),
            n => bail!("{n} paired devices — pass device id or alias"),
        },
    }
}

struct ReverseGuard {
    serial: String,
    port: u16,
}

struct ShowTouchesGuard {
    serial: String,
    prev: Option<String>,
}

impl Drop for ShowTouchesGuard {
    fn drop(&mut self) {
        let restore = self.prev.as_deref().unwrap_or("0");
        let _ = adb::settings_put(&self.serial, "system", "show_touches", restore);
    }
}

impl Drop for ReverseGuard {
    fn drop(&mut self) {
        let _ = adb::reverse_remove(&self.serial, self.port);
    }
}

fn prepare_usb_launch(serial: &str) -> Result<()> {
    if !adb::app_installed(serial)? {
        bail!("{}", adb::missing_app_message());
    }
    adb::wake_screen(serial).context("wake phone")?;
    adb::wait_unlocked(serial)?;
    Ok(())
}

fn default_desktop_name() -> String {
    std::env::var("HOSTNAME")
        .or_else(|_| std::env::var("COMPUTERNAME"))
        .unwrap_or_else(|_| "krapy-desktop".into())
}

fn usb_pair_with_key(
    listener: Listener,
    store: Store,
    port: u16,
    name: &str,
    desktop_id: &str,
    key: [u8; 32],
    opts: MirrorOpts,
) -> Result<()> {
    let key_b64 = URL_SAFE_NO_PAD.encode(key);
    let uri = format!(
        "krapy://pair?v=1&h=127.0.0.1&p={port}&k={key_b64}&id={desktop_id}&n={}",
        urlencoding::encode(name)
    );
    println!("Waiting for your phone on 127.0.0.1:{port} ...  (Ctrl+C to quit)");

    let connected = Arc::new(AtomicBool::new(false));
    let connected_timer = Arc::clone(&connected);
    let port_timer = port;
    thread::spawn(move || {
        thread::sleep(Duration::from_secs(20));
        if !connected_timer.load(Ordering::Relaxed) {
            println!("{}", doctor::pair_still_waiting_hint(port_timer));
        }
    });

    if opts.no_window {
        mirror::headless_pair(listener, store, key, opts, connected)
    } else {
        mirror::window_pair(listener, store, key, opts, connected)
    }
}

pub fn run_usb(
    device: Option<String>,
    serial: Option<String>,
    port: u16,
    mut opts: MirrorOpts,
) -> Result<()> {
    adb::require_on_path()?;
    let serial = adb::wait_usb_device(serial.as_deref())?;
    adb::reverse(&serial, port, port).context("adb reverse")?;
    let _reverse = ReverseGuard {
        serial: serial.clone(),
        port,
    };
    let _touches = if opts.show_touches {
        let prev = adb::settings_get(&serial, "system", "show_touches")
            .ok()
            .flatten();
        adb::settings_put(&serial, "system", "show_touches", "1").context("show_touches")?;
        Some(ShowTouchesGuard {
            serial: serial.clone(),
            prev,
        })
    } else {
        None
    };

    let dir = Store::config_dir()?;
    let identity = Identity::load(&dir)?;
    let desktop_id = mirror::desktop_id_bytes(&identity.id())?;
    let listener = Listener::bind(port, desktop_id)
        .map_err(|e| crate::net::map_listener_bind_err(port, e.into()))?;
    let _adv = Advertiser::advertise(&identity.id(), port).context("mdns advertise")?;

    let store = Store::open_default()?;
    if store.devices().is_empty() {
        let name = default_desktop_name();
        let mut key = [0u8; 32];
        rand::rng().fill_bytes(&mut key);
        let key_b64 = URL_SAFE_NO_PAD.encode(key);
        let id = identity.id();
        let n = urlencoding::encode(&name);
        let uri = format!("krapy://pair?v=1&h=127.0.0.1&p={port}&k={key_b64}&id={id}&n={n}");
        prepare_usb_launch(&serial)?;
        adb::launch_app(&serial, &uri).context("launch pair uri on phone")?;
        println!("on the phone: tap Start now. If no dialog shows, tap Start in the krapy app.");
        return usb_pair_with_key(listener, store, port, &name, &id, key, opts);
    }

    let id = identity.id();
    let uri = format!("krapy://connect?id={id}&h=127.0.0.1&p={port}");
    prepare_usb_launch(&serial)?;
    adb::launch_app(&serial, &uri).context("launch connect uri on phone")?;
    println!("on the phone: tap Start now. If no dialog shows, tap Start in the krapy app.");

    let dev = resolve_device(&store, device.as_deref())?;
    let title = dev
        .alias
        .as_deref()
        .unwrap_or(dev.name.as_str())
        .to_string();
    enrich_window_opts(&mut opts, dev);

    if opts.no_window {
        mirror::headless_connect(listener, store, opts)
    } else {
        mirror::window_connect(listener, store, &title, opts)
    }
}

fn enrich_window_opts(opts: &mut MirrorOpts, dev: &PairedDevice) {
    opts.device_id = Some(dev.id.clone());
    opts.window_geom = dev.window;
    if !opts.always_on_top {
        opts.always_on_top = dev.window.always_on_top;
    }
}

pub fn run(device: Option<String>, port: u16, mut opts: MirrorOpts) -> Result<()> {
    let store = Store::open_default()?;
    let dev = resolve_device(&store, device.as_deref())?;
    let title = dev
        .alias
        .as_deref()
        .unwrap_or(dev.name.as_str())
        .to_string();
    enrich_window_opts(&mut opts, dev);

    let dir = Store::config_dir()?;
    let identity = Identity::load(&dir)?;
    let desktop_id = mirror::desktop_id_bytes(&identity.id())?;
    let listener = Listener::bind(port, desktop_id)
        .map_err(|e| crate::net::map_listener_bind_err(port, e.into()))?;
    let _adv = Advertiser::advertise(&identity.id(), port).context("mdns advertise")?;

    if opts.no_window {
        mirror::headless_connect(listener, store, opts)
    } else {
        mirror::window_connect(listener, store, &title, opts)
    }
}
