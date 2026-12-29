use crate::fold;
use crate::instance::{ContentKind, Instance};
use crate::mod_record::ModRecord;
use std::collections::HashMap;
use std::fs;
use std::io::{self, ErrorKind};
use std::path::{Path, PathBuf};

pub const DISABLED: &str = ".disabled";

/// A mod, resource pack or shader found in an instance.
#[derive(Debug, Clone)]
pub struct Installed {
    pub file: PathBuf,
    pub enabled: bool,
    pub directory: bool,
    pub record: Option<ModRecord>,
    pub record_file: Option<PathBuf>,
}

impl Installed {
    /// The name the file has when enabled.
    pub fn filename(&self) -> String {
        let name = file_name(&self.file);
        match name.strip_suffix(DISABLED) {
            Some(real) if !self.enabled => real.to_string(),
            _ => name,
        }
    }

    pub fn title(&self) -> String {
        self.record
            .as_ref()
            .map(ModRecord::name)
            .filter(|name| !name.trim().is_empty())
            .unwrap_or_else(|| self.filename())
    }
}

fn file_name(file: &Path) -> String {
    file.file_name()
        .unwrap_or_default()
        .to_string_lossy()
        .into_owned()
}

pub fn list(instance: &Instance, kind: ContentKind) -> io::Result<Vec<Installed>> {
    let records = records(&instance.folder(kind).join(".index"))?;
    let mut found = Vec::new();
    for (file, name, directory) in content(instance, kind)? {
        let enabled = !name.ends_with(DISABLED);
        let record = records.get(name.strip_suffix(DISABLED).unwrap_or(&name));
        found.push(Installed {
            file,
            enabled,
            directory,
            record: record.map(|(_, content)| content.clone()),
            record_file: record.map(|(path, _)| path.clone()),
        });
    }
    found.sort_by_cached_key(|item| fold(&item.title()));
    Ok(found)
}

/// How many the list would have, without reading where each came from.
pub fn count(instance: &Instance, kind: ContentKind) -> io::Result<usize> {
    Ok(content(instance, kind)?.len())
}

fn content(instance: &Instance, kind: ContentKind) -> io::Result<Vec<(PathBuf, String, bool)>> {
    let files = entries(&instance.folder(kind))?.into_iter().map(|file| {
        let name = file_name(&file);
        let directory = file.is_dir();
        (file, name, directory)
    });
    Ok(files
        .filter(|(_, name, directory)| !name.starts_with('.') && belongs(name, *directory, kind))
        .collect())
}

fn entries(folder: &Path) -> io::Result<Vec<PathBuf>> {
    match fs::read_dir(folder) {
        Ok(entries) => entries.map(|entry| Ok(entry?.path())).collect(),
        Err(error) if matches!(error.kind(), ErrorKind::NotFound | ErrorKind::NotADirectory) => {
            Ok(Vec::new())
        }
        Err(error) => Err(error),
    }
}

fn belongs(name: &str, directory: bool, kind: ContentKind) -> bool {
    if directory {
        return kind != ContentKind::Mod;
    }
    let name = name.strip_suffix(DISABLED).unwrap_or(name).to_lowercase();
    name.ends_with(if kind == ContentKind::Mod {
        ".jar"
    } else {
        ".zip"
    })
}

fn records(index: &Path) -> io::Result<HashMap<String, (PathBuf, ModRecord)>> {
    let mut files = entries(index)?;
    files.retain(|file| file_name(file).ends_with(".pw.toml"));
    files.sort();
    let mut records = HashMap::new();
    for file in files {
        if let Some(content) = ModRecord::read(&file) {
            records.entry(content.filename()).or_insert((file, content));
        }
    }
    Ok(records)
}
