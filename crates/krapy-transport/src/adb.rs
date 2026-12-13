use std::ffi::OsStr;
use std::io::Read;
use std::process::{Command, Output, Stdio};
use std::thread;
use std::time::{Duration, Instant};

use anyhow::{Context, Result, bail};

const RUN_TIMEOUT: Duration = Duration::from_secs(15);

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Device {
    pub serial: String,
    pub state: String,
    pub model: Option<String>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct MdnsService {
    pub name: String,
    pub service_type: String,
    pub address: String,
}

pub fn on_path() -> bool {
    let paths = std::env::var_os("PATH").unwrap_or_default();
    for dir in std::env::split_paths(&paths) {
        if dir
            .join(if cfg!(windows) { "adb.exe" } else { "adb" })
            .is_file()
        {
            return true;
        }
    }
    false
}

fn run(args: impl IntoIterator<Item = impl AsRef<OsStr>>, timeout: Duration) -> Result<Output> {
    let mut child = Command::new("adb")
        .args(args)
        .stdout(Stdio::piped())
        .stderr(Stdio::piped())
        .spawn()
        .context("spawn adb")?;
    let start = Instant::now();
    loop {
        if let Some(status) = child.try_wait().context("adb wait")? {
            let mut stdout = Vec::new();
            let mut stderr = Vec::new();
            if let Some(mut out) = child.stdout.take() {
                out.read_to_end(&mut stdout).ok();
            }
            if let Some(mut err) = child.stderr.take() {
                err.read_to_end(&mut stderr).ok();
            }
            return Ok(Output {
                status,
                stdout,
                stderr,
            });
        }
        if start.elapsed() >= timeout {
            child.kill().ok();
            let _ = child.wait();
            bail!("adb timed out");
        }
        thread::sleep(Duration::from_millis(20));
    }
}

fn require_ok(out: Output, ctx: &str) -> Result<String> {
    let stdout = String::from_utf8_lossy(&out.stdout).into_owned();
    let stderr = String::from_utf8_lossy(&out.stderr).into_owned();
    if out.status.success() {
        Ok(stdout)
    } else {
        let msg = if stderr.trim().is_empty() {
            stdout.trim().to_string()
        } else {
            stderr.trim().to_string()
        };
        bail!("{ctx}: {msg}");
    }
}

pub fn version() -> Result<String> {
    let out = run(["version"], RUN_TIMEOUT)?;
    let text = require_ok(out, "adb version")?;
    Ok(text.lines().next().unwrap_or(&text).trim().to_string())
}

pub fn devices() -> Result<Vec<Device>> {
    let out = run(["devices", "-l"], RUN_TIMEOUT)?;
    let text = require_ok(out, "adb devices")?;
    Ok(parse_devices_list(&text))
}

pub fn mdns_services() -> Result<Vec<MdnsService>> {
    let out = run(["mdns", "services"], RUN_TIMEOUT)?;
    let text = require_ok(out, "adb mdns")?;
    Ok(parse_mdns_services(&text))
}

pub fn pair(host_port: &str, code: &str) -> Result<()> {
    let out = run(["pair", host_port, code], RUN_TIMEOUT)?;
    require_ok(out, "adb pair")?;
    Ok(())
}

pub fn connect(host_port: &str) -> Result<()> {
    let out = run(["connect", host_port], RUN_TIMEOUT)?;
    require_ok(out, "adb connect")?;
    Ok(())
}

pub fn reverse(serial: &str, local_port: u16, remote_port: u16) -> Result<()> {
    let local = format!("tcp:{local_port}");
    let remote = format!("tcp:{remote_port}");
    let out = run(
        ["-s", serial, "reverse", local.as_str(), remote.as_str()],
        RUN_TIMEOUT,
    )?;
    require_ok(out, "adb reverse")?;
    Ok(())
}

pub fn reverse_remove(serial: &str, port: u16) -> Result<()> {
    let spec = format!("tcp:{port}");
    let out = run(
        ["-s", serial, "reverse", "--remove", spec.as_str()],
        RUN_TIMEOUT,
    )?;
    require_ok(out, "adb reverse --remove")?;
    Ok(())
}

pub const ADB_NOT_FOUND: &str = "adb not found. Fedora: sudo dnf install android-tools  (Ubuntu/Debian: sudo apt install adb, Windows/macOS: install Android platform-tools)";

pub const USB_DEVICE_HELP: &str = "no usable adb device. steps:\n\
1) Settings > About phone > tap Build number 7 times\n\
2) Settings > Developer options > turn on USB debugging\n\
3) Plug in the phone and tap Allow on \"Allow USB debugging?\"\n\
4) Run this command again";

pub fn require_on_path() -> Result<()> {
    if on_path() {
        Ok(())
    } else {
        bail!("{ADB_NOT_FOUND}");
    }
}

pub fn wait_usb_device(preferred: Option<&str>) -> Result<String> {
    if !on_path() {
        bail!("{ADB_NOT_FOUND}");
    }
    if let Some(s) = preferred.filter(|s| !s.is_empty()) {
        let devs = devices()?;
        match devs.iter().find(|d| d.serial == *s) {
            Some(d) if d.state == "device" => return Ok(s.to_string()),
            Some(d) if d.state == "unauthorized" => bail!(
                "adb device {s} is unauthorized — accept \"Allow USB debugging?\" on the phone\n{USB_DEVICE_HELP}"
            ),
            Some(d) if d.state == "offline" => {
                bail!(
                    "adb device {s} is offline — replug the cable or revoke USB debugging authorizations and try again"
                )
            }
            Some(d) => bail!("adb device {s} is in state \"{}\"", d.state),
            None => bail!("no adb device with serial {s}"),
        }
    }
    let devs = devices()?;
    if devs.is_empty() {
        bail!("{USB_DEVICE_HELP}");
    }
    let ready: Vec<_> = devs.iter().filter(|d| d.state == "device").collect();
    if ready.len() == 1 {
        return Ok(ready[0].serial.clone());
    }
    if ready.len() > 1 {
        bail!(
            "{} adb devices in 'device' state — pass --serial",
            ready.len()
        );
    }
    if devs.iter().any(|d| d.state == "unauthorized") {
        bail!(
            "adb device unauthorized — accept \"Allow USB debugging?\" on the phone\n{USB_DEVICE_HELP}"
        );
    }
    if devs.iter().any(|d| d.state == "offline") {
        bail!("adb device offline — replug the cable or restart adb");
    }
    bail!("{USB_DEVICE_HELP}");
}

const RELEASE_URL: &str = "https://github.com/Emmanue707/krapy/releases/latest";

pub fn app_installed(serial: &str) -> Result<bool> {
    let out = run(
        ["-s", serial, "shell", "pm", "path", "com.waghitech.krapy"],
        RUN_TIMEOUT,
    )?;
    Ok(out.status.success() && !String::from_utf8_lossy(&out.stdout).trim().is_empty())
}

pub fn wake_screen(serial: &str) -> Result<()> {
    let out = run(
        ["-s", serial, "shell", "input", "keyevent", "KEYCODE_WAKEUP"],
        RUN_TIMEOUT,
    )?;
    require_ok(out, "wake screen")?;
    Ok(())
}

pub fn screen_power_state(text: &str) -> Option<&str> {
    text.lines().find_map(|line| {
        let line = line.trim();
        let rest = line.strip_prefix("mWakefulness=")?;
        Some(rest.trim())
    })
}

pub fn screen_needs_wake(power_text: &str) -> bool {
    matches!(
        screen_power_state(power_text),
        Some("Asleep") | Some("Dozing")
    )
}

fn line_flag(text: &str, key: &str) -> Option<bool> {
    for line in text.lines() {
        let line = line.trim();
        let Some(rest) = line.strip_prefix(key) else {
            if let Some(idx) = line.find(key) {
                let tail = line[idx + key.len()..].trim();
                let tail = tail.strip_prefix('=').unwrap_or(tail).trim();
                if tail.eq_ignore_ascii_case("true") || tail == "1" {
                    return Some(true);
                }
                if tail.eq_ignore_ascii_case("false") || tail == "0" {
                    return Some(false);
                }
            }
            continue;
        };
        let v = rest.trim().strip_prefix('=').unwrap_or(rest).trim();
        if v.eq_ignore_ascii_case("true") || v == "1" {
            return Some(true);
        }
        if v.eq_ignore_ascii_case("false") || v == "0" {
            return Some(false);
        }
    }
    None
}

fn keyguard_clearly_showing(window_text: &str) -> bool {
    [
        line_flag(window_text, "isKeyguardShowing"),
        line_flag(window_text, "mShowingLockscreen"),
        line_flag(window_text, "keyguard showing"),
    ]
    .into_iter()
    .any(|v| v == Some(true))
}

pub fn focus_package(window_text: &str) -> Option<String> {
    for key in ["mCurrentFocus=", "mFocusedApp="] {
        let Some(line) = window_text.lines().find(|l| l.contains(key)) else {
            continue;
        };
        let Some(rest) = line.split(key).nth(1) else {
            continue;
        };
        let pkg = rest
            .split_whitespace()
            .find(|t| t.contains('/'))
            .and_then(|t| t.split('/').next())
            .map(|s| s.trim_end_matches(['}', ')']).trim().to_string())
            .filter(|s| !s.is_empty());
        if pkg.is_some() {
            return pkg;
        }
    }
    None
}

fn focus_is_app_or_launcher(window_text: &str) -> bool {
    let Some(pkg) = focus_package(window_text) else {
        return false;
    };
    let lower = pkg.to_ascii_lowercase();
    if lower.contains("keyguard") {
        return false;
    }
    if lower == "com.android.systemui" {
        return window_text.contains("Launcher")
            || window_text.contains("launcher")
            || window_text.contains("home");
    }
    true
}

pub fn parse_screen_locked(window_text: &str, _power_text: &str) -> bool {
    if !keyguard_clearly_showing(window_text) {
        return false;
    }
    !focus_is_app_or_launcher(window_text)
}

pub fn screen_locked(serial: &str) -> Result<bool> {
    let power = run(["-s", serial, "shell", "dumpsys", "power"], RUN_TIMEOUT)?;
    let policy = run(
        ["-s", serial, "shell", "dumpsys", "window", "policy"],
        RUN_TIMEOUT,
    );
    let win = run(["-s", serial, "shell", "dumpsys", "window"], RUN_TIMEOUT)?;
    let p = String::from_utf8_lossy(&power.stdout);
    let policy_text = policy
        .as_ref()
        .ok()
        .filter(|o| o.status.success())
        .map(|o| String::from_utf8_lossy(&o.stdout).into_owned())
        .unwrap_or_default();
    let w = String::from_utf8_lossy(&win.stdout);
    let window_text = if policy_text.trim().is_empty() {
        w.into_owned()
    } else {
        format!("{policy_text}\n{w}")
    };
    if screen_needs_wake(&p) {
        let _ = wake_screen(serial);
        thread::sleep(Duration::from_millis(300));
    }
    Ok(parse_screen_locked(&window_text, &p))
}

pub const UNLOCK_HINT: &str = "if Start now does not show, unlock the phone and tap Start in krapy";

pub fn wait_unlocked(serial: &str) -> Result<()> {
    if !screen_locked(serial)? {
        return Ok(());
    }
    let deadline = Instant::now() + Duration::from_secs(20);
    println!("unlock the phone");
    while Instant::now() < deadline {
        thread::sleep(Duration::from_secs(1));
        if !screen_locked(serial)? {
            return Ok(());
        }
    }
    println!("{UNLOCK_HINT}");
    Ok(())
}

pub fn launch_app(serial: &str, uri: &str) -> Result<()> {
    // a fresh value each time so android never treats it as the same intent and
    // just brings the old task to the front without delivering it
    let nonce = std::time::SystemTime::now()
        .duration_since(std::time::UNIX_EPOCH)
        .map(|d| d.as_millis())
        .unwrap_or(0);
    let sep = if uri.contains('?') { '&' } else { '?' };
    let quoted = format!("'{}{sep}t={nonce}'", uri.replace('\'', ""));
    let uri = quoted.as_str();
    let out = run(
        [
            "-s",
            serial,
            "shell",
            "am",
            "start",
            "-n",
            "com.waghitech.krapy/.MainActivity",
            "-a",
            "android.intent.action.VIEW",
            "-d",
            uri,
            "--ez",
            "auto_start",
            "true",
            "--activity-clear-top",
            "--activity-single-top",
        ],
        RUN_TIMEOUT,
    )?;
    let stdout = String::from_utf8_lossy(&out.stdout);
    let stderr = String::from_utf8_lossy(&out.stderr);
    let combined = format!("{stdout}{stderr}");
    if combined.contains("Error:") || !out.status.success() {
        let msg = combined.trim();
        bail!("am start failed: {msg}");
    }
    // "intent has been delivered to currently running top-most instance" is fine
    if combined.contains("brought to the front") {
        bail!(
            "krapy was already open and android did not pass it the link; tap Start in the krapy app"
        );
    }
    Ok(())
}

pub fn missing_app_message() -> String {
    format!("install the krapy APK on the phone first: {RELEASE_URL}")
}

pub fn pick_serial(preferred: Option<&str>) -> Result<String> {
    if let Some(s) = preferred.filter(|s| !s.is_empty()) {
        return Ok(s.to_string());
    }
    let devs = devices()?;
    let ready: Vec<_> = devs.iter().filter(|d| d.state == "device").collect();
    match ready.len() {
        0 => bail!("no adb device in 'device' state"),
        1 => Ok(ready[0].serial.clone()),
        n => bail!("{n} adb devices — pass --adb <serial> or krapy pair --adb SERIAL"),
    }
}

fn tag_value<'a>(tokens: impl IntoIterator<Item = &'a str>, key: &str) -> Option<String> {
    tokens
        .into_iter()
        .find_map(|t| t.strip_prefix(key).map(|v| v.to_string()))
        .filter(|v| !v.is_empty())
}

pub fn parse_devices_list(text: &str) -> Vec<Device> {
    let mut out = Vec::new();
    for line in text.lines() {
        let line = line.trim();
        if line.is_empty() || line.starts_with("List of devices") {
            continue;
        }
        let mut parts = line.split_whitespace();
        let Some(serial) = parts.next() else {
            continue;
        };
        let Some(state) = parts.next() else {
            continue;
        };
        let rest: Vec<&str> = parts.collect();
        let model = tag_value(rest.iter().copied(), "model:");
        out.push(Device {
            serial: serial.to_string(),
            state: state.to_string(),
            model,
        });
    }
    out
}

pub fn parse_mdns_services(text: &str) -> Vec<MdnsService> {
    let mut out = Vec::new();
    for line in text.lines() {
        let line = line.trim();
        if line.is_empty()
            || line.starts_with("List of")
            || line.eq_ignore_ascii_case("mdns services:")
        {
            continue;
        }
        let cols: Vec<&str> = line.split_whitespace().collect();
        let address = cols
            .iter()
            .rev()
            .find(|c| c.contains(':') && !c.starts_with('_'))
            .map(|s| s.to_string());
        let Some(address) = address else {
            continue;
        };
        let (name, service_type) = match cols.len() {
            0..=1 => continue,
            2 => (cols[0].to_string(), String::new()),
            _ => {
                let name = cols[0].to_string();
                let ty = cols
                    .get(1)
                    .filter(|t| t.starts_with('_'))
                    .unwrap_or(&"")
                    .to_string();
                (name, ty)
            }
        };
        out.push(MdnsService {
            name,
            service_type,
            address,
        });
    }
    out
}

pub fn settings_get(serial: &str, namespace: &str, key: &str) -> Result<Option<String>> {
    let out = run(
        ["-s", serial, "shell", "settings", "get", namespace, key],
        RUN_TIMEOUT,
    )?;
    let text = require_ok(out, "adb settings get")?.trim().to_string();
    if text == "null" || text.is_empty() {
        Ok(None)
    } else {
        Ok(Some(text))
    }
}

pub fn settings_put(serial: &str, namespace: &str, key: &str, value: &str) -> Result<()> {
    let out = run(
        [
            "-s", serial, "shell", "settings", "put", namespace, key, value,
        ],
        RUN_TIMEOUT,
    )?;
    require_ok(out, "adb settings put")?;
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    const DEVICES_SAMPLE: &str = "List of devices attached\n\
emulator-5554          device product:sdk model:sdk_gphone device:generic transport_id:1\n\
192.168.0.50:5555      offline product:pixel model:Pixel_8 device:shiba transport_id:2\n\
ZX1G12345            unauthorized usb:2-1 model:Pixel_7\n\n";

    const MDNS_SAMPLE: &str = "List of discovered mdns services\n\
pixel-8    _adb-tls-pairing._tcp    192.168.0.12:37123\n\
pixel-8    _adb-tls-connect._tcp    192.168.0.12:37124\n";

    #[test]
    fn parse_devices_sample() {
        let devs = parse_devices_list(DEVICES_SAMPLE);
        assert_eq!(devs.len(), 3);
        assert_eq!(
            devs[0],
            Device {
                serial: "emulator-5554".into(),
                state: "device".into(),
                model: Some("sdk_gphone".into()),
            }
        );
        assert_eq!(devs[1].state, "offline");
        assert_eq!(devs[1].model.as_deref(), Some("Pixel_8"));
        assert_eq!(devs[2].state, "unauthorized");
    }

    #[test]
    fn parse_mdns_sample() {
        let svc = parse_mdns_services(MDNS_SAMPLE);
        assert_eq!(svc.len(), 2);
        assert_eq!(svc[0].address, "192.168.0.12:37123");
        assert_eq!(svc[0].service_type, "_adb-tls-pairing._tcp");
        assert_eq!(svc[1].address, "192.168.0.12:37124");
    }

    #[test]
    fn parse_devices_skips_banner() {
        assert!(parse_devices_list("List of devices attached\n").is_empty());
    }

    #[test]
    fn parse_devices_crlf() {
        let crlf = "List of devices attached\r\nemulator-5554\tdevice product:x model:y\r\n";
        let devs = parse_devices_list(crlf);
        assert_eq!(devs.len(), 1);
        assert_eq!(devs[0].serial, "emulator-5554");
        assert_eq!(devs[0].state, "device");
    }

    #[test]
    fn wait_usb_picks_lone_device() {
        let devs = parse_devices_list(
            "List of devices attached\nemulator-5554 device product:x model:y\n",
        );
        assert_eq!(devs.len(), 1);
        assert_eq!(devs[0].state, "device");
    }

    const UNLOCKED_PIXEL: &str = "WINDOW MANAGER POLICY STATE\n\
isKeyguardShowing=false\n\
mShowingLockscreen=false\n\
mCurrentFocus=Window{abc u0 com.android.chrome/com.google.android.apps.chrome.Main}\n";

    const LOCKED: &str = "WINDOW MANAGER POLICY STATE\n\
isKeyguardShowing=true\n\
mShowingLockscreen=true\n\
mCurrentFocus=Window{abc u0 com.android.systemui/com.android.systemui.keyguard.KeyguardService}\n";

    const UNLOCKED_XOS: &str = "mDreamingLockscreen=true\n\
isKeyguardShowing=false\n\
mShowingLockscreen=false\n\
mCurrentFocus=Window{abc u0 com.transsion.XOSLauncher/com.android.launcher3.Launcher}\n";

    const ASLEEP_POWER: &str = "POWER MANAGER (dumpsys power)\n\
mWakefulness=Asleep\n";

    const GARBAGE: &str = "xyzzy\nno useful fields\n";

    #[test]
    fn parse_locked_states() {
        assert!(!parse_screen_locked(UNLOCKED_PIXEL, ""));
        assert!(parse_screen_locked(LOCKED, ""));
        assert!(!parse_screen_locked(UNLOCKED_XOS, ""));
        assert!(!parse_screen_locked(GARBAGE, ""));
    }

    #[test]
    fn screen_needs_wake_only_when_asleep() {
        assert!(screen_needs_wake(ASLEEP_POWER));
        assert!(!screen_needs_wake("mWakefulness=Awake\n"));
    }

    #[test]
    fn focus_package_parses() {
        let pkg = focus_package(UNLOCKED_PIXEL).unwrap();
        assert_eq!(pkg, "com.android.chrome");
    }
}
