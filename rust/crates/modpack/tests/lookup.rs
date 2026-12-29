use crows_modpack::account::{self, Session};
use crows_modpack::images::Store;
use crows_modpack::mod_record::{ProjectRef, Source};
use crows_modpack::sites::{self, About, Endpoints};
use image::{DynamicImage, ImageFormat, RgbaImage};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::fs;
use std::io::{BufRead, BufReader, Cursor, Read, Write};
use std::net::TcpListener;
use std::path::Path;
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};

#[derive(Debug, Clone)]
struct Request {
    method: String,
    path: String,
    headers: Vec<String>,
    body: String,
}

struct Answer {
    status: u16,
    headers: Vec<String>,
    body: Vec<u8>,
}

fn ok(body: impl Into<Vec<u8>>) -> Answer {
    Answer {
        status: 200,
        headers: Vec::new(),
        body: body.into(),
    }
}

fn status(status: u16) -> Answer {
    Answer {
        status,
        headers: Vec::new(),
        body: Vec::new(),
    }
}

struct Server {
    url: String,
    requests: Arc<Mutex<Vec<Request>>>,
}

impl Server {
    fn start(answer: impl Fn(&Request) -> Answer + Send + 'static) -> Server {
        let listener = TcpListener::bind("127.0.0.1:0").unwrap();
        let url = format!("http://{}", listener.local_addr().unwrap());
        let requests = Arc::new(Mutex::new(Vec::new()));
        let seen = requests.clone();
        std::thread::spawn(move || {
            for stream in listener.incoming() {
                let mut stream = stream.unwrap();
                let mut reader = BufReader::new(stream.try_clone().unwrap());
                let mut line = String::new();
                reader.read_line(&mut line).unwrap();
                let mut parts = line.split_whitespace();
                let method = parts.next().unwrap_or_default().to_string();
                let path = parts.next().unwrap_or_default().to_string();
                let mut headers = Vec::new();
                loop {
                    let mut header = String::new();
                    reader.read_line(&mut header).unwrap();
                    if header.trim().is_empty() {
                        break;
                    }
                    headers.push(header.trim().to_string());
                }
                let length = headers
                    .iter()
                    .filter_map(|h| {
                        h.to_lowercase()
                            .strip_prefix("content-length:")
                            .map(str::to_string)
                    })
                    .find_map(|value| value.trim().parse().ok())
                    .unwrap_or(0);
                let mut body = vec![0; length];
                reader.read_exact(&mut body).unwrap();
                let body = String::from_utf8(body).unwrap();
                let request = Request {
                    method,
                    path,
                    headers,
                    body,
                };
                let answer = answer(&request);
                seen.lock().unwrap().push(request);
                let extra: String = answer.headers.iter().map(|h| format!("{h}\r\n")).collect();
                let head = format!(
                    "HTTP/1.1 {} X\r\nContent-Length: {}\r\nConnection: close\r\n{extra}\r\n",
                    answer.status,
                    answer.body.len()
                );
                // The client may stop reading an answer it considers too large.
                let _ = stream
                    .write_all(head.as_bytes())
                    .and_then(|()| stream.write_all(&answer.body));
            }
        });
        Server { url, requests }
    }

    fn requests(&self) -> Vec<Request> {
        self.requests.lock().unwrap().clone()
    }
}

fn refused_address() -> String {
    let listener = TcpListener::bind("127.0.0.1:0").unwrap();
    format!("http://{}", listener.local_addr().unwrap())
}

fn modrinth(id: &str) -> ProjectRef {
    ProjectRef {
        source: Source::Modrinth,
        id: id.to_string(),
    }
}

fn curseforge(id: &str) -> ProjectRef {
    ProjectRef {
        source: Source::CurseForge,
        id: id.to_string(),
    }
}

fn wanted(path: &str) -> Vec<String> {
    let url = reqwest::Url::parse(&format!("http://host{path}")).unwrap();
    let ids = url
        .query_pairs()
        .find(|(name, _)| name == "ids")
        .unwrap()
        .1
        .into_owned();
    serde_json::from_str(&ids).unwrap()
}

fn projects(request: &Request) -> Answer {
    let found: Vec<_> = wanted(&request.path)
        .iter()
        .map(|id| serde_json::json!({"id": id, "title": format!("Title {id}"), "icon_url": null}))
        .collect();
    ok(serde_json::to_vec(&found).unwrap())
}

fn files_of_curseforge(request: &Request) -> Answer {
    if request.path == "/api/info" {
        return ok(r#"{"curseforge":true}"#);
    }
    ok(
        r#"{"data":[{"id":238222,"name":"Just Enough Items","logo":{"thumbnailUrl":"https://media.example/jei.png"}},
        {"id":5,"name":"No Logo","logo":null}]}"#,
    )
}

fn endpoints(url: &str) -> Endpoints {
    Endpoints {
        modrinth: url.to_string(),
    }
}

fn login(root: &Path, server: &str) {
    let account = r#"{"id":1,"username":"a","email":"a@b.c","role":"user","passkeys":[],"profile":{},
        "visibility":{},"kdf":{}}"#;
    fs::write(
        root.join("account.json"),
        format!(r#"{{"server":"{server}","token":"test-token","account":{account}}}"#),
    )
    .unwrap();
}

#[test]
fn a_session_counts_only_for_the_configured_server() {
    let dir = tempfile::tempdir().unwrap();
    assert_eq!(account::session(dir.path()), None);

    login(dir.path(), "https://crows.birblabs.com");
    let usual = Session {
        server: "https://crows.birblabs.com".into(),
        token: "test-token".into(),
    };
    assert_eq!(account::session(dir.path()), Some(usual));

    login(dir.path(), "http://127.0.0.1:8787");
    assert_eq!(account::session(dir.path()), None);

    fs::write(
        dir.path().join("account.properties"),
        "server=http\\://127.0.0.1\\:8787/\n",
    )
    .unwrap();
    let local = Session {
        server: "http://127.0.0.1:8787".into(),
        token: "test-token".into(),
    };
    assert_eq!(account::session(dir.path()), Some(local));

    fs::write(
        dir.path().join("account.properties"),
        "server=http\\://elsewhere.example\n",
    )
    .unwrap();
    login(dir.path(), "https://crows.birblabs.com");
    assert!(
        account::session(dir.path()).is_some(),
        "an address that is not safe falls back to the usual one"
    );
}

#[test]
fn an_incomplete_or_broken_login_is_no_session() {
    let dir = tempfile::tempdir().unwrap();
    for text in [
        "",
        "{",
        "null",
        r#"{"server":"https://crows.birblabs.com","token":"t"}"#,
    ] {
        fs::write(dir.path().join("account.json"), text).unwrap();
        assert_eq!(account::session(dir.path()), None, "{text}");
    }
    login(dir.path(), "https://crows.birblabs.com");
    let whole = fs::read_to_string(dir.path().join("account.json")).unwrap();
    fs::write(
        dir.path().join("account.json"),
        whole.replace(r#""role":"user""#, r#""role":null"#),
    )
    .unwrap();
    assert_eq!(account::session(dir.path()), None);
}

#[test]
fn modrinth_is_asked_in_batches_of_100() {
    let server = Server::start(projects);
    let refs: Vec<ProjectRef> = (0..150).map(|n| modrinth(&format!("p{n}"))).collect();

    let found = sites::about(&endpoints(&server.url), None, &refs);

    assert_eq!(found.len(), 150);
    assert_eq!(
        found[&modrinth("p7")],
        About {
            title: "Title p7".into(),
            icon_url: String::new()
        }
    );
    let requests = server.requests();
    assert_eq!(requests.len(), 2);
    assert!(
        requests
            .iter()
            .all(|r| r.method == "GET" && r.path.starts_with("/projects?ids="))
    );
    assert_eq!(wanted(&requests[1].path).len(), 50);
}

#[test]
fn curseforge_goes_through_the_server_with_the_token() {
    let server = Server::start(files_of_curseforge);
    let session = Session {
        server: server.url.clone(),
        token: "test-token".into(),
    };
    let refs = [
        curseforge("238222"),
        curseforge("5"),
        curseforge("238222"),
        curseforge("not a number"),
    ];

    let found = sites::about(&Endpoints::default(), Some(&session), &refs);

    let jei = About {
        title: "Just Enough Items".into(),
        icon_url: "https://media.example/jei.png".into(),
    };
    assert_eq!(found[&curseforge("238222")], jei);
    assert_eq!(found[&curseforge("5")].icon_url, "");
    let requests = server.requests();
    let asked = requests
        .iter()
        .find(|r| r.path == "/api/curseforge/mods")
        .unwrap();
    assert_eq!(asked.method, "POST");
    assert!(
        asked
            .headers
            .iter()
            .any(|h| h.eq_ignore_ascii_case("authorization: Bearer test-token"))
    );
    assert_eq!(asked.body, r#"{"modIds":[238222,5]}"#);
}

#[test]
fn without_a_session_only_modrinth_is_asked() {
    let server = Server::start(projects);

    let found = sites::about(
        &endpoints(&server.url),
        None,
        &[modrinth("a"), curseforge("5")],
    );

    assert_eq!(found.keys().collect::<Vec<_>>(), [&modrinth("a")]);
    assert_eq!(server.requests().len(), 1);
}

#[test]
fn a_server_without_curseforge_is_not_asked_for_mods() {
    let server = Server::start(|_| ok(r#"{"curseforge":false}"#));
    let session = Session {
        server: server.url.clone(),
        token: "test-token".into(),
    };

    assert_eq!(
        sites::about(&Endpoints::default(), Some(&session), &[curseforge("5")]),
        HashMap::new()
    );

    let paths: Vec<String> = server.requests().into_iter().map(|r| r.path).collect();
    assert_eq!(paths, ["/api/info"]);
}

#[test]
fn an_error_or_no_connection_gives_nothing() {
    let failing = Server::start(|_| status(500));
    let session = Session {
        server: failing.url.clone(),
        token: "test-token".into(),
    };
    let refs = [modrinth("a"), curseforge("5")];

    assert_eq!(
        sites::about(&endpoints(&failing.url), Some(&session), &refs),
        HashMap::new()
    );

    let nowhere = refused_address();
    let session = Session {
        server: nowhere.clone(),
        token: "test-token".into(),
    };
    let start = Instant::now();
    assert_eq!(
        sites::about(&endpoints(&nowhere), Some(&session), &refs),
        HashMap::new()
    );
    assert!(start.elapsed() < Duration::from_secs(10));
}

#[test]
fn a_short_rate_limit_is_waited_out() {
    let calls = Mutex::new(0);
    let server = Server::start(move |request| {
        let mut calls = calls.lock().unwrap();
        *calls += 1;
        if *calls == 1 {
            Answer {
                status: 429,
                headers: vec!["X-Ratelimit-Reset: 0".into()],
                body: Vec::new(),
            }
        } else {
            projects(request)
        }
    });

    assert_eq!(
        sites::about(&endpoints(&server.url), None, &[modrinth("a")]).len(),
        1
    );
    assert_eq!(server.requests().len(), 2);
}

fn picture(width: u32, height: u32, format: ImageFormat) -> Vec<u8> {
    let noise = RgbaImage::from_fn(width, height, |x, y| {
        let seed =
            (x.wrapping_mul(2_654_435_761) ^ y.wrapping_mul(40_503)).wrapping_mul(2_246_822_519);
        let [r, g, b, _] = seed.to_le_bytes();
        image::Rgba([r, g, b, 255])
    });
    let mut bytes = Cursor::new(Vec::new());
    DynamicImage::ImageRgba8(noise)
        .write_to(&mut bytes, format)
        .unwrap();
    bytes.into_inner()
}

fn size(png: &[u8]) -> (u32, u32) {
    assert_eq!(image::guess_format(png).unwrap(), ImageFormat::Png);
    let decoded = image::load_from_memory(png).unwrap();
    (decoded.width(), decoded.height())
}

fn hex(bytes: &[u8]) -> String {
    bytes.iter().map(|byte| format!("{byte:02x}")).collect()
}

fn shown(store: &Store, url: &str) -> Option<Vec<u8>> {
    store.fetch(&store.register(url)?)
}

#[test]
fn a_picture_of_another_site_is_not_written() {
    let server = Server::start(|_| ok(picture(32, 32, ImageFormat::Png)));
    let dir = tempfile::tempdir().unwrap();
    let store = Store::new(dir.path());

    assert_eq!(
        size(&shown(&store, &format!("{}/logo.png", server.url)).unwrap()),
        (32, 32)
    );
    assert!(!dir.path().join("images").exists());
}

#[test]
fn a_modrinth_picture_is_kept_under_the_java_name_and_reused() {
    let original = picture(32, 32, ImageFormat::Png);
    let body = original.clone();
    let server = Server::start(move |_| ok(body.clone()));
    let dir = tempfile::tempdir().unwrap();
    let url = format!("{}/data/icon.png", server.url);

    let first = shown(&Store::new(dir.path()).keeping("127.0.0.1"), &url).unwrap();
    let kept = dir
        .path()
        .join("images")
        .join(hex(&Sha256::digest(url.as_bytes())));
    assert_eq!(fs::read(&kept).unwrap(), original);

    let again = shown(&Store::new(dir.path()).keeping("127.0.0.1"), &url).unwrap();
    assert_eq!(first, again);
    assert_eq!(server.requests().len(), 1);
}

#[test]
fn a_large_picture_is_shown_but_not_kept() {
    let large = picture(600, 600, ImageFormat::Png);
    assert!(large.len() > 512 << 10);
    let server = Server::start(move |_| ok(large.clone()));
    let dir = tempfile::tempdir().unwrap();
    let store = Store::new(dir.path()).keeping("127.0.0.1");

    assert_eq!(
        size(&shown(&store, &format!("{}/a.png", server.url)).unwrap()),
        (80, 80)
    );
    assert!(!dir.path().join("images").exists());
}

#[test]
fn an_oversized_or_unreadable_answer_gives_nothing_and_is_not_asked_again() {
    let server = Server::start(|request| match request.path.as_str() {
        "/huge" => {
            let mut huge = picture(32, 32, ImageFormat::Png);
            huge.resize((8 << 20) + 1, 0);
            ok(huge)
        }
        "/text" => ok("not a picture"),
        _ => status(404),
    });
    let dir = tempfile::tempdir().unwrap();
    let store = Store::new(dir.path());

    for path in ["/huge", "/text", "/missing"] {
        let id = store.register(&format!("{}{path}", server.url)).unwrap();
        assert_eq!(store.fetch(&id), None, "{path}");
        assert_eq!(store.fetch(&id), None, "{path}");
    }
    assert_eq!(server.requests().len(), 3);
}

#[test]
fn drawings_and_webp_come_out_as_small_png() {
    let server = Server::start(|request| match request.path.as_str() {
        "/drawing" => ok(
            r#"<?xml version="1.0"?><svg xmlns="http://www.w3.org/2000/svg" width="512" height="256">
            <rect width="512" height="256" fill="red"/></svg>"#,
        ),
        _ => ok(picture(200, 200, ImageFormat::WebP)),
    });
    let dir = tempfile::tempdir().unwrap();
    let store = Store::new(dir.path());

    assert_eq!(
        size(&shown(&store, &format!("{}/drawing", server.url)).unwrap()),
        (80, 40)
    );
    assert_eq!(
        size(&shown(&store, &format!("{}/webp", server.url)).unwrap()),
        (80, 80)
    );
}

#[test]
fn only_safe_addresses_and_registered_ids_are_served() {
    let dir = tempfile::tempdir().unwrap();
    let store = Store::new(dir.path());

    for url in [
        "",
        "http://example.com/a.png",
        "file:///etc/hostname",
        "data:image/png;base64,AA==",
        "nonsense",
    ] {
        assert_eq!(store.register(url), None, "{url}");
    }
    assert!(store.register("https://cdn.modrinth.com/a.png").is_some());
    assert_eq!(store.fetch("nope"), None);
}

#[test]
fn an_own_icon_wins_and_a_drawing_cannot_read_other_files() {
    let dir = tempfile::tempdir().unwrap();
    let other = dir.path().join("secret.png");
    fs::write(&other, picture(16, 16, ImageFormat::Png)).unwrap();
    let own = dir.path().join("grass.svg");
    let drawing = format!(
        r#"<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16"><image href="{}" width="16" height="16"/></svg>"#,
        other.display()
    );
    fs::write(&own, drawing).unwrap();
    let store = Store::new(dir.path()).with_release(&format!("{}/", refused_address()));

    let png = store
        .fetch(&store.register_instance("grass", Some(&own)))
        .unwrap();

    let decoded = image::load_from_memory(&png).unwrap().to_rgba8();
    assert!(decoded.pixels().all(|pixel| pixel[3] == 0));
}

#[test]
fn builtin_icons_come_from_the_release_and_are_kept() {
    let server = Server::start(|request| match request.path.as_str() {
        "/scalable/instances/grass.svg" => ok(
            r#"<svg xmlns="http://www.w3.org/2000/svg" width="16" height="16">
            <rect width="16" height="16" fill="green"/></svg>"#,
        ),
        "/128x128/instances/forge.png" => ok(picture(128, 128, ImageFormat::Png)),
        _ => status(404),
    });
    let dir = tempfile::tempdir().unwrap();
    let release = format!("{}/", server.url);
    let store = Store::new(dir.path()).with_release(&release);

    assert_eq!(
        size(
            &store
                .fetch(&store.register_instance("default", None))
                .unwrap()
        ),
        (80, 80)
    );
    assert_eq!(
        size(&fs::read(dir.path().join("prism-icons/grass.png")).unwrap()),
        (128, 128)
    );
    assert_eq!(
        size(
            &store
                .fetch(&store.register_instance("forge", None))
                .unwrap()
        ),
        (80, 80)
    );
    assert_eq!(store.fetch(&store.register_instance("mine", None)), None);
    assert_eq!(server.requests().len(), 2);

    let later = Store::new(dir.path()).with_release(&release);
    assert!(later.fetch(&later.register_instance("", None)).is_some());
    assert_eq!(server.requests().len(), 2);
}
