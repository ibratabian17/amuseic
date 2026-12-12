use super::CastTrackMetadata;
use reqwest::Client;
use std::time::Duration;

const AV_TRANSPORT_NS: &str = "urn:schemas-upnp-org:service:AVTransport:1";
const RENDERING_CONTROL_NS: &str = "urn:schemas-upnp-org:service:RenderingControl:1";

fn xml_escape(s: &str) -> String {
    let mut out = String::with_capacity(s.len());
    for ch in s.chars() {
        match ch {
            '&' => out.push_str("&amp;"),
            '<' => out.push_str("&lt;"),
            '>' => out.push_str("&gt;"),
            '"' => out.push_str("&quot;"),
            '\'' => out.push_str("&apos;"),
            _ => out.push(ch),
        }
    }
    out
}

fn build_didl_lite(stream_url: &str, protocol_info: &str, meta: &CastTrackMetadata) -> String {
    let title = if meta.title.trim().is_empty() {
        "AMuseic"
    } else {
        meta.title.as_str()
    };
    let art_tag = if meta.artwork_url.trim().is_empty() {
        String::new()
    } else {
        format!(
            "<upnp:albumArtURI>{}</upnp:albumArtURI>",
            xml_escape(&meta.artwork_url)
        )
    };
    format!(
        "<DIDL-Lite xmlns=\"urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/\" \
         xmlns:dc=\"http://purl.org/dc/elements/1.1/\" \
         xmlns:upnp=\"urn:schemas-upnp-org:metadata-1-0/upnp/\">\
         <item id=\"0\" parentID=\"-1\" restricted=\"1\">\
         <dc:title>{}</dc:title>\
         <upnp:artist>{}</upnp:artist>\
         <upnp:album>{}</upnp:album>\
         {}\
         <upnp:class>object.item.audioItem.musicTrack</upnp:class>\
         <res protocolInfo=\"{}\">{}</res>\
         </item></DIDL-Lite>",
        xml_escape(title),
        xml_escape(&meta.artist),
        xml_escape(&meta.album),
        art_tag,
        xml_escape(protocol_info),
        xml_escape(stream_url),
    )
}

async fn soap_call(
    http: &Client,
    url: &str,
    service_ns: &str,
    action: &str,
    body_xml: &str,
) -> Result<(), String> {
    let envelope = format!(
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>\
         <s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" \
         s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">\
         <s:Body><u:{action} xmlns:u=\"{service_ns}\">{body_xml}</u:{action}></s:Body>\
         </s:Envelope>"
    );
    let soap_action = format!("\"{service_ns}#{action}\"");
    let resp = tokio::time::timeout(
        Duration::from_secs(5),
        http.post(url)
            .header("Content-Type", "text/xml; charset=\"utf-8\"")
            .header("SOAPACTION", soap_action)
            .body(envelope)
            .send(),
    )
    .await
    .map_err(|_| format!("DLNA {action} timed out"))?
    .map_err(|e| format!("DLNA {action} network error: {e}"))?;

    if !resp.status().is_success() {
        let code = resp.status();
        return Err(format!("DLNA {action} rejected with HTTP {code}"));
    }
    Ok(())
}

pub struct DlnaSession {
    http: Client,
    av_transport_url: String,
    rendering_control_url: Option<String>,
}

impl DlnaSession {
    pub async fn connect_and_load(
        http: Client,
        av_transport_url: String,
        rendering_control_url: Option<String>,
        stream_url: &str,
        protocol_info: &str,
        meta: &CastTrackMetadata,
    ) -> Result<Self, String> {
        let session = Self {
            http,
            av_transport_url,
            rendering_control_url,
        };
        session.load_media(stream_url, protocol_info, meta).await?;
        Ok(session)
    }

    pub async fn load_media(
        &self,
        stream_url: &str,
        protocol_info: &str,
        meta: &CastTrackMetadata,
    ) -> Result<(), String> {
        let didl = build_didl_lite(stream_url, protocol_info, meta);
        let body = format!(
            "<InstanceID>0</InstanceID>\
             <CurrentURI>{}</CurrentURI>\
             <CurrentURIMetaData>{}</CurrentURIMetaData>",
            xml_escape(stream_url),
            xml_escape(&didl),
        );
        soap_call(
            &self.http,
            &self.av_transport_url,
            AV_TRANSPORT_NS,
            "SetAVTransportURI",
            &body,
        )
        .await?;
        self.set_playing(true).await
    }

    pub async fn set_playing(&self, playing: bool) -> Result<(), String> {
        if playing {
            soap_call(
                &self.http,
                &self.av_transport_url,
                AV_TRANSPORT_NS,
                "Play",
                "<InstanceID>0</InstanceID><Speed>1</Speed>",
            )
            .await
        } else {
            soap_call(
                &self.http,
                &self.av_transport_url,
                AV_TRANSPORT_NS,
                "Pause",
                "<InstanceID>0</InstanceID>",
            )
            .await
        }
    }

    pub async fn set_volume(&self, level: f32) -> Result<(), String> {
        let Some(ref rc_url) = self.rendering_control_url else {
            return Ok(());
        };
        let vol = (level.clamp(0.0, 1.0) * 100.0).round() as u32;
        soap_call(
            &self.http,
            rc_url,
            RENDERING_CONTROL_NS,
            "SetVolume",
            &format!(
                "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredVolume>{vol}</DesiredVolume>"
            ),
        )
        .await
    }

    pub async fn set_muted(&self, muted: bool) -> Result<(), String> {
        let Some(ref rc_url) = self.rendering_control_url else {
            return Ok(());
        };
        let flag = if muted { 1 } else { 0 };
        soap_call(
            &self.http,
            rc_url,
            RENDERING_CONTROL_NS,
            "SetMute",
            &format!(
                "<InstanceID>0</InstanceID><Channel>Master</Channel><DesiredMute>{flag}</DesiredMute>"
            ),
        )
        .await
    }

    pub async fn disconnect(&self) {
        let _ = soap_call(
            &self.http,
            &self.av_transport_url,
            AV_TRANSPORT_NS,
            "Stop",
            "<InstanceID>0</InstanceID>",
        )
        .await;
    }
}
