use crows_core::properties;
use reqwest::Url;
use serde_json::Value;
use std::fs;
use std::path::Path;

pub const DEFAULT_SERVER: &str = "https://crows.birblabs.com";
const ACCOUNT_FIELDS: [&str; 8] = [
    "id",
    "username",
    "email",
    "role",
    "passkeys",
    "profile",
    "visibility",
    "kdf",
];

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Session {
    pub server: String,
    pub token: String,
}

/// The saved login, when it is complete and was made at the configured server.
pub fn session(data_root: &Path) -> Option<Session> {
    let saved: Value =
        serde_json::from_str(&fs::read_to_string(data_root.join("account.json")).ok()?).ok()?;
    let account = saved.get("account")?;
    if ACCOUNT_FIELDS
        .iter()
        .any(|field| account.get(field).is_none_or(Value::is_null))
    {
        return None;
    }
    let server = properties::read(&data_root.join("account.properties"))
        .get("server")
        .and_then(|stored| address(stored))
        .unwrap_or_else(|| DEFAULT_SERVER.to_string());
    let made_at = saved.get("server")?.as_str()?;
    let token = saved.get("token")?.as_str()?.to_string();
    made_at
        .eq_ignore_ascii_case(&server)
        .then_some(Session { server, token })
}

// A server is an origin, over TLS unless it is this computer.
fn address(text: &str) -> Option<String> {
    let text = text.trim();
    let full = if text.contains("://") {
        text.to_string()
    } else {
        format!("https://{text}")
    };
    let url = Url::parse(&full).ok()?;
    let host = url.host_str()?.to_ascii_lowercase();
    let loopback = host == "localhost" || host == "127.0.0.1";
    let secure = url.scheme() == "https" || url.scheme() == "http" && loopback;
    let extra = !url.username().is_empty()
        || url.password().is_some()
        || url.query().is_some()
        || url.fragment().is_some()
        || url.path() != "/";
    let port = url
        .port()
        .map(|port| format!(":{port}"))
        .unwrap_or_default();
    (secure && !extra).then(|| format!("{}://{host}{port}", url.scheme()))
}
