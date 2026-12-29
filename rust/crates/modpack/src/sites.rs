use crate::account::Session;
use crate::mod_record::{ProjectRef, Source};
use crate::web::{self, AGENT, CLIENT};
use reqwest::Url;
use reqwest::blocking::RequestBuilder;
use serde::Deserialize;
use serde::de::DeserializeOwned;
use std::collections::{HashMap, HashSet};
use std::sync::{LazyLock, Mutex};

pub const MODRINTH: &str = "https://api.modrinth.com/v2";
const MODRINTH_BATCH: usize = 100;
const CURSEFORGE_BATCH: usize = 500;

pub struct Endpoints {
    pub modrinth: String,
}

impl Default for Endpoints {
    fn default() -> Endpoints {
        Endpoints {
            modrinth: MODRINTH.to_string(),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct About {
    pub title: String,
    pub icon_url: String,
}

/// What the sites say about the projects. A site that fails leaves its projects out.
pub fn about(
    endpoints: &Endpoints,
    session: Option<&Session>,
    refs: &[ProjectRef],
) -> HashMap<ProjectRef, About> {
    let ids = |source: Source| {
        let mut seen = HashSet::new();
        refs.iter()
            .filter(|r| r.source == source && !r.id.is_empty() && seen.insert(r.id.as_str()))
            .map(|r| r.id.as_str())
            .collect::<Vec<_>>()
    };
    let modrinth_ids = ids(Source::Modrinth);
    let curseforge_ids = ids(Source::CurseForge);
    std::thread::scope(|scope| {
        let other = scope.spawn(|| curseforge(session, &curseforge_ids));
        let mut found = modrinth(endpoints, &modrinth_ids).unwrap_or_default();
        found.extend(other.join().ok().flatten().unwrap_or_default());
        found
    })
}

fn answer<T: DeserializeOwned>(request: RequestBuilder) -> Option<T> {
    let agent = format!("{AGENT}/{}", env!("CARGO_PKG_VERSION"));
    let response = web::patiently(request.header("User-Agent", agent))?;
    if !response.status().is_success() {
        return None;
    }
    response.json().ok()
}

#[derive(Deserialize)]
struct Summary {
    id: String,
    title: Option<String>,
    icon_url: Option<String>,
}

fn modrinth(endpoints: &Endpoints, ids: &[&str]) -> Option<HashMap<ProjectRef, About>> {
    let mut found = HashMap::new();
    for batch in ids.chunks(MODRINTH_BATCH) {
        let list = serde_json::to_string(batch).ok()?;
        let url =
            Url::parse_with_params(&format!("{}/projects", endpoints.modrinth), [("ids", list)])
                .ok()?;
        for project in answer::<Vec<Summary>>(CLIENT.get(url))? {
            let about = About {
                title: project.title.unwrap_or_default(),
                icon_url: project.icon_url.unwrap_or_default(),
            };
            found.insert(
                ProjectRef {
                    source: Source::Modrinth,
                    id: project.id,
                },
                about,
            );
        }
    }
    Some(found)
}

#[derive(Deserialize)]
struct Info {
    curseforge: Option<bool>,
}

// A server without a key says so; one that cannot be asked is tried anyway.
fn offered(server: &str) -> bool {
    static KNOWN: LazyLock<Mutex<HashMap<String, bool>>> = LazyLock::new(Mutex::default);
    if let Some(known) = KNOWN
        .lock()
        .ok()
        .and_then(|known| known.get(server).copied())
    {
        return known;
    }
    let Some(info) = answer::<Info>(CLIENT.get(format!("{server}/api/info"))) else {
        return true;
    };
    let offered = info.curseforge != Some(false);
    if let Ok(mut known) = KNOWN.lock() {
        known.insert(server.to_string(), offered);
    }
    offered
}

#[derive(Deserialize)]
struct Envelope {
    data: Vec<Mod>,
}

#[derive(Deserialize)]
struct Mod {
    id: u64,
    name: Option<String>,
    logo: Option<Logo>,
}

#[derive(Deserialize)]
struct Logo {
    #[serde(rename = "thumbnailUrl")]
    thumbnail_url: Option<String>,
}

// The server holds the key; its answers are not kept anywhere.
fn curseforge(session: Option<&Session>, ids: &[&str]) -> Option<HashMap<ProjectRef, About>> {
    let session = session?;
    let numbers: Vec<u64> = ids.iter().filter_map(|id| id.parse().ok()).collect();
    if numbers.is_empty() || !offered(&session.server) {
        return None;
    }
    let mut found = HashMap::new();
    for batch in numbers.chunks(CURSEFORGE_BATCH) {
        let request = CLIENT
            .post(format!("{}/api/curseforge/mods", session.server))
            .bearer_auth(&session.token)
            .json(&serde_json::json!({ "modIds": batch }));
        for project in answer::<Envelope>(request)?.data {
            let about = About {
                title: project.name.unwrap_or_default(),
                icon_url: project
                    .logo
                    .and_then(|logo| logo.thumbnail_url)
                    .unwrap_or_default(),
            };
            found.insert(
                ProjectRef {
                    source: Source::CurseForge,
                    id: project.id.to_string(),
                },
                about,
            );
        }
    }
    Some(found)
}
