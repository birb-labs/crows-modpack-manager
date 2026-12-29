use crate::web;
use image::{DynamicImage, ImageFormat, ImageReader, Limits};
use reqwest::Url;
use resvg::{tiny_skia, usvg};
use sha2::{Digest, Sha256};
use std::collections::HashMap;
use std::fs;
use std::io::{self, Cursor, Write};
use std::path::{Path, PathBuf};
use std::sync::{Mutex, MutexGuard, PoisonError};
use std::time::{Duration, Instant};

pub const RELEASE: &str = "https://raw.githubusercontent.com/PrismLauncher/PrismLauncher/12.0.0/launcher/resources/multimc/";
const BUILTIN: [&str; 32] = [
    "modrinth",
    "chicken",
    "creeper",
    "enderpearl",
    "ftb_logo",
    "flame",
    "gear",
    "herobrine",
    "magitech",
    "meat",
    "netherstar",
    "skeleton",
    "squarecreeper",
    "steve",
    "diamond",
    "dirt",
    "grass",
    "brick",
    "gold",
    "iron",
    "planks",
    "stone",
    "tnt",
    "enderman",
    "fox",
    "bee",
    "prismlauncher",
    "quiltmc",
    "fabricmc",
    "neoforged",
    "forge",
    "liteloader",
];
// These have no drawing, only a picture.
const RASTER: [&str; 2] = ["forge", "liteloader"];
const MOST_BYTES: usize = 8 << 20;
// Icons fit; anything larger would only fill the disk.
const KEPT_ON_DISK: usize = 512 << 10;
const MOST_BUILTIN_BYTES: usize = 1 << 20;
const MOST_OWN_BYTES: u64 = 4 << 20;
const MOST_PIXELS: u32 = 8192;
const KEPT: usize = 1000;
const RETRY: Duration = Duration::from_secs(60);
const SHOWN: u32 = 80;
const DRAWN: u32 = 128;

#[derive(Clone)]
enum Origin {
    Web(String),
    Own(PathBuf),
    Builtin(String),
}

#[derive(Default)]
struct Memory {
    origins: HashMap<String, Origin>,
    kept: HashMap<String, (u64, Vec<u8>)>,
    // Without a time to try again, the failure stands while the program is open.
    failed: HashMap<String, Option<Instant>>,
    used: u64,
}

/// The pictures the window may show, each known by an id so that it cannot ask for anything else.
pub struct Store {
    root: PathBuf,
    keep_host: String,
    release: String,
    memory: Mutex<Memory>,
}

impl Store {
    pub fn new(data_root: &Path) -> Store {
        Store {
            root: data_root.to_path_buf(),
            // CurseForge's terms do not allow keeping its pictures.
            keep_host: "cdn.modrinth.com".to_string(),
            release: RELEASE.to_string(),
            memory: Mutex::default(),
        }
    }

    pub fn keeping(mut self, host: &str) -> Store {
        self.keep_host = host.to_string();
        self
    }

    pub fn with_release(mut self, url: &str) -> Store {
        self.release = url.to_string();
        self
    }

    pub fn register(&self, url: &str) -> Option<String> {
        let parsed = Url::parse(url).ok()?;
        let local = parsed.scheme() == "http" && parsed.host_str() == Some("127.0.0.1");
        let secure = parsed.scheme() == "https" && parsed.host_str().is_some();
        (local || secure).then(|| self.remember("web", url, Origin::Web(url.to_string())))
    }

    /// The user's own file wins over the icon built into Prism.
    pub fn register_instance(&self, key: &str, own_file: Option<&Path>) -> String {
        match own_file {
            Some(file) => self.remember(
                "own",
                &file.to_string_lossy(),
                Origin::Own(file.to_path_buf()),
            ),
            None => {
                let name = if key.is_empty() || key == "default" {
                    "grass"
                } else {
                    key
                };
                self.remember("builtin", name, Origin::Builtin(name.to_string()))
            }
        }
    }

    /// The picture as a small PNG; nothing when it cannot be had.
    pub fn fetch(&self, id: &str) -> Option<Vec<u8>> {
        let origin = {
            let mut memory = self.memory();
            memory.used += 1;
            let used = memory.used;
            if let Some(kept) = memory.kept.get_mut(id) {
                kept.0 = used;
                return Some(kept.1.clone());
            }
            if memory
                .failed
                .get(id)
                .is_some_and(|retry| retry.is_none_or(|at| Instant::now() < at))
            {
                return None;
            }
            memory.origins.get(id)?.clone()
        };
        let found = match &origin {
            Origin::Web(url) => self.web(url),
            Origin::Own(file) => own(file),
            Origin::Builtin(name) => self.builtin(name),
        };
        let mut memory = self.memory();
        match found {
            Some(png) => {
                memory.failed.remove(id);
                let used = memory.used;
                memory.kept.insert(id.to_string(), (used, png.clone()));
                if memory.kept.len() > KEPT {
                    let oldest = memory
                        .kept
                        .iter()
                        .min_by_key(|(_, (used, _))| *used)
                        .map(|(id, _)| id.clone());
                    if let Some(oldest) = oldest {
                        memory.kept.remove(&oldest);
                    }
                }
                Some(png)
            }
            None => {
                let retry = (!matches!(origin, Origin::Builtin(_))).then(|| Instant::now() + RETRY);
                memory.failed.insert(id.to_string(), retry);
                None
            }
        }
    }

    fn memory(&self) -> MutexGuard<'_, Memory> {
        self.memory.lock().unwrap_or_else(PoisonError::into_inner)
    }

    fn remember(&self, kind: &str, name: &str, origin: Origin) -> String {
        let id = hex(&format!("{kind}:{name}"));
        self.memory().origins.insert(id.clone(), origin);
        id
    }

    fn web(&self, url: &str) -> Option<Vec<u8>> {
        let keepable =
            Url::parse(url).is_ok_and(|parsed| parsed.host_str() == Some(self.keep_host.as_str()));
        let file = keepable.then(|| self.root.join("images").join(hex(url)));
        if let Some(png) = file
            .as_ref()
            .and_then(|file| thumbnail(&fs::read(file).ok()?))
        {
            return Some(png);
        }
        let bytes = web::download(url, MOST_BYTES)?;
        let png = thumbnail(&bytes)?;
        if let Some(file) = file
            && bytes.len() <= KEPT_ON_DISK
        {
            // The picture is shown even when it cannot be kept.
            let _ = keep(&file, &bytes);
        }
        Some(png)
    }

    fn builtin(&self, name: &str) -> Option<Vec<u8>> {
        if !BUILTIN.contains(&name) {
            return None;
        }
        let file = self.root.join("prism-icons").join(format!("{name}.png"));
        if file.is_file() {
            return thumbnail(&fs::read(file).ok()?);
        }
        let path = if RASTER.contains(&name) {
            format!("128x128/instances/{name}.png")
        } else {
            format!("scalable/instances/{name}.svg")
        };
        let bytes = web::download(&format!("{}{path}", self.release), MOST_BUILTIN_BYTES)?;
        let picture = if is_svg(&bytes) {
            drawn(&bytes, DRAWN)?
        } else {
            bytes
        };
        let png = thumbnail(&picture)?;
        let _ = keep(&file, &picture);
        Some(png)
    }
}

fn own(file: &Path) -> Option<Vec<u8>> {
    if fs::metadata(file).ok()?.len() > MOST_OWN_BYTES {
        return None;
    }
    thumbnail(&fs::read(file).ok()?)
}

fn hex(text: &str) -> String {
    Sha256::digest(text.as_bytes())
        .iter()
        .map(|byte| format!("{byte:02x}"))
        .collect()
}

fn keep(file: &Path, bytes: &[u8]) -> io::Result<()> {
    let folder = file.parent().ok_or(io::ErrorKind::InvalidInput)?;
    fs::create_dir_all(folder)?;
    let temporary = folder.join(format!(
        "image{}-{:?}.tmp",
        std::process::id(),
        std::thread::current().id()
    ));
    let written = fs::File::create(&temporary)
        .and_then(|mut out| out.write_all(bytes))
        .and_then(|()| fs::rename(&temporary, file));
    if written.is_err() {
        let _ = fs::remove_file(&temporary);
    }
    written
}

fn is_svg(bytes: &[u8]) -> bool {
    let start = String::from_utf8_lossy(&bytes[..bytes.len().min(4096)]).replace('\u{feff}', "");
    let start = start.trim_start();
    start.starts_with('<') && start.contains("<svg")
}

fn thumbnail(bytes: &[u8]) -> Option<Vec<u8>> {
    if is_svg(bytes) {
        return drawn(bytes, SHOWN);
    }
    let mut reader = ImageReader::new(Cursor::new(bytes))
        .with_guessed_format()
        .ok()?;
    let mut limits = Limits::default();
    limits.max_image_width = Some(MOST_PIXELS);
    limits.max_image_height = Some(MOST_PIXELS);
    reader.limits(limits);
    let mut picture = reader.decode().ok()?;
    if picture.width() > SHOWN || picture.height() > SHOWN {
        picture = picture.thumbnail(SHOWN, SHOWN);
    }
    png(&DynamicImage::ImageRgba8(picture.into_rgba8()))
}

fn png(picture: &DynamicImage) -> Option<Vec<u8>> {
    let mut bytes = Cursor::new(Vec::new());
    picture.write_to(&mut bytes, ImageFormat::Png).ok()?;
    Some(bytes.into_inner())
}

// Linked files are ignored, so a drawing cannot show what else is on the disk.
fn drawn(bytes: &[u8], side: u32) -> Option<Vec<u8>> {
    let tree = usvg::Tree::from_data_nested(
        bytes,
        &usvg::Options::default(),
        &usvg::Resolvers::default(),
    )
    .ok()?;
    let size = tree.size();
    let scale = side as f32 / size.width().max(size.height());
    let fit = |length: f32| ((length * scale).round() as u32).clamp(1, side);
    let mut pixmap = tiny_skia::Pixmap::new(fit(size.width()), fit(size.height()))?;
    resvg::render(
        &tree,
        tiny_skia::Transform::from_scale(scale, scale),
        &mut pixmap.as_mut(),
    );
    pixmap.encode_png().ok()
}
