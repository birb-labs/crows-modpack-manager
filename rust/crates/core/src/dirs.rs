use crate::version::Version;
use std::collections::HashMap;
use std::path::{Path, PathBuf};

const NAME: &str = "crows-modpack-manager";

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Os {
    Linux,
    Windows,
}

impl Os {
    pub fn current() -> Os {
        if cfg!(windows) {
            Os::Windows
        } else {
            Os::Linux
        }
    }

    pub fn id(self) -> &'static str {
        match self {
            Os::Linux => "linux",
            Os::Windows => "windows",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct DataDirs {
    root: PathBuf,
}

impl DataDirs {
    pub fn new(root: impl Into<PathBuf>) -> DataDirs {
        DataDirs { root: root.into() }
    }

    pub fn resolve(env: &HashMap<String, String>, os: Os, home: &Path) -> DataDirs {
        let set = |name: &str| env.get(name).filter(|value| !value.trim().is_empty());
        if let Some(own) = set("CROWS_HOME") {
            return DataDirs::new(own);
        }
        let (variable, usual) = match os {
            Os::Windows => ("APPDATA", "AppData/Roaming"),
            Os::Linux => ("XDG_DATA_HOME", ".local/share"),
        };
        DataDirs::new(
            set(variable)
                .map_or_else(|| home.join(usual), PathBuf::from)
                .join(NAME),
        )
    }

    pub fn root(&self) -> &Path {
        &self.root
    }

    pub fn settings(&self) -> PathBuf {
        self.root.join("settings.properties")
    }

    pub fn state(&self) -> PathBuf {
        self.root.join("state.properties")
    }

    pub fn versions(&self) -> PathBuf {
        self.root.join("versions")
    }

    pub fn version(&self, version: &Version) -> PathBuf {
        self.versions().join(version.to_string())
    }

    pub fn logs(&self) -> PathBuf {
        self.root.join("logs")
    }
}
