use anyhow::Result;
use serde::Serialize;

use krapy_core::device::Store;
use krapy_transport::adb;

#[derive(Serialize)]
struct SavedDevice<'a> {
    id: &'a str,
    alias: Option<&'a str>,
    name: &'a str,
    last_addr: Option<&'a str>,
    last_seen: Option<u64>,
}

#[derive(Serialize)]
struct AdbDevice<'a> {
    serial: &'a str,
    state: &'a str,
    model: Option<&'a str>,
}

#[derive(Serialize)]
struct AdbMdns<'a> {
    name: &'a str,
    service_type: &'a str,
    address: &'a str,
}

#[derive(Serialize)]
struct ListJson<'a> {
    saved: Vec<SavedDevice<'a>>,
    adb: Vec<AdbDevice<'a>>,
    adb_mdns: Vec<AdbMdns<'a>>,
}

pub fn run(json: bool) -> Result<()> {
    let store = Store::open_default()?;
    let devices = store.devices();
    let mut adb_devs = Vec::new();
    let mut adb_mdns = Vec::new();
    if adb::on_path() {
        if let Ok(devs) = adb::devices() {
            adb_devs = devs;
        }
        if let Ok(svc) = adb::mdns_services() {
            adb_mdns = svc;
        }
    }

    if json {
        let saved: Vec<_> = devices
            .iter()
            .map(|d| SavedDevice {
                id: &d.id,
                alias: d.alias.as_deref(),
                name: &d.name,
                last_addr: d.last_addr.as_deref(),
                last_seen: d.last_seen,
            })
            .collect();
        let adb: Vec<_> = adb_devs
            .iter()
            .map(|d| AdbDevice {
                serial: &d.serial,
                state: &d.state,
                model: d.model.as_deref(),
            })
            .collect();
        let mdns: Vec<_> = adb_mdns
            .iter()
            .map(|s| AdbMdns {
                name: &s.name,
                service_type: s.service_type.as_str(),
                address: &s.address,
            })
            .collect();
        let out = ListJson {
            saved,
            adb,
            adb_mdns: mdns,
        };
        println!("{}", serde_json::to_string(&out)?);
        return Ok(());
    }

    let mut any = false;
    if !devices.is_empty() {
        any = true;
        println!("saved devices:");
        for d in devices {
            let alias = d.alias.as_deref().unwrap_or("-");
            let addr = d.last_addr.as_deref().unwrap_or("-");
            let seen = d
                .last_seen
                .map(|s| s.to_string())
                .unwrap_or_else(|| "-".into());
            println!(
                "  {}  alias={}  name={}  last_addr={}  last_seen={}",
                d.id, alias, d.name, addr, seen
            );
        }
    }
    if !adb_devs.is_empty() {
        any = true;
        println!("adb devices:");
        for d in adb_devs {
            let model = d.model.as_deref().unwrap_or("-");
            println!("  {}  {}  model={}", d.serial, d.state, model);
        }
    }
    if !adb_mdns.is_empty() {
        any = true;
        println!("adb mdns (wireless debugging):");
        for s in adb_mdns {
            let ty = if s.service_type.is_empty() {
                "-".to_string()
            } else {
                s.service_type.clone()
            };
            println!("  {}  {}  {}", s.name, ty, s.address);
        }
    } else if !any && !adb::on_path() {
        println!("hint  install Android platform-tools and put adb on PATH");
    } else if any && !adb::on_path() {
        println!("hint  adb not on PATH — wireless adb sections hidden");
    }
    if !any {
        println!("no saved devices");
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn list_json_shape() {
        let j = ListJson {
            saved: vec![],
            adb: vec![],
            adb_mdns: vec![],
        };
        let s = serde_json::to_string(&j).unwrap();
        assert!(s.contains("\"saved\""));
    }
}
