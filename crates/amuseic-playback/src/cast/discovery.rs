use super::{CastDevice, CastProtocol};
use reqwest::Client;
use std::collections::{HashMap, HashSet};
use std::net::{Ipv4Addr, SocketAddrV4};
use std::time::Duration;
use tokio::net::UdpSocket;
use url::Url;

const MDNS_ADDR: SocketAddrV4 = SocketAddrV4::new(Ipv4Addr::new(224, 0, 0, 251), 5353);
const SSDP_ADDR: SocketAddrV4 = SocketAddrV4::new(Ipv4Addr::new(239, 255, 255, 250), 1900);

const SVC_GOOGLECAST: &str = "_googlecast._tcp.local";
const SVC_AIRPLAY: &str = "_airplay._tcp.local";
const SVC_RAOP: &str = "_raop._tcp.local";

/// Discovers Chromecast (mDNS), AirPlay (mDNS), and DLNA/UPnP (SSDP) devices
/// concurrently on the local network.
pub async fn discover_all(http: &Client, timeout: Duration) -> Vec<CastDevice> {
    let (mdns_res, ssdp_res) = tokio::join!(discover_mdns(timeout), discover_ssdp(http, timeout),);

    let mut by_id: HashMap<String, CastDevice> = HashMap::new();
    for dev in mdns_res.into_iter().chain(ssdp_res) {
        by_id
            .entry(dev.id.clone())
            .and_modify(|existing| {
                if existing.model.is_empty() && !dev.model.is_empty() {
                    existing.model = dev.model.clone();
                }
            })
            .or_insert(dev);
    }

    let mut devices: Vec<CastDevice> = by_id.into_values().collect();
    devices.sort_by(|a, b| {
        a.protocol
            .sort_rank()
            .cmp(&b.protocol.sort_rank())
            .then_with(|| a.name.to_lowercase().cmp(&b.name.to_lowercase()))
    });
    devices
}

#[derive(Default, Debug)]
struct MdnsServiceInfo {
    service_type: String,
    target_host: String,
    port: u16,
    txt: HashMap<String, String>,
}

fn encode_dns_name(name: &str, out: &mut Vec<u8>) {
    for label in name.trim_end_matches('.').split('.') {
        if label.is_empty() || label.len() > 63 {
            continue;
        }
        out.push(label.len() as u8);
        out.extend_from_slice(label.as_bytes());
    }
    out.push(0);
}

fn build_mdns_ptr_query(services: &[&str]) -> Vec<u8> {
    let mut pkt = Vec::with_capacity(128);
    pkt.extend_from_slice(&[0x00, 0x00, 0x00, 0x00]);
    pkt.extend_from_slice(&(services.len() as u16).to_be_bytes());
    pkt.extend_from_slice(&[0x00, 0x00, 0x00, 0x00, 0x00, 0x00]);
    for svc in services {
        encode_dns_name(svc, &mut pkt);
        pkt.extend_from_slice(&12u16.to_be_bytes());
        pkt.extend_from_slice(&0x8001u16.to_be_bytes());
    }
    pkt
}

fn read_dns_name(pkt: &[u8], mut offset: usize) -> Option<(String, usize)> {
    let mut labels = Vec::new();
    let mut jumped = false;
    let mut end_offset = offset;
    let mut steps = 0usize;

    while offset < pkt.len() && steps < 64 {
        steps += 1;
        let len = pkt[offset];
        if len == 0 {
            if !jumped {
                end_offset = offset + 1;
            }
            return Some((labels.join("."), end_offset));
        }
        if (len & 0xC0) == 0xC0 {
            if offset + 1 >= pkt.len() {
                return None;
            }
            let ptr = (((len & 0x3F) as usize) << 8) | (pkt[offset + 1] as usize);
            if !jumped {
                end_offset = offset + 2;
                jumped = true;
            }
            offset = ptr;
            continue;
        }
        let l = len as usize;
        offset += 1;
        if offset + l > pkt.len() {
            return None;
        }
        let label = String::from_utf8_lossy(&pkt[offset..offset + l]).into_owned();
        labels.push(label);
        offset += l;
    }
    None
}

fn parse_mdns_packet(
    pkt: &[u8],
    services: &mut HashMap<String, MdnsServiceInfo>,
    hosts_v4: &mut HashMap<String, Ipv4Addr>,
) {
    if pkt.len() < 12 {
        return;
    }
    let qdcount = u16::from_be_bytes([pkt[4], pkt[5]]) as usize;
    let ancount = u16::from_be_bytes([pkt[6], pkt[7]]) as usize;
    let nscount = u16::from_be_bytes([pkt[8], pkt[9]]) as usize;
    let arcount = u16::from_be_bytes([pkt[10], pkt[11]]) as usize;

    let mut offset = 12usize;
    for _ in 0..qdcount {
        let Some((_, next)) = read_dns_name(pkt, offset) else {
            return;
        };
        if next + 4 > pkt.len() {
            return;
        }
        offset = next + 4;
    }

    let total_rrs = ancount + nscount + arcount;
    for _ in 0..total_rrs {
        let Some((name, next)) = read_dns_name(pkt, offset) else {
            return;
        };
        if next + 10 > pkt.len() {
            return;
        }
        let rtype = u16::from_be_bytes([pkt[next], pkt[next + 1]]);
        let rdlength = u16::from_be_bytes([pkt[next + 8], pkt[next + 9]]) as usize;
        let rdata_start = next + 10;
        let rdata_end = rdata_start + rdlength;
        if rdata_end > pkt.len() {
            return;
        }
        offset = rdata_end;

        let name_lower = name.to_ascii_lowercase();
        match rtype {
            12 => {
                if let Some((instance, _)) = read_dns_name(pkt, rdata_start) {
                    let entry = services.entry(instance).or_default();
                    if entry.service_type.is_empty() {
                        entry.service_type = name_lower;
                    }
                }
            }
            33 if rdlength >= 6 => {
                let port = u16::from_be_bytes([pkt[rdata_start + 4], pkt[rdata_start + 5]]);
                if let Some((target, _)) = read_dns_name(pkt, rdata_start + 6) {
                    let entry = services.entry(name.clone()).or_default();
                    entry.port = port;
                    entry.target_host = target.to_ascii_lowercase();
                    if entry.service_type.is_empty() {
                        if name_lower.contains(SVC_GOOGLECAST) {
                            entry.service_type = SVC_GOOGLECAST.to_owned();
                        } else if name_lower.contains(SVC_AIRPLAY) {
                            entry.service_type = SVC_AIRPLAY.to_owned();
                        } else if name_lower.contains(SVC_RAOP) {
                            entry.service_type = SVC_RAOP.to_owned();
                        }
                    }
                }
            }
            16 => {
                let entry = services.entry(name.clone()).or_default();
                let mut pos = rdata_start;
                while pos < rdata_end {
                    let slen = pkt[pos] as usize;
                    pos += 1;
                    if slen == 0 || pos + slen > rdata_end {
                        break;
                    }
                    let kv = String::from_utf8_lossy(&pkt[pos..pos + slen]);
                    pos += slen;
                    if let Some((k, v)) = kv.split_once('=') {
                        entry.txt.insert(k.to_ascii_lowercase(), v.to_owned());
                    }
                }
            }
            1 if rdlength == 4 => {
                let ip = Ipv4Addr::new(
                    pkt[rdata_start],
                    pkt[rdata_start + 1],
                    pkt[rdata_start + 2],
                    pkt[rdata_start + 3],
                );
                hosts_v4.insert(name_lower, ip);
            }
            _ => {}
        }
    }
}

async fn discover_mdns(timeout: Duration) -> Vec<CastDevice> {
    let Ok(sock) = UdpSocket::bind("0.0.0.0:0").await else {
        return Vec::new();
    };
    let query = build_mdns_ptr_query(&[SVC_GOOGLECAST, SVC_AIRPLAY, SVC_RAOP]);
    let _ = sock.send_to(&query, MDNS_ADDR).await;

    let mut services: HashMap<String, MdnsServiceInfo> = HashMap::new();
    let mut hosts_v4: HashMap<String, Ipv4Addr> = HashMap::new();
    let mut buf = [0u8; 4096];

    let deadline = tokio::time::Instant::now() + timeout;
    let mut resent = false;

    loop {
        let now = tokio::time::Instant::now();
        if now >= deadline {
            break;
        }
        let rem = deadline - now;
        if !resent && rem <= timeout / 2 {
            resent = true;
            let _ = sock.send_to(&query, MDNS_ADDR).await;
        }
        let wait = rem.min(Duration::from_millis(250));
        match tokio::time::timeout(wait, sock.recv_from(&mut buf)).await {
            Ok(Ok((n, src))) => {
                parse_mdns_packet(&buf[..n], &mut services, &mut hosts_v4);
                if let std::net::SocketAddr::V4(v4) = src {
                    let ip = *v4.ip();
                    if !ip.is_loopback() && !ip.is_unspecified() {
                        for info in services.values_mut() {
                            if !info.target_host.is_empty()
                                && !hosts_v4.contains_key(&info.target_host)
                            {
                                hosts_v4.insert(info.target_host.clone(), ip);
                            }
                        }
                    }
                }
            }
            _ => continue,
        }
    }

    let mut out = Vec::new();
    for (instance, info) in services {
        if info.port == 0 || info.target_host.is_empty() {
            continue;
        }
        let Some(ip) = hosts_v4.get(&info.target_host) else {
            continue;
        };
        let host = ip.to_string();
        let svc = info.service_type.as_str();
        if svc == SVC_GOOGLECAST {
            let friendly = info
                .txt
                .get("fn")
                .cloned()
                .filter(|s| !s.trim().is_empty())
                .unwrap_or_else(|| clean_mdns_instance_name(&instance, SVC_GOOGLECAST));
            let model = info
                .txt
                .get("md")
                .cloned()
                .unwrap_or_else(|| "Google Cast".to_owned());
            let uid = info
                .txt
                .get("id")
                .cloned()
                .unwrap_or_else(|| format!("{host}:{}", info.port));
            out.push(CastDevice {
                id: format!("chromecast:{uid}"),
                name: friendly,
                model,
                protocol: CastProtocol::Chromecast,
                host,
                port: info.port,
                control_url: None,
                rendering_control_url: None,
            });
        } else if svc == SVC_AIRPLAY || svc == SVC_RAOP {
            let raw_name = clean_mdns_instance_name(&instance, svc);
            let friendly = raw_name
                .split_once('@')
                .map(|(_, right)| right.to_owned())
                .unwrap_or(raw_name);
            let model = info
                .txt
                .get("model")
                .or_else(|| info.txt.get("am"))
                .cloned()
                .unwrap_or_else(|| "AirPlay".to_owned());
            let port = if svc == SVC_AIRPLAY { info.port } else { 7000 };
            out.push(CastDevice {
                id: format!("airplay:{host}"),
                name: friendly,
                model,
                protocol: CastProtocol::AirPlay,
                host,
                port,
                control_url: None,
                rendering_control_url: None,
            });
        }
    }
    out
}

fn clean_mdns_instance_name(instance: &str, svc: &str) -> String {
    let suffix = format!(".{svc}");
    if let Some(stripped) = instance.strip_suffix(&suffix) {
        return stripped.to_owned();
    }
    instance.split('.').next().unwrap_or(instance).to_owned()
}

async fn discover_ssdp(http: &Client, timeout: Duration) -> Vec<CastDevice> {
    let Ok(sock) = UdpSocket::bind("0.0.0.0:0").await else {
        return Vec::new();
    };

    let targets = [
        "urn:schemas-upnp-org:service:AVTransport:1",
        "urn:schemas-upnp-org:device:MediaRenderer:1",
    ];
    for st in targets {
        let msg = format!(
            "M-SEARCH * HTTP/1.1\r\n\
             HOST: 239.255.255.250:1900\r\n\
             MAN: \"ssdp:discover\"\r\n\
             MX: 2\r\n\
             ST: {st}\r\n\r\n"
        );
        let _ = sock.send_to(msg.as_bytes(), SSDP_ADDR).await;
    }

    let mut locations: HashSet<String> = HashSet::new();
    let mut buf = [0u8; 4096];
    let deadline = tokio::time::Instant::now() + timeout;

    loop {
        let now = tokio::time::Instant::now();
        if now >= deadline {
            break;
        }
        let wait = (deadline - now).min(Duration::from_millis(250));
        match tokio::time::timeout(wait, sock.recv_from(&mut buf)).await {
            Ok(Ok((n, _))) => {
                let text = String::from_utf8_lossy(&buf[..n]);
                for line in text.lines() {
                    if let Some((k, v)) = line.split_once(':')
                        && k.trim().eq_ignore_ascii_case("LOCATION")
                    {
                        let loc = v.trim();
                        if loc.starts_with("http://") || loc.starts_with("https://") {
                            locations.insert(loc.to_owned());
                        }
                    }
                }
            }
            _ => continue,
        }
    }

    let mut futs = Vec::with_capacity(locations.len());
    for loc in locations {
        let c = http.clone();
        futs.push(async move { fetch_dlna_description(&c, &loc).await });
    }
    let results = futures::future::join_all(futs).await;
    results.into_iter().flatten().collect()
}

pub async fn fetch_dlna_description(http: &Client, location: &str) -> Option<CastDevice> {
    let base_url = Url::parse(location).ok()?;
    let resp = tokio::time::timeout(Duration::from_secs(3), http.get(location).send())
        .await
        .ok()?
        .ok()?;
    if !resp.status().is_success() {
        return None;
    }
    let xml = resp.text().await.ok()?;
    let doc = roxmltree::Document::parse(&xml).ok()?;

    let mut friendly_name = String::new();
    let mut model_name = String::new();
    let mut manufacturer = String::new();
    let mut udn = String::new();
    let mut av_transport_url: Option<String> = None;
    let mut rendering_control_url: Option<String> = None;

    for node in doc.descendants() {
        if !node.is_element() {
            continue;
        }
        match node.tag_name().name() {
            "friendlyName" if friendly_name.is_empty() => {
                if let Some(t) = node.text() {
                    friendly_name = t.trim().to_owned();
                }
            }
            "modelName" if model_name.is_empty() => {
                if let Some(t) = node.text() {
                    model_name = t.trim().to_owned();
                }
            }
            "manufacturer" if manufacturer.is_empty() => {
                if let Some(t) = node.text() {
                    manufacturer = t.trim().to_owned();
                }
            }
            "UDN" if udn.is_empty() => {
                if let Some(t) = node.text() {
                    udn = t.trim().to_owned();
                }
            }
            "service" => {
                let mut svc_type = "";
                let mut ctrl_url = "";
                for child in node.children().filter(|c| c.is_element()) {
                    match child.tag_name().name() {
                        "serviceType" => svc_type = child.text().unwrap_or("").trim(),
                        "controlURL" => ctrl_url = child.text().unwrap_or("").trim(),
                        _ => {}
                    }
                }
                if !ctrl_url.is_empty()
                    && let Ok(resolved) = base_url.join(ctrl_url)
                {
                    if svc_type.contains("AVTransport") && av_transport_url.is_none() {
                        av_transport_url = Some(resolved.to_string());
                    } else if svc_type.contains("RenderingControl")
                        && rendering_control_url.is_none()
                    {
                        rendering_control_url = Some(resolved.to_string());
                    }
                }
            }
            _ => {}
        }
    }

    let control_url = av_transport_url?;
    let host = base_url.host_str()?.to_owned();
    let port = base_url.port_or_known_default().unwrap_or(80);
    if friendly_name.is_empty() {
        friendly_name = format!("DLNA Renderer ({host})");
    }
    let model = if !model_name.is_empty() {
        model_name
    } else if !manufacturer.is_empty() {
        manufacturer
    } else {
        "DLNA / UPnP".to_owned()
    };
    let id = if !udn.is_empty() {
        format!("dlna:{udn}")
    } else {
        format!("dlna:{host}:{port}")
    };

    Some(CastDevice {
        id,
        name: friendly_name,
        model,
        protocol: CastProtocol::Dlna,
        host,
        port,
        control_url: Some(control_url),
        rendering_control_url,
    })
}
