use crate::fold;
use crate::instance::Instances;
use serde::Deserialize;
use serde_json::Value;
use std::collections::{BTreeSet, HashMap};
use std::fs;
use std::path::Path;

/// One section of the instance list; the id is that of a subgroup, empty for a group.
#[derive(Debug, Clone, PartialEq, Eq)]
pub struct GroupView {
    pub name: String,
    pub color: String,
    pub icon: String,
    pub instances: Vec<String>,
    pub subgroups: Vec<GroupView>,
    pub id: String,
}

#[derive(Default, Deserialize)]
#[serde(default)]
struct Own {
    styles: HashMap<String, Style>,
    subgroups: Vec<Sub>,
    member: HashMap<String, String>,
    moves: HashMap<String, Move>,
    created: Vec<String>,
}

#[derive(Default, Deserialize)]
#[serde(default)]
struct Style {
    color: String,
    icon: String,
}

#[derive(Default, Deserialize)]
#[serde(default)]
struct Sub {
    id: String,
    parent: String,
    name: String,
    color: String,
    icon: String,
}

#[derive(Default, Deserialize)]
#[serde(default)]
struct Move {
    from: String,
    to: String,
}

/// Arranges instance folders in Prism's groups and our subgroups, ungrouped ones last. Nothing is written.
pub fn arrange(instances: &Instances, data_root: &Path, folders: &[String]) -> Vec<GroupView> {
    let own: Own = fs::read_to_string(data_root.join("instance-groups.json"))
        .ok()
        .and_then(|text| serde_json::from_str(&text).ok())
        .unwrap_or_default();
    let prism = match instances.folder().parent().and_then(prism_groups) {
        Some(mut prism) => {
            // A move Prism has not taken yet is what the user last asked for.
            for (folder, wanted) in &own.moves {
                if prism.get(folder).map_or("", String::as_str) == wanted.from {
                    prism.insert(folder.clone(), wanted.to.clone());
                }
            }
            prism
        }
        None => HashMap::new(),
    };
    let group_of = |folder: &String| prism.get(folder).map_or("", String::as_str);
    let names: BTreeSet<(Vec<char>, &str)> = folders
        .iter()
        .map(group_of)
        .chain(own.created.iter().map(String::as_str))
        .chain(own.subgroups.iter().map(|sub| sub.parent.as_str()))
        .map(|name| (fold(name), name))
        .collect();
    let (ungrouped, grouped): (Vec<&str>, Vec<&str>) = names
        .into_iter()
        .map(|(_, name)| name)
        .partition(|name| name.is_empty());
    grouped
        .into_iter()
        .chain(ungrouped)
        .map(|group| {
            let inside: Vec<&String> = folders
                .iter()
                .filter(|folder| group_of(folder) == group)
                .collect();
            let mut subs: Vec<&Sub> = own
                .subgroups
                .iter()
                .filter(|sub| !group.is_empty() && sub.parent == group)
                .collect();
            subs.sort_by_cached_key(|sub| fold(&sub.name));
            let member = |folder: &String| own.member.get(folder).map(String::as_str);
            let loose = inside
                .iter()
                .filter(|folder| !subs.iter().any(|sub| member(folder) == Some(&sub.id)))
                .map(|folder| folder.to_string())
                .collect();
            let subgroups = subs
                .iter()
                .map(|sub| GroupView {
                    name: sub.name.clone(),
                    color: sub.color.clone(),
                    icon: sub.icon.clone(),
                    instances: inside
                        .iter()
                        .filter(|folder| member(folder) == Some(&sub.id))
                        .map(|folder| folder.to_string())
                        .collect(),
                    subgroups: Vec::new(),
                    id: sub.id.clone(),
                })
                .collect();
            let style = own.styles.get(group);
            GroupView {
                name: group.to_string(),
                color: style.map(|s| s.color.clone()).unwrap_or_default(),
                icon: style.map(|s| s.icon.clone()).unwrap_or_default(),
                instances: loose,
                subgroups,
                id: String::new(),
            }
        })
        .collect()
}

// The group of each instance folder that has one; nothing for a file that cannot be understood.
fn prism_groups(data_folder: &Path) -> Option<HashMap<String, String>> {
    let usual = data_folder.join("instgroups.json");
    let older = data_folder.join("instances").join("instgroups.json");
    // Older versions of Prism kept the file beside the instances.
    let file = if !usual.exists() && older.exists() {
        older
    } else {
        usual
    };
    if !file.exists() {
        return Some(HashMap::new());
    }
    let whole: Value = serde_json::from_str(&fs::read_to_string(file).ok()?).ok()?;
    let version = whole.get("formatVersion")?;
    if version.as_str() != Some("1") && version.as_i64() != Some(1) {
        return None;
    }
    let mut found = HashMap::new();
    for (name, group) in whole.get("groups")?.as_object()? {
        for folder in group.get("instances")?.as_array()? {
            found.insert(folder.as_str()?.to_string(), name.clone());
        }
    }
    Some(found)
}
