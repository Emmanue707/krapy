use std::process;
use std::time::Duration;

use anyhow::Result;
use serde::Serialize;

use krapy_core::device::{Identity, Store};
use krapy_transport::{adb, browse};

use crate::net;

#[derive(Copy, Clone, Eq, PartialEq)]
enum LinuxDistro {
    Fedora,
    Ubuntu,
    Other,
}

#[derive(Debug, Serialize)]
struct CheckLine {
    id: &'static str,
    status: &'static str,
    detail: String,
}

fn linux_distro() -> LinuxDistro {
    let Ok(raw) = std::fs::read_to_string("/etc/os-release") else {
        return LinuxDistro::Other;
    };
    let id = raw.lines().find_map(|l| {
        l.strip_prefix("ID=")
            .map(|v| v.trim_matches('"').to_ascii_lowercase())
    });
    match id.as_deref() {
        Some("fedora") => LinuxDistro::Fedora,
        Some("ubuntu") => LinuxDistro::Ubuntu,
        _ => LinuxDistro::Other,
    }
}

fn linux_firewall_allow(port: u16) -> String {
    match linux_distro() {
        LinuxDistro::Fedora => format!(
            "sudo firewall-cmd --add-port={port}/tcp --add-port={port}/udp (add --permanent and firewall-cmd --reload to keep)"
        ),
        LinuxDistro::Ubuntu => format!("sudo ufw allow {port}/tcp && sudo ufw allow {port}/udp"),
        LinuxDistro::Other => format!(
            "sudo firewall-cmd --add-port={port}/tcp --add-port={port}/udp (Fedora) or sudo ufw allow {port} (Ubuntu)"
        ),
    }
}

pub(crate) fn firewall_hint(port: u16) -> String {
    if cfg!(target_os = "linux") {
        format!(
            "if sessions fail to connect: {}",
            linux_firewall_allow(port)
        )
    } else if cfg!(target_os = "macos") {
        "if sessions fail to connect: allow krapy in System Settings → Network → Firewall"
            .to_string()
    } else if cfg!(target_os = "windows") {
        format!(
            "if sessions fail to connect: netsh advfirewall firewall add rule name=krapy dir=in action=allow protocol=TCP localport={port} && netsh advfirewall firewall add rule name=krapy-udp dir=in action=allow protocol=UDP localport={port}"
        )
    } else {
        format!("if sessions fail to connect: allow UDP/TCP port {port} in the local firewall")
    }
}

pub(crate) fn pair_still_waiting_hint(port: u16) -> String {
    let allow = if cfg!(target_os = "linux") {
        linux_firewall_allow(port)
    } else if cfg!(target_os = "windows") {
        format!(
            "netsh advfirewall firewall add rule name=krapy dir=in action=allow protocol=TCP localport={port} and the same for UDP"
        )
    } else if cfg!(target_os = "macos") {
        "allow krapy in System Settings → Network → Firewall".to_string()
    } else {
        format!("allow TCP/UDP port {port} in the local firewall")
    };
    format!(
        "Still waiting — is the phone on the same Wi-Fi?\nIf it can't reach this PC, open the port in your firewall:\n  {allow}"
    )
}

pub fn run(port: u16, json: bool) -> Result<()> {
    let mut lines = Vec::new();
    let mut failed = false;

    match net::config_dir_writable() {
        Ok(()) => lines.push(CheckLine {
            id: "config_dir",
            status: "pass",
            detail: "config dir writable".into(),
        }),
        Err(e) => {
            failed = true;
            lines.push(CheckLine {
                id: "config_dir",
                status: "fail",
                detail: e.to_string(),
            });
        }
    }

    match Store::config_dir().and_then(|dir| Identity::load(&dir)) {
        Ok(id) => lines.push(CheckLine {
            id: "identity",
            status: "pass",
            detail: format!("identity present ({})", id.id()),
        }),
        Err(e) => {
            failed = true;
            lines.push(CheckLine {
                id: "identity",
                status: "fail",
                detail: e.to_string(),
            });
        }
    }

    match net::port_free_udp_tcp(port) {
        Ok(()) => {
            lines.push(CheckLine {
                id: "port_bind",
                status: "pass",
                detail: format!("port {port} bindable (udp+tcp)"),
            });
            lines.push(CheckLine {
                id: "firewall",
                status: "info",
                detail: firewall_hint(port),
            });
        }
        Err(e) => {
            failed = true;
            lines.push(CheckLine {
                id: "port_bind",
                status: "fail",
                detail: format!("port {port} not bindable: {e}"),
            });
        }
    }

    let decoders = krapy_decode::available();
    if decoders.is_empty() {
        failed = true;
        lines.push(CheckLine {
            id: "decoders",
            status: "fail",
            detail: "rebuild with ffmpeg or openh264 feature".into(),
        });
    } else {
        lines.push(CheckLine {
            id: "decoders",
            status: "pass",
            detail: decoders.join(", "),
        });
    }

    match browse(Duration::from_millis(200)) {
        Ok(peers) => {
            let detail = if peers.is_empty() {
                "mDNS multicast ok (no krapy peers seen yet)".into()
            } else {
                format!("mDNS ok ({} peer(s) on lan)", peers.len())
            };
            lines.push(CheckLine {
                id: "mdns",
                status: "pass",
                detail,
            });
        }
        Err(e) => {
            failed = true;
            lines.push(CheckLine {
                id: "mdns",
                status: "fail",
                detail: e.to_string(),
            });
        }
    }

    if adb::on_path() {
        match adb::version() {
            Ok(v) => lines.push(CheckLine {
                id: "adb",
                status: "pass",
                detail: v,
            }),
            Err(e) => lines.push(CheckLine {
                id: "adb",
                status: "warn",
                detail: e.to_string(),
            }),
        }
    } else {
        failed = true;
        lines.push(CheckLine {
            id: "adb",
            status: "fail",
            detail: "install Android platform-tools".into(),
        });
    }

    match net::primary_lan_ipv4() {
        Ok(ip) => lines.push(CheckLine {
            id: "lan_ipv4",
            status: "pass",
            detail: ip.to_string(),
        }),
        Err(e) => {
            failed = true;
            lines.push(CheckLine {
                id: "lan_ipv4",
                status: "fail",
                detail: e.to_string(),
            });
        }
    }

    match krapy_render::probe_gpu() {
        Some(desc) => lines.push(CheckLine {
            id: "gpu",
            status: "pass",
            detail: desc,
        }),
        None => lines.push(CheckLine {
            id: "gpu",
            status: "warn",
            detail: "install/update GPU drivers for windowed mirroring".into(),
        }),
    }

    if json {
        println!(
            "{}",
            serde_json::to_string(&serde_json::json!({
                "ok": !failed,
                "checks": lines,
            }))?
        );
    } else {
        for c in &lines {
            println!("{}  {} — {}", c.status, c.id, c.detail);
        }
    }

    if failed {
        process::exit(1);
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn firewall_hint_includes_port() {
        let h = firewall_hint(4242);
        assert!(h.contains("4242"));
    }

    #[test]
    fn pair_waiting_hint_includes_port() {
        let h = pair_still_waiting_hint(27183);
        assert!(h.contains("27183"));
    }

    #[test]
    fn check_status_values() {
        assert_eq!(
            CheckLine {
                id: "x",
                status: "pass",
                detail: "y".into(),
            }
            .status
            .len(),
            4
        );
    }
}
