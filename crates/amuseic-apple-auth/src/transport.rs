use crate::ffi::{
    AAUTH_OK, aauth_client_buffer, aauth_client_buffer_alloc, aauth_http_request,
    aauth_http_response,
};
use base64::Engine as _;
use base64::engine::general_purpose::STANDARD as B64;
use reqwest::blocking::Client;
use reqwest::header::{HeaderMap, HeaderName, HeaderValue};
use reqwest::{Certificate, Method, redirect};
use std::ffi::{CStr, c_int, c_long, c_void};
use std::io::Read as _;
use std::time::Duration;
use url::Url;

const MAX_RESPONSE_BYTES: usize = 16 * 1024 * 1024;
const APPLE_ROOTS_PEM_B64: &str = include_str!("../../../assets/key/aosp_fp");

pub struct StoreTransport {
    client: Option<Client>,
}

impl Drop for StoreTransport {
    fn drop(&mut self) {
        if let Some(client) = self.client.take() {
            let _ = std::thread::Builder::new()
                .name("amuseic-store-http-drop".into())
                .spawn(move || drop(client));
        }
    }
}

impl StoreTransport {
    pub fn new() -> Result<Self, String> {
        let mut builder = Client::builder()
            .connect_timeout(Duration::from_secs(15))
            .timeout(Duration::from_secs(90))
            .redirect(redirect::Policy::none());
        let pem_bytes = B64
            .decode(APPLE_ROOTS_PEM_B64.trim())
            .map_err(|e| format!("invalid Apple root certificates base64: {e}"))?;
        for cert in Certificate::from_pem_bundle(&pem_bytes)
            .map_err(|e| format!("invalid Apple root certificates: {e}"))?
        {
            builder = builder.add_root_certificate(cert);
        }
        let client = std::thread::Builder::new()
            .name("amuseic-store-http-init".into())
            .spawn(move || builder.build())
            .map_err(|e| format!("failed to spawn StoreTransport init thread: {e}"))?
            .join()
            .map_err(|_| "StoreTransport init thread panicked".to_owned())?
            .map_err(|e| format!("failed to build StoreTransport HTTP client: {e}"))?;
        Ok(Self {
            client: Some(client),
        })
    }
}

fn parse_store_plist(body: &[u8]) -> Result<plist::Value, String> {
    if let Ok(v) = plist::Value::from_reader(std::io::Cursor::new(body)) {
        return Ok(v);
    }
    if let Ok(text) = std::str::from_utf8(body)
        && let (Some(begin), Some(end)) = (text.find("<plist"), text.find("</plist>"))
        && end > begin
    {
        let slice = &text[begin..end + "</plist>".len()];
        return plist::Value::from_reader_xml(std::io::Cursor::new(slice.as_bytes()))
            .map_err(|e| format!("xml slice parse error: {e}"));
    }
    plist::Value::from_reader(std::io::Cursor::new(body))
        .map_err(|e| format!("plist parse error: {e}"))
}

fn store_login_response(url: &Url, method: &str, status: u16, body: &[u8]) -> Option<Vec<u8>> {
    let path = url.path().trim_end_matches('/');
    if method != "POST"
        || status != 200
        || !url.host_str().is_some_and(|h| h.ends_with(".apple.com"))
    {
        return None;
    }

    let first_non_ws = body.iter().copied().find(|b| !b.is_ascii_whitespace());
    if matches!(first_non_ws, Some(b'{' | b'[')) {
        let mut json_val: serde_json::Value = serde_json::from_slice(body).ok()?;
        let obj = json_val.as_object_mut()?;
        let mut modified = false;
        if let Some(m) = obj.get("m-allowed").cloned() {
            if let Some(n) = m.as_i64() {
                obj.insert("m-allowed".into(), serde_json::Value::Bool(n != 0));
                modified = true;
            } else if let Some(n) = m.as_u64() {
                obj.insert("m-allowed".into(), serde_json::Value::Bool(n != 0));
                modified = true;
            }
        }
        return modified
            .then(|| serde_json::to_vec(&json_val).ok())
            .flatten();
    }

    let mut val = match parse_store_plist(body) {
        Ok(v) => v,
        Err(err) => {
            if url.host_str() == Some("auth.itunes.apple.com") {
                let preview: String = body
                    .iter()
                    .take(80)
                    .map(|&b| {
                        if b.is_ascii_graphic() || b == b' ' {
                            b as char
                        } else {
                            '.'
                        }
                    })
                    .collect();
                eprintln!(
                    "[amuseic-store-http] plist parse failed ({err}); len={} head={preview:?}",
                    body.len()
                );
            }
            return None;
        }
    };
    let dict = val.as_dictionary_mut()?;
    if url.host_str() == Some("auth.itunes.apple.com") && path.starts_with("/auth/v1/native") {
        let key_types: Vec<String> = dict
            .iter()
            .map(|(k, v)| {
                let kind = match v {
                    plist::Value::Boolean(_) => "bool",
                    plist::Value::Integer(_) => "int",
                    plist::Value::Real(_) => "real",
                    plist::Value::String(_) => "str",
                    plist::Value::Dictionary(_) => "dict",
                    plist::Value::Array(_) => "arr",
                    plist::Value::Data(_) => "data",
                    plist::Value::Date(_) => "date",
                    _ => "other",
                };
                format!("{k}:{kind}")
            })
            .collect();
        eprintln!(
            "[amuseic-store-http] {path} keys=[{}]",
            key_types.join(", ")
        );
    }
    let mut modified = false;

    if let Some(m_allowed) = dict.get("m-allowed").cloned() {
        if let Some(n) = m_allowed.as_signed_integer() {
            dict.insert("m-allowed".into(), plist::Value::Boolean(n != 0));
            modified = true;
        } else if let Some(n) = m_allowed.as_unsigned_integer() {
            dict.insert("m-allowed".into(), plist::Value::Boolean(n != 0));
            modified = true;
        }
    }

    if url.host_str() == Some("auth.itunes.apple.com")
        && (path == "/auth/v1/native" || path == "/auth/v1/native/fast")
        && !dict.contains_key("action")
    {
        let status_ok = dict.get("status").and_then(|v| v.as_signed_integer()) == Some(0);
        let allowed = dict.get("m-allowed").and_then(|v| v.as_boolean()) == Some(true);
        let has_token = dict
            .get("passwordToken")
            .and_then(|v| v.as_string())
            .is_some_and(|s| !s.is_empty());
        let has_dsid = dict
            .get("dsPersonId")
            .and_then(|v| {
                v.as_string()
                    .map(str::to_owned)
                    .or_else(|| v.as_signed_integer().map(|n| n.to_string()))
                    .or_else(|| v.as_unsigned_integer().map(|n| n.to_string()))
            })
            .is_some_and(|s| !s.is_empty() && s.bytes().all(|b| b.is_ascii_digit()));
        let no_failure = ["failureType", "errorCode"]
            .into_iter()
            .all(|k| match dict.get(k) {
                None => true,
                Some(v) => {
                    v.as_string().is_some_and(|s| s.is_empty() || s == "0")
                        || v.as_signed_integer() == Some(0)
                }
            });
        if status_ok && allowed && has_token && has_dsid && no_failure {
            let mut action = plist::Dictionary::new();
            action.insert(
                "kind".into(),
                plist::Value::String("SetUserAndReset".into()),
            );
            dict.insert("action".into(), plist::Value::Dictionary(action));
            modified = true;
        }
    }

    if !modified {
        return None;
    }
    let mut out = Vec::new();
    val.to_writer_xml(&mut out).ok()?;
    Some(out)
}

fn alloc_buffer(bytes: &[u8]) -> Result<aauth_client_buffer, ()> {
    let mut buf = aauth_client_buffer::default();
    let status = unsafe { aauth_client_buffer_alloc(bytes.len(), &mut buf) };
    if status != AAUTH_OK {
        return Err(());
    }
    if !bytes.is_empty() && !buf.data.is_null() {
        unsafe {
            std::ptr::copy_nonoverlapping(bytes.as_ptr(), buf.data, bytes.len());
        }
    }
    Ok(buf)
}

/// # Safety
///
/// `context` must point to a live `StoreTransport`, and non-null `request` and `response`
/// must be valid for the duration of the call.
pub unsafe extern "C" fn transport_callback(
    context: *mut c_void,
    request: *const aauth_http_request,
    response: *mut aauth_http_response,
) -> c_int {
    if context.is_null() || request.is_null() || response.is_null() {
        return -1;
    }
    let transport = unsafe { &*(context as *const StoreTransport) };
    let req = unsafe { &*request };
    let resp_out = unsafe { &mut *response };

    let Ok(url_str) = unsafe { CStr::from_ptr(req.url) }.to_str() else {
        return -1;
    };
    let Ok(url) = Url::parse(url_str) else {
        return -1;
    };
    if url.scheme() != "https" {
        return -1;
    }
    let Ok(method_str) = unsafe { CStr::from_ptr(req.method) }.to_str() else {
        return -1;
    };
    let Ok(method) = Method::from_bytes(method_str.as_bytes()) else {
        return -1;
    };

    let mut headers = HeaderMap::new();
    if !req.headers_json.is_null()
        && let Ok(hdr_str) = unsafe { CStr::from_ptr(req.headers_json) }.to_str()
        && let Ok(serde_json::Value::Object(map)) = serde_json::from_str(hdr_str)
    {
        for (k, v) in map {
            if let (Ok(name), Some(val_str)) = (HeaderName::from_bytes(k.as_bytes()), v.as_str())
                && let Ok(val) = HeaderValue::from_str(val_str)
            {
                headers.append(name, val);
            }
        }
    }

    let body_bytes = if req.body.is_null() || req.body_size == 0 {
        Vec::new()
    } else {
        unsafe { std::slice::from_raw_parts(req.body, req.body_size) }.to_vec()
    };

    let mut http_resp = match transport.client.as_ref().ok_or(()).and_then(|c| {
        c.request(method, url.clone())
            .headers(headers)
            .body(body_bytes)
            .send()
            .map_err(|_| ())
    }) {
        Ok(r) => r,
        Err(()) => return -1,
    };

    let status_code = http_resp.status().as_u16();
    let mut body = Vec::new();
    let mut chunk = [0u8; 16 * 1024];
    loop {
        match http_resp.read(&mut chunk) {
            Ok(0) => break,
            Ok(n) => {
                if body.len() + n > MAX_RESPONSE_BYTES {
                    return -1;
                }
                body.extend_from_slice(&chunk[..n]);
            }
            Err(_) => return -1,
        }
    }

    let normalized = store_login_response(&url, method_str, status_code, &body);
    if url.host_str() == Some("auth.itunes.apple.com") {
        eprintln!(
            "[amuseic-store-http] {method_str} {} -> HTTP {status_code} (normalized={})",
            url.path(),
            normalized.is_some()
        );
    }
    let final_body = normalized.as_deref().unwrap_or(&body);

    let mut header_pairs: Vec<(String, String)> = Vec::new();
    for (k, v) in http_resp.headers() {
        let name = k.as_str();
        if normalized.is_some()
            && (name.eq_ignore_ascii_case("content-length")
                || name.eq_ignore_ascii_case("content-encoding"))
        {
            continue;
        }
        if let Ok(val) = v.to_str() {
            header_pairs.push((name.to_owned(), val.to_owned()));
        }
    }
    let Ok(headers_json) = serde_json::to_vec(&header_pairs) else {
        return -1;
    };

    let Ok(body_buf) = alloc_buffer(final_body) else {
        return -1;
    };
    let Ok(hdrs_buf) = alloc_buffer(&headers_json) else {
        return -1;
    };

    resp_out.status = status_code as c_long;
    resp_out.body = body_buf;
    resp_out.headers_json = hdrs_buf;
    0
}

#[cfg(test)]
mod tests {
    use super::store_login_response;
    use url::Url;

    #[test]
    fn normalizes_integer_m_allowed_in_xml_plist_bplist_and_json() {
        let url = Url::parse("https://auth.itunes.apple.com/auth/v1/native").unwrap();

        let xml = br#"<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0"><dict>
<key>m-allowed</key><integer>0</integer>
<key>errorCode</key><string>-22947</string>
</dict></plist>"#;
        let out_xml = store_login_response(&url, "POST", 200, xml).expect("xml normalized");
        let parsed = plist::Value::from_reader(std::io::Cursor::new(&out_xml)).unwrap();
        assert_eq!(
            parsed
                .as_dictionary()
                .unwrap()
                .get("m-allowed")
                .and_then(|v| v.as_boolean()),
            Some(false)
        );

        let mut bplist_dict = plist::Dictionary::new();
        bplist_dict.insert("m-allowed".into(), plist::Value::Integer(0.into()));
        bplist_dict.insert("errorCode".into(), plist::Value::String("-22947".into()));
        let mut bplist_bytes = Vec::new();
        plist::Value::Dictionary(bplist_dict)
            .to_writer_binary(&mut bplist_bytes)
            .unwrap();
        let out_bp =
            store_login_response(&url, "POST", 200, &bplist_bytes).expect("bplist normalized");
        let parsed_bp = plist::Value::from_reader(std::io::Cursor::new(&out_bp)).unwrap();
        assert_eq!(
            parsed_bp
                .as_dictionary()
                .unwrap()
                .get("m-allowed")
                .and_then(|v| v.as_boolean()),
            Some(false)
        );

        let json = br#"{"m-allowed":0,"errorCode":"-22947"}"#;
        let out_json = store_login_response(&url, "POST", 200, json).expect("json normalized");
        let parsed_json: serde_json::Value = serde_json::from_slice(&out_json).unwrap();
        assert_eq!(parsed_json["m-allowed"], serde_json::Value::Bool(false));
    }

    #[test]
    fn injects_set_user_and_reset_for_actionless_success() {
        let url = Url::parse("https://auth.itunes.apple.com/auth/v1/native").unwrap();
        let xml = br#"<?xml version="1.0" encoding="UTF-8"?>
<plist version="1.0"><dict>
<key>status</key><integer>0</integer>
<key>m-allowed</key><true/>
<key>passwordToken</key><string>tok</string>
<key>dsPersonId</key><string>123456</string>
</dict></plist>"#;
        let out = store_login_response(&url, "POST", 200, xml).expect("action injected");
        let parsed = plist::Value::from_reader(std::io::Cursor::new(&out)).unwrap();
        let action = parsed
            .as_dictionary()
            .unwrap()
            .get("action")
            .and_then(|v| v.as_dictionary())
            .unwrap();
        assert_eq!(
            action.get("kind").and_then(|v| v.as_string()),
            Some("SetUserAndReset")
        );
    }
}
