use crows_modpack::groups::{self, GroupView};
use crows_modpack::images::Store;
use crows_modpack::instance::{ContentKind, Instance, Instances, Loader};
use crows_modpack::library;
use crows_modpack::mod_record::{ProjectRef, Source};
use serde::Serialize;
use std::collections::HashMap;
use std::io;
use std::path::PathBuf;
use std::sync::{Mutex, PoisonError};

#[derive(Serialize)]
pub struct Card {
    pub folder: String,
    pub name: String,
    pub version: String,
    /// -1 when the folder cannot be read.
    pub mods: i64,
    pub icon: String,
}

#[derive(Serialize)]
pub struct Group {
    pub name: String,
    pub color: String,
    pub icon: String,
    pub id: String,
    pub instances: Vec<Card>,
    pub subgroups: Vec<Group>,
}

#[derive(Serialize)]
#[serde(rename_all = "camelCase")]
pub struct Item {
    pub key: String,
    pub name: String,
    pub file_name: String,
    pub version: String,
    pub enabled: bool,
}

/// Item keys with the projects the sites may know more about.
pub type Lookups = Vec<(String, ProjectRef)>;

/// The instances of this computer, as the window shows them.
pub struct Shelf {
    instances: Instances,
    data: PathBuf,
    pub images: Store,
    // Only what was listed can be opened.
    listed: Mutex<HashMap<String, Instance>>,
}

impl Shelf {
    pub fn new(instances: Instances, data: PathBuf) -> Shelf {
        let images = Store::new(&data);
        Shelf {
            instances,
            data,
            images,
            listed: Mutex::default(),
        }
    }

    pub fn instances(&self) -> io::Result<Vec<Group>> {
        let found: HashMap<String, Instance> = self
            .instances
            .list()?
            .into_iter()
            .filter_map(|instance| {
                Some((instance.root.file_name()?.to_str()?.to_string(), instance))
            })
            .collect();
        let mut folders: Vec<(&String, &Instance)> = found.iter().collect();
        folders.sort_by_cached_key(|(folder, instance)| {
            (instance.name.to_lowercase(), folder.to_string())
        });
        let folders: Vec<String> = folders
            .into_iter()
            .map(|(folder, _)| folder.clone())
            .collect();
        let groups = groups::arrange(&self.instances, &self.data, &folders)
            .into_iter()
            .map(|view| self.group(view, &found))
            .collect();
        *self.listed.lock().unwrap_or_else(PoisonError::into_inner) = found;
        Ok(groups)
    }

    /// The mods of a listed instance, with those the sites may know more about.
    pub fn installed(&self, folder: &str) -> Result<(Vec<Item>, Lookups), String> {
        let instance = self
            .listed
            .lock()
            .unwrap_or_else(PoisonError::into_inner)
            .get(folder)
            .cloned()
            .ok_or_else(|| "unknown instance".to_string())?;
        let found =
            library::list(&instance, ContentKind::Mod).map_err(|error| error.to_string())?;
        let mut records = Vec::new();
        let items = found
            .into_iter()
            .map(|installed| {
                let key = installed
                    .file
                    .file_name()
                    .unwrap_or_default()
                    .to_string_lossy()
                    .into_owned();
                if let Some(record) = installed
                    .record
                    .as_ref()
                    .filter(|r| r.source() != Source::None)
                {
                    records.push((key.clone(), record.project_ref()));
                }
                Item {
                    name: installed.title(),
                    file_name: installed.filename(),
                    version: installed
                        .record
                        .as_ref()
                        .map(|r| r.version_number())
                        .unwrap_or_default(),
                    enabled: installed.enabled,
                    key,
                }
            })
            .collect();
        Ok((items, records))
    }

    fn group(&self, view: GroupView, found: &HashMap<String, Instance>) -> Group {
        Group {
            name: view.name,
            color: view.color,
            icon: view.icon,
            id: view.id,
            instances: view
                .instances
                .iter()
                .filter_map(|folder| Some(self.card(folder, found.get(folder)?)))
                .collect(),
            subgroups: view
                .subgroups
                .into_iter()
                .map(|sub| self.group(sub, found))
                .collect(),
        }
    }

    fn card(&self, folder: &str, instance: &Instance) -> Card {
        let loader = match instance.loader {
            Some(Loader::Fabric) => " Fabric",
            Some(Loader::Forge) => " Forge",
            Some(Loader::NeoForge) => " NeoForge",
            Some(Loader::Quilt) => " Quilt",
            None => "",
        };
        let own = self.instances.icon(instance);
        Card {
            folder: folder.to_string(),
            name: instance.name.clone(),
            version: format!("{}{loader}", instance.minecraft),
            mods: library::count(instance, ContentKind::Mod).map_or(-1, |count| count as i64),
            icon: self
                .images
                .register_instance(&instance.icon_key, own.as_deref()),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::fs;
    use std::path::Path;

    fn instance(folder: &Path, name: &str, mods: &[&str]) {
        let root = folder.join(name);
        fs::create_dir_all(root.join("minecraft/mods/.index")).unwrap();
        fs::write(
            root.join("instance.cfg"),
            format!("[General]\nname={name} pack\n"),
        )
        .unwrap();
        fs::write(
            root.join("mmc-pack.json"),
            r#"{"components":[{"uid":"net.minecraft","version":"1.20.1"},
                {"uid":"net.minecraftforge","version":"47.2.0"}],"formatVersion":1}"#,
        )
        .unwrap();
        for file in mods {
            fs::write(root.join("minecraft/mods").join(file), "jar").unwrap();
        }
    }

    fn shelf(dir: &Path) -> Shelf {
        let instances = dir.join("instances");
        instance(
            &instances,
            "Sky Block",
            &["b.jar", "a.jar.disabled", "notes.txt"],
        );
        instance(&instances, "own", &[]);
        fs::write(
            instances.join("Sky Block/minecraft/mods/.index/b.pw.toml"),
            "name = 'Better'\nfilename = 'b.jar'\nx-prismlauncher-version-number = '2.0'\n\
             [update.modrinth]\nmod-id = 'abc'\nversion = 'v'\n",
        )
        .unwrap();
        Shelf::new(
            Instances::new(&instances, instances.join("own")),
            dir.join("data"),
        )
    }

    #[test]
    fn lists_each_instance_with_its_version_and_mod_count() {
        let dir = tempfile::tempdir().unwrap();

        let groups = shelf(dir.path()).instances().unwrap();

        assert_eq!(groups.len(), 1);
        assert_eq!(groups[0].name, "");
        let cards = &groups[0].instances;
        assert_eq!(cards.len(), 1, "its own instance is left out");
        assert_eq!(cards[0].folder, "Sky Block");
        assert_eq!(cards[0].name, "Sky Block pack");
        assert_eq!(cards[0].version, "1.20.1 Forge");
        assert_eq!(cards[0].mods, 2);
        assert!(!cards[0].icon.is_empty());
    }

    #[test]
    fn lists_what_is_installed_and_what_to_look_up() {
        let dir = tempfile::tempdir().unwrap();
        let shelf = shelf(dir.path());
        shelf.instances().unwrap();

        let (items, records) = shelf.installed("Sky Block").unwrap();

        let shown: Vec<_> = items
            .iter()
            .map(|i| {
                (
                    i.key.as_str(),
                    i.name.as_str(),
                    i.file_name.as_str(),
                    i.version.as_str(),
                    i.enabled,
                )
            })
            .collect();
        assert_eq!(
            shown,
            [
                ("a.jar.disabled", "a.jar", "a.jar", "", false),
                ("b.jar", "Better", "b.jar", "2.0", true)
            ]
        );
        assert_eq!(records.len(), 1);
        assert_eq!(records[0].0, "b.jar");
        assert_eq!(records[0].1.id, "abc");
    }

    #[test]
    fn only_a_listed_folder_can_be_opened() {
        let dir = tempfile::tempdir().unwrap();
        let shelf = shelf(dir.path());
        assert!(
            shelf.installed("Sky Block").is_err(),
            "nothing was listed yet"
        );
        shelf.instances().unwrap();

        for folder in ["..", "../data", "Sky Block/../own", "own", "missing", ""] {
            assert!(shelf.installed(folder).is_err(), "{folder}");
        }
    }
}
