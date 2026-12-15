use std::io;
use std::net::{Ipv4Addr, TcpListener, UdpSocket};

use anyhow::{Context, Result, anyhow};

const NO_LAN: &str =
    "No Wi-Fi or LAN address found. Connect this PC to the same Wi-Fi as the phone.";

pub fn primary_lan_ipv4() -> Result<Ipv4Addr> {
    let socket = UdpSocket::bind("0.0.0.0:0").context("bind udp")?;
    socket
        .connect("1.1.1.1:80")
        .map_err(|_| anyhow!(NO_LAN))?;
    let local = socket.local_addr().map_err(|_| anyhow!(NO_LAN))?;
    match local.ip() {
        std::net::IpAddr::V4(v4) => Ok(v4),
        std::net::IpAddr::V6(_) => Err(anyhow!(NO_LAN)),
    }
}

pub fn map_listener_bind_err(port: u16, err: anyhow::Error) -> anyhow::Error {
    if is_addr_in_use(&err) {
        anyhow!("Port {port} is busy. Close the other krapy or use --port <n>.")
    } else {
        err
    }
}

fn is_addr_in_use(err: &anyhow::Error) -> bool {
    err.chain().any(|e| {
        e.downcast_ref::<io::Error>()
            .is_some_and(|io| io.kind() == io::ErrorKind::AddrInUse)
    })
}

pub fn port_free_udp_tcp(port: u16) -> Result<()> {
    let udp = UdpSocket::bind(("0.0.0.0", port)).context("bind udp port")?;
    drop(udp);
    let tcp = TcpListener::bind(("0.0.0.0", port)).context("bind tcp port")?;
    drop(tcp);
    Ok(())
}

pub fn config_dir_writable() -> Result<()> {
    let dir = krapy_core::device::Store::config_dir()?;
    std::fs::create_dir_all(&dir).context("create config dir")?;
    let probe = dir.join(".write_probe");
    std::fs::write(&probe, b"x").context("write probe file")?;
    std::fs::remove_file(probe)
        .or_else(|e| {
            if e.kind() == io::ErrorKind::NotFound {
                Ok(())
            } else {
                Err(e)
            }
        })
        .context("remove probe file")?;
    Ok(())
}
