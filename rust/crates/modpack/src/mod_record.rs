use std::fs;
use std::path::Path;
use toml::{Table, Value};

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum Source {
    Modrinth,
    CurseForge,
    None,
}

#[derive(Debug, Clone, PartialEq, Eq, Hash)]
pub struct ProjectRef {
    pub source: Source,
    pub id: String,
}

/// Prism's record of where an installed file came from.
#[derive(Debug, Clone)]
pub struct ModRecord {
    table: Table,
    slug: String,
}

impl ModRecord {
    pub fn parse(text: &str, slug: &str) -> Option<ModRecord> {
        let table: Table = toml::from_str(text).ok()?;
        let named = table
            .get("filename")
            .and_then(Value::as_str)
            .is_some_and(|name| !name.is_empty());
        named.then(|| ModRecord {
            table,
            slug: slug.to_string(),
        })
    }

    pub fn read(file: &Path) -> Option<ModRecord> {
        let name = file.file_name()?.to_string_lossy();
        let slug = name.strip_suffix(".pw.toml").unwrap_or(&name);
        ModRecord::parse(&fs::read_to_string(file).ok()?, slug)
    }

    pub fn slug(&self) -> &str {
        &self.slug
    }

    pub fn name(&self) -> String {
        self.text(&["name"])
    }

    pub fn filename(&self) -> String {
        self.text(&["filename"])
    }

    pub fn version_number(&self) -> String {
        self.text(&["x-prismlauncher-version-number"])
    }

    pub fn release_type(&self) -> String {
        self.text(&["x-prismlauncher-release-type"])
    }

    pub fn source(&self) -> Source {
        match self.get(&["update"]).and_then(Value::as_table) {
            Some(update) if update.contains_key("modrinth") => Source::Modrinth,
            Some(update) if update.contains_key("curseforge") => Source::CurseForge,
            _ => Source::None,
        }
    }

    pub fn project_id(&self) -> String {
        match self.source() {
            Source::CurseForge => self.text(&["update", "curseforge", "project-id"]),
            _ => self.text(&["update", "modrinth", "mod-id"]),
        }
    }

    pub fn version_id(&self) -> String {
        match self.source() {
            Source::CurseForge => self.text(&["update", "curseforge", "file-id"]),
            _ => self.text(&["update", "modrinth", "version"]),
        }
    }

    pub fn project_ref(&self) -> ProjectRef {
        ProjectRef {
            source: self.source(),
            id: self.project_id(),
        }
    }

    pub fn locked(&self) -> bool {
        self.get(&["x-prismlauncher-lock-update"])
            .and_then(Value::as_bool)
            == Some(true)
    }

    pub fn loaders(&self) -> Vec<String> {
        self.texts("x-prismlauncher-loaders")
    }

    pub fn game_versions(&self) -> Vec<String> {
        self.texts("x-prismlauncher-mc-versions")
    }

    pub fn side(&self) -> String {
        self.text(&["side"])
    }

    pub fn required_projects(&self) -> Vec<String> {
        self.get(&["x-prismlauncher-dependencies"])
            .and_then(Value::as_array)
            .into_iter()
            .flatten()
            .filter(|entry| entry.get("type").and_then(Value::as_str) == Some("REQUIRED"))
            .map(|entry| entry.get("addonId").map(plain).unwrap_or_default())
            .collect()
    }

    fn get(&self, path: &[&str]) -> Option<&Value> {
        let (first, rest) = path.split_first()?;
        rest.iter()
            .try_fold(self.table.get(*first)?, |value, key| value.get(*key))
    }

    fn text(&self, path: &[&str]) -> String {
        self.get(path).map(plain).unwrap_or_default()
    }

    fn texts(&self, key: &str) -> Vec<String> {
        self.get(&[key])
            .and_then(Value::as_array)
            .into_iter()
            .flatten()
            .map(plain)
            .collect()
    }
}

fn plain(value: &Value) -> String {
    value
        .as_str()
        .map_or_else(|| value.to_string(), str::to_string)
}
