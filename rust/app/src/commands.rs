use crate::shelf::{Group, Item, Shelf};
use crows_core::messages::Messages;
use crows_modpack::account;
use crows_modpack::sites::{self, Endpoints};
use serde::Serialize;
use std::collections::{HashMap, HashSet};
use std::io::Write;
use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex, PoisonError, mpsc};
use tauri::http::{Response, StatusCode, header};
use tauri::{State, UriSchemeResponder, async_runtime};

pub struct App {
    pub shelf: Arc<Shelf>,
    pub data: PathBuf,
    pub language: &'static str,
    pub theme: &'static str,
    pub messages: Messages,
    pub ready: Ready,
}

/// The starter waits for this line, and counts a program that ends without it as a broken version.
#[derive(Default)]
pub struct Ready(AtomicBool);

impl Ready {
    pub fn announce(&self, out: &mut impl Write) {
        if !self.0.swap(true, Ordering::SeqCst) {
            let _ = writeln!(out, "CROWS_READY");
            let _ = out.flush();
        }
    }
}

#[derive(Serialize)]
pub struct Boot {
    language: &'static str,
    theme: &'static str,
    messages: HashMap<String, String>,
}

#[tauri::command]
pub fn bootstrap(app: State<'_, App>) -> Boot {
    Boot {
        language: app.language,
        theme: app.theme,
        messages: app.messages.all().clone(),
    }
}

#[tauri::command]
pub async fn instances(app: State<'_, App>) -> Result<Vec<Group>, String> {
    let shelf = app.shelf.clone();
    blocking(move || shelf.instances().map_err(|error| error.to_string())).await?
}

#[tauri::command]
pub async fn installed(app: State<'_, App>, folder: String) -> Result<Vec<Item>, String> {
    let shelf = app.shelf.clone();
    blocking(move || Ok(shelf.installed(&folder)?.0)).await?
}

/// Picture ids by item key, once the sites have answered.
#[tauri::command]
pub async fn icons(app: State<'_, App>, folder: String) -> Result<HashMap<String, String>, String> {
    let shelf = app.shelf.clone();
    let data = app.data.clone();
    blocking(move || {
        let records = shelf.installed(&folder)?.1;
        let refs: HashSet<_> = records.iter().map(|(_, project)| project.clone()).collect();
        let refs: Vec<_> = refs.into_iter().collect();
        let about = sites::about(
            &Endpoints::default(),
            account::session(&data).as_ref(),
            &refs,
        );
        Ok(records
            .into_iter()
            .filter_map(|(key, project)| {
                Some((key, shelf.images.register(&about.get(&project)?.icon_url)?))
            })
            .collect())
    })
    .await?
}

#[tauri::command]
pub fn painted(app: State<'_, App>) {
    app.ready.announce(&mut std::io::stdout());
}

async fn blocking<T: Send + 'static>(
    work: impl FnOnce() -> T + Send + 'static,
) -> Result<T, String> {
    async_runtime::spawn_blocking(work)
        .await
        .map_err(|error| error.to_string())
}

/// Answers picture requests from a few threads, so that a long table does not open hundreds of connections.
pub struct Pictures(mpsc::Sender<(String, UriSchemeResponder)>);

impl Pictures {
    pub fn start(shelf: Arc<Shelf>) -> Pictures {
        let (send, receive) = mpsc::channel::<(String, UriSchemeResponder)>();
        let receive = Arc::new(Mutex::new(receive));
        for _ in 0..6 {
            let (receive, shelf) = (receive.clone(), shelf.clone());
            std::thread::spawn(move || {
                loop {
                    let next = receive
                        .lock()
                        .unwrap_or_else(PoisonError::into_inner)
                        .recv();
                    let Ok((id, responder)) = next else { break };
                    responder.respond(picture(shelf.images.fetch(&id)));
                }
            });
        }
        Pictures(send)
    }

    pub fn ask(&self, path: &str, responder: UriSchemeResponder) {
        let _ = self
            .0
            .send((path.trim_start_matches('/').to_string(), responder));
    }
}

fn picture(found: Option<Vec<u8>>) -> Response<Vec<u8>> {
    let status = if found.is_some() {
        StatusCode::OK
    } else {
        StatusCode::NOT_FOUND
    };
    let mut response = Response::new(found.unwrap_or_default());
    *response.status_mut() = status;
    let headers = response.headers_mut();
    headers.insert(
        header::CONTENT_TYPE,
        header::HeaderValue::from_static("image/png"),
    );
    // CurseForge's terms do not allow its pictures to be kept.
    headers.insert(
        header::CACHE_CONTROL,
        header::HeaderValue::from_static("no-store"),
    );
    response
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn ready_is_said_once_however_often_it_is_asked() {
        let ready = Ready::default();
        let mut out = Vec::new();
        ready.announce(&mut out);
        ready.announce(&mut out);
        assert_eq!(out, b"CROWS_READY\n");
    }
}
