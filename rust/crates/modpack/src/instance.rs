use crate::{fold, prism_ini};
use crows_core::dirs::Os;
use serde_json::Value;
use std::collections::HashMap;
use std::fs;
use std::io::{self, ErrorKind};
use std::path::{Path, PathBuf};

const PICTURES: [&str; 6] = ["png", "svg", "webp", "jpg", "jpeg", "gif"];
const PENDING: &str = ".new-";

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum ContentKind {
    Mod,
    ResourcePack,
    Shader,
}

impl ContentKind {
    pub const ALL: [ContentKind; 3] = [
        ContentKind::Mod,
        ContentKind::ResourcePack,
        ContentKind::Shader,
    ];

    pub fn folder(self) -> &'static str {
        match self {
            ContentKind::Mod => "mods",
            ContentKind::ResourcePack => "resourcepacks",
            ContentKind::Shader => "shaderpacks",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum Loader {
    Fabric,
    Forge,
    NeoForge,
    Quilt,
}

impl Loader {
    const ALL: [Loader; 4] = [
        Loader::Fabric,
        Loader::Forge,
        Loader::NeoForge,
        Loader::Quilt,
    ];

    pub fn uid(self) -> &'static str {
        match self {
            Loader::Fabric => "net.fabricmc.fabric-loader",
            Loader::Forge => "net.minecraftforge",
            Loader::NeoForge => "net.neoforged",
            Loader::Quilt => "org.quiltmc.quilt-loader",
        }
    }

    pub fn id(self) -> &'static str {
        match self {
            Loader::Fabric => "fabric",
            Loader::Forge => "forge",
            Loader::NeoForge => "neoforge",
            Loader::Quilt => "quilt",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Instance {
    pub root: PathBuf,
    pub name: String,
    pub icon_key: String,
    pub minecraft: String,
    pub loader: Option<Loader>,
    pub loader_version: String,
}

impl Instance {
    pub fn game_dir(&self) -> PathBuf {
        let plain = self.root.join("minecraft");
        let hidden = self.root.join(".minecraft");
        if hidden.is_dir() && !plain.is_dir() {
            hidden
        } else {
            plain
        }
    }

    pub fn folder(&self, kind: ContentKind) -> PathBuf {
        self.game_dir().join(kind.folder())
    }

    fn read(root: PathBuf) -> Instance {
        let config = prism_ini::read(&root.join("instance.cfg")).unwrap_or_default();
        let folder = root
            .file_name()
            .unwrap_or_default()
            .to_string_lossy()
            .into_owned();
        let name = config.get("name").cloned().unwrap_or(folder);
        let icon_key = config
            .get("iconKey")
            .cloned()
            .unwrap_or_else(|| "default".to_string());
        let (minecraft, loader, loader_version) = components(&root).unwrap_or_default();
        Instance {
            root,
            name,
            icon_key,
            minecraft,
            loader,
            loader_version,
        }
    }
}

fn components(root: &Path) -> Option<(String, Option<Loader>, String)> {
    let pack: Value =
        serde_json::from_str(&fs::read_to_string(root.join("mmc-pack.json")).ok()?).ok()?;
    let mut minecraft = String::new();
    let mut loader = None;
    let mut loader_version = String::new();
    for component in pack.get("components")?.as_array()? {
        let uid = component.get("uid")?.as_str()?;
        let version = match component.get("version") {
            Some(version) => version.as_str()?,
            None => "",
        };
        if uid == "net.minecraft" {
            minecraft = version.to_string();
        }
        if let Some(known) = Loader::ALL.into_iter().find(|l| l.uid() == uid) {
            loader = Some(known);
            loader_version = version.to_string();
        }
    }
    Some((minecraft, loader, loader_version))
}

pub struct Instances {
    folder: PathBuf,
    own: PathBuf,
}

impl Instances {
    /// `own` is the instance this program runs from, which is left out of the list.
    pub fn new(folder: impl Into<PathBuf>, own: impl Into<PathBuf>) -> Instances {
        Instances {
            folder: folder.into(),
            own: own.into(),
        }
    }

    pub fn locate(env: &HashMap<String, String>, os: Os, home: &Path) -> PathBuf {
        let set = |name: &str| env.get(name).filter(|value| !value.trim().is_empty());
        if let Some(parent) = set("INST_DIR").and_then(|own| Path::new(own).parent()) {
            return parent.to_path_buf();
        }
        let (variable, usual) = match os {
            Os::Windows => ("APPDATA", "AppData/Roaming"),
            Os::Linux => ("XDG_DATA_HOME", ".local/share"),
        };
        set(variable)
            .map_or_else(|| home.join(usual), PathBuf::from)
            .join("PrismLauncher/instances")
    }

    pub fn folder(&self) -> &Path {
        &self.folder
    }

    pub fn list(&self) -> io::Result<Vec<Instance>> {
        let entries = match fs::read_dir(&self.folder) {
            Ok(entries) => entries,
            Err(error)
                if matches!(error.kind(), ErrorKind::NotFound | ErrorKind::NotADirectory) =>
            {
                return Ok(Vec::new());
            }
            Err(error) => return Err(error),
        };
        let own = fs::canonicalize(&self.own).ok();
        let mut found = Vec::new();
        for entry in entries {
            let root = entry?.path();
            let pending = root
                .file_name()
                .is_some_and(|n| n.to_string_lossy().starts_with(PENDING));
            let is_own = own.is_some() && fs::canonicalize(&root).ok() == own;
            if root.join("instance.cfg").is_file() && !pending && !is_own {
                found.push(Instance::read(root));
            }
        }
        found.sort_by_cached_key(|instance| fold(&instance.name));
        Ok(found)
    }

    /// The user's own icon file for the instance, when Prism has one.
    pub fn icon(&self, instance: &Instance) -> Option<PathBuf> {
        let key = &instance.icon_key;
        if key.contains(['/', '\\']) {
            return None;
        }
        let icons = self.folder.parent()?.join("icons");
        PICTURES
            .iter()
            .map(|extension| icons.join(format!("{key}.{extension}")))
            .find(|file| file.is_file())
    }
}
