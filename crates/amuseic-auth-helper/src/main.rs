use base64::Engine;
use serde::{Deserialize, Serialize};
use std::sync::{Arc, Mutex};
use tao::dpi::LogicalSize;
use tao::event::{Event, WindowEvent};
use tao::event_loop::{ControlFlow, EventLoopBuilder};
use tao::window::WindowBuilder;
use wry::WebViewBuilder;

#[derive(Debug, Serialize)]
struct AuthResult {
    status: String,
    #[serde(rename = "userToken", skip_serializing_if = "Option::is_none")]
    user_token: Option<String>,
    #[serde(skip_serializing_if = "Option::is_none")]
    restricted: Option<bool>,
    #[serde(skip_serializing_if = "Option::is_none")]
    cid: Option<String>,
}

#[derive(Debug, Deserialize)]
struct IpcMessage {
    method: String,
    #[serde(rename = "userToken")]
    user_token: Option<String>,
    restricted: Option<serde_json::Value>,
    cid: Option<String>,
}

#[derive(Debug, Deserialize)]
struct HashTokenJson {
    #[serde(default)]
    itre: Option<String>,
    #[serde(rename = "musicUserToken")]
    music_user_token: String,
    #[serde(default)]
    cid: Option<String>,
}

#[derive(Debug)]
enum UserEvent {
    Finish(AuthResult),
}

fn parse_args() -> (String, String) {
    let mut args = std::env::args().skip(1);
    let mut url: Option<String> = None;
    let mut dev_token = std::env::var("AMUSEIC_DEVELOPER_TOKEN").unwrap_or_default();

    while let Some(arg) = args.next() {
        match arg.as_str() {
            "--url" => url = args.next(),
            "--dev-token" => {
                if let Some(tok) = args.next() {
                    dev_token = tok;
                }
            }
            _ => {}
        }
    }

    let final_url = match url {
        Some(u) if u.starts_with("https://authorize.music.apple.com/woa") => u,
        _ => build_authorize_url(&dev_token),
    };
    (final_url, dev_token)
}

fn build_authorize_url(dev_token: &str) -> String {
    let third_party = serde_json::json!({
        "thirdPartyIconURL": "",
        "thirdPartyName": "amuseic",
        "thirdPartyParameters": {},
        "thirdPartyToken": dev_token,
    });
    let a = base64::engine::general_purpose::STANDARD.encode(third_party.to_string().as_bytes());
    let mut ser = url::form_urlencoded::Serializer::new(String::new());
    ser.append_pair("app", "music");
    ser.append_pair("p", "subscribe");
    ser.append_pair("a", &a);
    ser.append_pair("referrer", "https://music.apple.com/");
    format!("https://authorize.music.apple.com/woa?{}", ser.finish())
}

fn decode_base64_token_json(encoded: &str) -> Option<AuthResult> {
    let trimmed = encoded.trim();
    if trimmed.is_empty() {
        return None;
    }
    let body = trimmed.trim_end_matches('=');
    if trimmed.len() - body.len() > 2
        || !body
            .bytes()
            .all(|b| b.is_ascii_alphanumeric() || b == b'+' || b == b'/')
    {
        return None;
    }
    let decoded = base64::engine::general_purpose::STANDARD
        .decode(trimmed)
        .ok()?;
    let parsed: HashTokenJson = serde_json::from_slice(&decoded).ok()?;
    if parsed.music_user_token.trim().is_empty() {
        return None;
    }
    Some(AuthResult {
        status: "authorized".into(),
        user_token: Some(parsed.music_user_token),
        restricted: Some(parsed.itre.as_deref() == Some("1")),
        cid: parsed.cid,
    })
}

fn try_extract_hash_token(raw_url: &str) -> Option<AuthResult> {
    let (_, fragment) = raw_url.split_once('#')?;
    if fragment.len() < 200 {
        return None;
    }
    decode_base64_token_json(fragment)
}

fn init_script(dev_token: &str) -> String {
    let third_party = serde_json::json!({
        "thirdPartyIconURL": "",
        "thirdPartyName": "amuseic",
        "thirdPartyParameters": {},
        "thirdPartyToken": dev_token,
    })
    .to_string();

    format!(
        r#"(function() {{
  const THIRD_PARTY_JSON = {third_party_escaped};
  const HASH_RE = /^#([a-zA-Z0-9+\/]{{200,}}={{0,2}})$/;
  let _sent = false;
  if (!window.name) {{
    try {{ window.name = "apple-music-service-view"; }} catch (_) {{}}
  }}
  function postIpc(obj) {{
    try {{
      if (window.ipc && typeof window.ipc.postMessage === "function") {{
        window.ipc.postMessage(JSON.stringify(obj));
      }}
    }} catch (_) {{}}
  }}
  function emitAuthorized(userToken, restricted, cid) {{
    if (_sent || !userToken || typeof userToken !== "string" || !userToken.trim()) return false;
    _sent = true;
    postIpc({{
      method: "authorize",
      userToken: userToken,
      restricted: restricted === true || restricted === "1" || restricted === "true",
      cid: cid || null
    }});
    return true;
  }}
  function tryDecodeBase64Token(raw) {{
    try {{
      if (!raw || typeof raw !== "string") return false;
      const parsed = JSON.parse(atob(raw));
      if (parsed && parsed.musicUserToken) {{
        return emitAuthorized(parsed.musicUserToken, parsed.itre, parsed.cid);
      }}
    }} catch (_) {{}}
    return false;
  }}
  function checkHash() {{
    try {{
      const h = window.location.hash || "";
      const m = HASH_RE.exec(h);
      if (m) return tryDecodeBase64Token(m[1]);
    }} catch (_) {{}}
    return false;
  }}
  function checkSessionAp() {{
    try {{
      if (!window.sessionStorage) return false;
      const ap = window.sessionStorage.getItem("ap");
      if (ap) return tryDecodeBase64Token(ap);
    }} catch (_) {{}}
    return false;
  }}
  function checkSearchToken() {{
    try {{
      const q = new URLSearchParams(window.location.search || "");
      const mut = q.get("musicUserToken");
      if (mut && !q.get("error") && q.get("isAppleMusicSubscriber") !== "false") {{
        return emitAuthorized(mut, q.get("itre"), q.get("cid"));
      }}
    }} catch (_) {{}}
    return false;
  }}
  function pollAll() {{
    if (checkHash()) return true;
    if (checkSessionAp()) return true;
    return false;
  }}
  try {{
    const origSetItem = Storage.prototype.setItem;
    Storage.prototype.setItem = function(key, value) {{
      origSetItem.apply(this, arguments);
      if (key === "ap" && this === window.sessionStorage) {{
        tryDecodeBase64Token(String(value));
      }}
    }};
  }} catch (_) {{}}
  const openerBridge = {{
    authorize: function(userToken, restricted, cid) {{
      emitAuthorized(userToken, restricted, cid);
    }},
    decline: function() {{ postIpc({{ method: "decline" }}); }},
    switchUserId: function() {{ postIpc({{ method: "switchUserId" }}); }},
    unavailable: function() {{ postIpc({{ method: "unavailable" }}); }},
    close: function() {{
      if (!pollAll()) postIpc({{ method: "close" }});
    }},
    thirdPartyInfo: function() {{ return THIRD_PARTY_JSON; }},
    postMessage: function(msg) {{
      try {{
        const data = typeof msg === "string" ? JSON.parse(msg) : msg;
        if (!data || typeof data.method !== "string") return;
        let rpcResult = true;
        if (data.method === "authorize" && Array.isArray(data.params)) {{
          emitAuthorized(data.params[0], data.params[1], data.params[2]);
        }} else if (data.method === "thirdPartyInfo") {{
          rpcResult = THIRD_PARTY_JSON;
        }} else if (data.method === "close") {{
          openerBridge.close();
        }} else {{
          postIpc(data);
        }}
        if (data.jsonrpc === "2.0" && data.id !== undefined) {{
          window.postMessage({{ jsonrpc: "2.0", id: data.id, result: rpcResult }}, "*");
        }}
      }} catch (_) {{}}
    }}
  }};
  try {{
    Object.defineProperty(window, "opener", {{ get: function() {{ return openerBridge; }}, configurable: true }});
  }} catch (_) {{
    try {{ window.opener = openerBridge; }} catch (_) {{}}
  }}
  try {{
    const handleClose = function() {{
      if (!pollAll() && !checkSearchToken()) {{
        postIpc({{ method: "close" }});
      }}
    }};
    Object.defineProperty(window, "close", {{ value: handleClose, configurable: true }});
  }} catch (_) {{}}
  window.addEventListener("hashchange", pollAll);
  window.addEventListener("DOMContentLoaded", pollAll);
  setInterval(pollAll, 150);
}})();"#,
        third_party_escaped =
            serde_json::to_string(&third_party).unwrap_or_else(|_| "\"{}\"".into())
    )
}

fn main() {
    let (authorize_url, dev_token) = parse_args();
    let event_loop = EventLoopBuilder::<UserEvent>::with_user_event().build();
    let proxy = event_loop.create_proxy();

    let window = WindowBuilder::new()
        .with_title("Sign In - Apple Music")
        .with_inner_size(LogicalSize::new(650.0, 650.0))
        .with_resizable(false)
        .build(&event_loop)
        .expect("auth helper window must build");

    let finished = Arc::new(Mutex::new(false));
    let proxy_ipc = proxy.clone();
    let finished_ipc = Arc::clone(&finished);

    let proxy_nav = proxy.clone();
    let finished_nav = Arc::clone(&finished);

    let builder = WebViewBuilder::new()
        .with_url(&authorize_url)
        .with_initialization_script(init_script(&dev_token))
        .with_ipc_handler(move |req| {
            let Ok(msg) = serde_json::from_str::<IpcMessage>(req.body()) else {
                return;
            };
            let res = match msg.method.as_str() {
                "authorize" => {
                    let tok = msg.user_token.unwrap_or_default();
                    if tok.trim().is_empty() {
                        return;
                    }
                    let restricted = match msg.restricted {
                        Some(serde_json::Value::Bool(b)) => Some(b),
                        Some(serde_json::Value::String(s)) => Some(s == "1" || s == "true"),
                        _ => Some(false),
                    };
                    AuthResult {
                        status: "authorized".into(),
                        user_token: Some(tok),
                        restricted,
                        cid: msg.cid,
                    }
                }
                "decline" => AuthResult {
                    status: "declined".into(),
                    user_token: None,
                    restricted: None,
                    cid: None,
                },
                "unavailable" => AuthResult {
                    status: "unavailable".into(),
                    user_token: None,
                    restricted: None,
                    cid: None,
                },
                "close" | "switchUserId" => AuthResult {
                    status: "cancelled".into(),
                    user_token: None,
                    restricted: None,
                    cid: None,
                },
                _ => return,
            };
            let mut done = finished_ipc.lock().unwrap();
            if !*done {
                *done = true;
                let _ = proxy_ipc.send_event(UserEvent::Finish(res));
            }
        })
        .with_navigation_handler(move |nav_url| {
            if let Some(res) = try_extract_hash_token(&nav_url) {
                let mut done = finished_nav.lock().unwrap();
                if !*done {
                    *done = true;
                    let _ = proxy_nav.send_event(UserEvent::Finish(res));
                }
                return false;
            }
            // Never navigate into music.apple.com web player
            !nav_url.starts_with("https://music.apple.com/")
        });

    #[cfg(any(
        target_os = "linux",
        target_os = "dragonfly",
        target_os = "freebsd",
        target_os = "netbsd",
        target_os = "openbsd",
    ))]
    let _webview = {
        use tao::platform::unix::WindowExtUnix;
        use wry::WebViewBuilderExtUnix;
        let vbox = window
            .default_vbox()
            .expect("auth helper GTK vbox must exist");
        builder
            .build_gtk(vbox)
            .expect("auth helper webview must build")
    };

    #[cfg(not(any(
        target_os = "linux",
        target_os = "dragonfly",
        target_os = "freebsd",
        target_os = "netbsd",
        target_os = "openbsd",
    )))]
    let _webview = builder
        .build(&window)
        .expect("auth helper webview must build");

    let emitted = Arc::new(Mutex::new(false));
    let emit_and_exit = |res: AuthResult, emitted: &Arc<Mutex<bool>>, target: &mut ControlFlow| {
        let mut flag = emitted.lock().unwrap();
        if !*flag {
            *flag = true;
            if let Ok(json) = serde_json::to_string(&res) {
                println!("{json}");
            }
        }
        *target = ControlFlow::Exit;
    };

    event_loop.run(move |event, _, control_flow| {
        *control_flow = ControlFlow::Wait;
        match event {
            Event::UserEvent(UserEvent::Finish(res)) => {
                emit_and_exit(res, &emitted, control_flow);
            }
            Event::WindowEvent {
                event: WindowEvent::CloseRequested,
                ..
            } => {
                emit_and_exit(
                    AuthResult {
                        status: "cancelled".into(),
                        user_token: None,
                        restricted: None,
                        cid: None,
                    },
                    &emitted,
                    control_flow,
                );
            }
            _ => {}
        }
    });
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn extracts_session_ap_and_hash_tokens() {
        let long_token = "A".repeat(200);
        let payload = serde_json::json!({
            "cid": "12345",
            "itre": "1",
            "musicUserToken": long_token,
        })
        .to_string();
        let b64 = base64::engine::general_purpose::STANDARD.encode(payload.as_bytes());
        let ap_res = decode_base64_token_json(&b64).expect("ap payload should decode");
        assert_eq!(ap_res.status, "authorized");
        assert_eq!(ap_res.restricted, Some(true));
        assert_eq!(ap_res.cid.as_deref(), Some("12345"));

        let hash_url = format!("https://music.apple.com/#{b64}");
        let hash_res = try_extract_hash_token(&hash_url).expect("hash URL should decode");
        assert_eq!(hash_res.user_token.as_deref(), Some(long_token.as_str()));
    }
}
