// pair URI + loopback UDP path like the Android app
use std::borrow::Cow;
use std::collections::HashMap;
use std::io::{Read, Write};
use std::net::{TcpStream, UdpSocket};
use std::thread;
use std::time::{Duration, Instant};

use base64::Engine;
use base64::engine::general_purpose::URL_SAFE_NO_PAD;
use krapy_decode::open;
use krapy_transport::crypto::{Sealer, SessionKeys, pair_secret};
use krapy_transport::reassembly::{FLAG_CODEC_CONFIG, FLAG_KEYFRAME};
use krapy_transport::wire::{
    Control, Datagram, Hello, encode_control, encode_datagram_body, encode_hello, encode_tcp_frame,
};
use krapy_transport::{AcceptMode, Listener, Session};

const CHUNK: usize = 1100;
const CLIP: &[u8] = include_bytes!("data/lat720.h264");

fn pick_port() -> u16 {
    UdpSocket::bind("127.0.0.1:0")
        .unwrap()
        .local_addr()
        .unwrap()
        .port()
}

fn build_pair_uri(host: &str, port: u16, k: &[u8; 32], id: &str, name: &str) -> String {
    let key_b64 = URL_SAFE_NO_PAD.encode(k);
    let n = urlencoding::encode(name);
    format!("krapy://pair?v=1&h={host}&p={port}&k={key_b64}&id={id}&n={n}")
}

fn parse_pair_k_port(uri: &str) -> anyhow::Result<([u8; 32], u16)> {
    let q = uri
        .strip_prefix("krapy://pair?")
        .ok_or_else(|| anyhow::anyhow!("pair uri"))?;
    let mut port = None;
    let mut k = None;
    for part in q.split('&') {
        let Some((name, val)) = part.split_once('=') else {
            continue;
        };
        match name {
            "p" => port = Some(val.parse()?),
            "k" => {
                let bytes = URL_SAFE_NO_PAD.decode(val)?;
                if bytes.len() != 32 {
                    anyhow::bail!("k len");
                }
                let mut buf = [0u8; 32];
                buf.copy_from_slice(&bytes);
                k = Some(buf);
            }
            _ => {}
        }
    }
    Ok((k.ok_or_else(|| anyhow::anyhow!("k"))?, port.ok_or_else(|| anyhow::anyhow!("p"))?))
}

fn send_udp(udp: &UdpSocket, dest: &str, sealer: &mut Sealer, dg: &Datagram<'_>) {
    let body = encode_datagram_body(dg).expect("body");
    let mut header = [0u8; 9];
    header[0] = body[0];
    header[1..9].copy_from_slice(&sealer.counter().to_be_bytes());
    let wire = sealer.seal_udp(&header, &body[1..]);
    udp.send_to(&wire, dest).expect("send");
}

fn frags(data: &[u8], frame_id: u32, flags: u8, capture_us: u64) -> Vec<Datagram<'static>> {
    let count = data.len().div_ceil(CHUNK).max(1) as u16;
    (0..count)
        .map(|idx| {
            let start = idx as usize * CHUNK;
            let end = (start + CHUNK).min(data.len());
            Datagram::Video {
                frame_id,
                idx,
                count,
                flags,
                capture_us,
                data: Cow::Owned(data[start..end].to_vec()),
            }
        })
        .collect()
}

struct Phone {
    dest: String,
    udp: UdpSocket,
    useal: Sealer,
    session: Session,
}

fn pair_session() -> anyhow::Result<Phone> {
    let port = pick_port();
    let host = "127.0.0.1";
    let k = [0x55u8; 32];
    let id = "0123456789abcdef";
    let name = "desk";
    let uri = build_pair_uri(host, port, &k, id, &n);
    let (k2, p2) = parse_pair_k_port(&uri)?;
    assert_eq!(k2, k);
    assert_eq!(p2, port);

    let desktop_id = hex::decode(id).expect("id hex");
    let mut did = [0u8; 8];
    did.copy_from_slice(&desktop_id);
    let listener = Listener::bind(port, did)?;
    let (ready_tx, ready_rx) = std::sync::mpsc::channel();
    let accept_h = thread::spawn(move || {
        let _ = ready_tx.send(());
        let mut cb = |_: [u8; 8], _: [u8; 32]| {};
        listener.accept(AcceptMode::Pair {
            k,
            on_paired: &mut cb,
        })
    });
    ready_rx.recv_timeout(Duration::from_secs(5))?;

    let dest = format!("{host}:{port}");
    let mut tcp = TcpStream::connect(&dest)?;
    tcp.set_nodelay(true)?;
    let mut nonce_p = [0u8; 16];
    rand::Rng::fill(&mut rand::rng(), &mut nonce_p);
    let hello = Hello {
        phone_id: [0x66; 8],
        nonce_p,
        name: "e2e-phone".into(),
    };
    tcp.write_all(&encode_tcp_frame(
        &encode_hello(&hello).map_err(|e| anyhow::anyhow!("{e:?}"))?,
    ))?;
    let mut len = [0u8; 2];
    tcp.read_exact(&mut len)?;
    let mut body = vec![0u8; u16::from_be_bytes(len) as usize];
    tcp.read_exact(&mut body)?;
    let welcome = krapy_transport::wire::decode_welcome(&body)
        .map_err(|e| anyhow::anyhow!("{e:?}"))?;
    let keys = SessionKeys::derive(&pair_secret(&k), &nonce_p, &welcome.nonce_d);
    let start = encode_control(&Control::Start {
        width: 1280,
        height: 720,
        fps: 30,
        bitrate: 8_000_000,
        codec: 1,
    })
    .map_err(|e| anyhow::anyhow!("{e:?}"))?;
    let mut tseal = Sealer::new(&keys.tcp_p2d);
    tcp.write_all(&encode_tcp_frame(&tseal.seal_tcp(&start)))?;

    let session = accept_h.join().unwrap().map_err(|e| anyhow::anyhow!("{e:?}"))?;
    let udp = UdpSocket::bind("127.0.0.1:0")?;
    let useal = Sealer::new(&keys.udp_p2d);
    Ok(Phone {
        dest,
        udp,
        useal,
        session,
    })
}

impl Phone {
    fn send_video(&mut self, frame_id: u32, flags: u8, data: &[u8]) {
        for dg in frags(data, frame_id, flags, frame_id as u64 * 1_000) {
            send_udp(&self.udp, &self.dest, &mut self.useal, &dg);
        }
    }

    fn drain_frames(&self, expect: usize, deadline: Instant) -> HashMap<u32, (Vec<u8>, u8)> {
        let mut out = HashMap::new();
        while out.len() < expect && Instant::now() < deadline {
            let Some(cf) = self.session.frames.pop_wait(Duration::from_millis(50)) else {
                continue;
            };
            out.insert(cf.frame_id, (cf.data, cf.flags));
        }
        out
    }
}

#[test]
fn pair_udp_synthetic_keyframe_and_pframes() -> anyhow::Result<()> {
    let mut phone = pair_session()?;
    send_udp(
        &phone.udp,
        &phone.dest,
        &mut phone.useal,
        &Datagram::Keepalive,
    );

    let config = b"sps-pps-config";
    phone.send_video(1, FLAG_CODEC_CONFIG, config);

    let key_len = 300 * 1024;
    let key_data: Vec<u8> = (0..key_len).map(|i| (i % 251) as u8).collect();
    phone.send_video(2, FLAG_KEYFRAME, &key_data);

    let p_sizes = [20 * 1024, 22 * 1024, 25 * 1024, 30 * 1024, 40 * 1024];
    let mut p_data = Vec::new();
    for (i, &sz) in p_sizes.iter().enumerate() {
        let data: Vec<u8> = (0..sz).map(|b| ((b + i) % 200) as u8).collect();
        p_data.push(data.clone());
        phone.send_video(3 + i as u32, 0, &data);
    }

    let deadline = Instant::now() + Duration::from_secs(5);
    let got = phone.drain_frames(2 + p_sizes.len(), deadline);
    assert_eq!(got.len(), 2 + p_sizes.len());
    assert_eq!(got[&1].0.as_slice(), config);
    assert_eq!(got[&1].1 & FLAG_CODEC_CONFIG, FLAG_CODEC_CONFIG);
    assert_eq!(got[&2].0, key_data);
    assert_eq!(got[&2].1 & FLAG_KEYFRAME, FLAG_KEYFRAME);
    for (i, data) in p_data.iter().enumerate() {
        assert_eq!(got[&(3 + i as u32)].0, *data);
    }
    phone.session.stop();
    Ok(())
}

#[test]
fn pair_udp_lat720_decodes() -> anyhow::Result<()> {
    if krapy_decode::available().is_empty() {
        return Ok(());
    }
    let mut phone = pair_session()?;
    send_udp(
        &phone.udp,
        &phone.dest,
        &mut phone.useal,
        &Datagram::Keepalive,
    );
    for dg in frags(CLIP, 1, FLAG_KEYFRAME, 1_000_000) {
        send_udp(&phone.udp, &phone.dest, &mut phone.useal, &dg);
    }

    let deadline = Instant::now() + Duration::from_secs(5);
    let mut annexb = None;
    while annexb.is_none() && Instant::now() < deadline {
        if let Some(cf) = phone.session.frames.pop_wait(Duration::from_millis(50)) {
            if cf.flags & FLAG_CODEC_CONFIG == 0 {
                annexb = Some(cf.data);
            }
        }
    }
    let annexb = annexb.expect("frame bytes");
    let mut dec = open(None)?;
    assert!(dec.decode(&annexb)?.is_some());
    phone.session.stop();
    Ok(())
}