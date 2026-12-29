use crows_core::dirs::Os;
use crows_modpack::groups::{self, GroupView};
use crows_modpack::instance::{ContentKind, Instance, Instances, Loader};
use crows_modpack::library::{self, Installed};
use crows_modpack::mod_record::{ModRecord, Source};
use crows_modpack::prism_ini;
use std::collections::{BTreeMap, HashMap};
use std::fs;
use std::path::{Path, PathBuf};

const FORGE_PACK: &str = r#"{"components": [
  {"cachedName": "LWJGL 3", "dependencyOnly": true, "uid": "org.lwjgl3", "version": "3.3.1"},
  {"cachedName": "Minecraft", "important": true, "uid": "net.minecraft", "version": "1.20.1"},
  {"cachedName": "Forge", "uid": "net.minecraftforge", "version": "47.4.10"}
], "formatVersion": 1}"#;

const MODRINTH: &str =
    include_str!("../../../../modpack/src/test/resources/records/modrinth.pw.toml");
const CURSEFORGE: &str =
    include_str!("../../../../modpack/src/test/resources/records/curseforge.pw.toml");

fn write(file: PathBuf, content: impl AsRef<[u8]>) -> PathBuf {
    fs::create_dir_all(file.parent().unwrap()).unwrap();
    fs::write(&file, content).unwrap();
    file
}

fn instance(dir: &Path, folder: &str, name: &str, pack: &str) -> PathBuf {
    let root = dir.join("instances").join(folder);
    write(
        root.join("instance.cfg"),
        format!("[General]\nInstanceType=OneSix\nname={name}\niconKey=crow\n"),
    );
    write(root.join("mmc-pack.json"), pack);
    root
}

fn instances(dir: &Path) -> Instances {
    Instances::new(dir.join("instances"), dir.join("instances/manager"))
}

fn names(list: &[Instance]) -> Vec<&str> {
    list.iter().map(|i| i.name.as_str()).collect()
}

#[test]
fn reads_what_qt_writes() {
    let dir = tempfile::tempdir().unwrap();
    let file = write(
        dir.path().join("instance.cfg"),
        "[General]\nname=\"Pack \\\"A\\\", v2; \\\\ é = 1 \"\niconKey=@@home\r\nsign=\\x2713\\n\n[UI]\nname=Two\n",
    );
    let read = prism_ini::read(&file).unwrap();
    assert_eq!(read["name"], "Pack \"A\", v2; \\ é = 1 ");
    assert_eq!(read["iconKey"], "@home");
    assert_eq!(read["sign"], "\u{2713}\n");
    assert_eq!(read.len(), 3);
    assert!(
        prism_ini::read(&dir.path().join("missing"))
            .unwrap()
            .is_empty()
    );
}

#[test]
fn lists_instances_with_version_and_loader() {
    let dir = tempfile::tempdir().unwrap();
    let root = instance(dir.path(), "b", "zeta", FORGE_PACK);
    instance(
        dir.path(),
        "a",
        "Alpha",
        r#"{"components":[{"uid":"net.minecraft","version":"1.21.1"}]}"#,
    );
    let list = instances(dir.path()).list().unwrap();
    assert_eq!(names(&list), ["Alpha", "zeta"]);
    assert_eq!(list[0].loader, None);
    assert_eq!(
        list[1],
        Instance {
            root,
            name: "zeta".into(),
            icon_key: "crow".into(),
            minecraft: "1.20.1".into(),
            loader: Some(Loader::Forge),
            loader_version: "47.4.10".into(),
        }
    );
}

#[test]
fn leaves_out_its_own_unfinished_and_folders_without_config() {
    let dir = tempfile::tempdir().unwrap();
    instance(dir.path(), "manager", "Crow", FORGE_PACK);
    instance(dir.path(), ".new-0f0e", "Half", FORGE_PACK);
    fs::create_dir_all(dir.path().join("instances/_LAUNCHER_TEMP")).unwrap();
    write(dir.path().join("instances/instgroups.json"), "{}");
    assert!(instances(dir.path()).list().unwrap().is_empty());
    assert!(
        Instances::new(dir.path().join("missing"), dir.path())
            .list()
            .unwrap()
            .is_empty()
    );
}

#[test]
fn a_damaged_instance_still_lists() {
    let dir = tempfile::tempdir().unwrap();
    instance(dir.path(), "broken", "Broken", "{not json");
    instance(dir.path(), "odd", "Odd", r#"{"components":7}"#);
    instance(dir.path(), "good", "Good", FORGE_PACK);
    write(
        dir.path().join("instances/no pack é/instance.cfg"),
        b"[General]\n\xff\n",
    );
    let list = instances(dir.path()).list().unwrap();
    assert_eq!(names(&list), ["Broken", "Good", "no pack é", "Odd"]);
    assert_eq!(list[0].minecraft, "");
    assert_eq!(list[1].minecraft, "1.20.1");
    assert_eq!(list[2].minecraft, "");
    assert_eq!(list[2].icon_key, "default");
    assert!(
        library::list(&list[2], ContentKind::Mod)
            .unwrap()
            .is_empty()
    );
}

#[test]
fn uses_dot_minecraft_only_when_alone() {
    let dir = tempfile::tempdir().unwrap();
    let root = instance(dir.path(), "a", "A", FORGE_PACK);
    let game = instances(dir.path()).list().unwrap().remove(0);
    assert_eq!(game.game_dir(), root.join("minecraft"));
    fs::create_dir_all(root.join(".minecraft")).unwrap();
    assert_eq!(game.game_dir(), root.join(".minecraft"));
    assert_eq!(
        game.folder(ContentKind::Shader),
        root.join(".minecraft/shaderpacks")
    );
    fs::create_dir_all(root.join("minecraft")).unwrap();
    assert_eq!(game.game_dir(), root.join("minecraft"));
}

#[test]
fn finds_the_icon_next_to_the_instances() {
    let dir = tempfile::tempdir().unwrap();
    instance(dir.path(), "a", "A", FORGE_PACK);
    let icon = write(dir.path().join("icons/crow.svg"), "<svg/>");
    let all = instances(dir.path());
    let mut found = all.list().unwrap().remove(0);
    assert_eq!(all.icon(&found), Some(icon));
    found.icon_key = "../icons/crow".into();
    assert_eq!(all.icon(&found), None);
}

#[test]
fn locates_from_inst_dir_and_falls_back() {
    let home = Path::new("/home/u");
    let locate = |pairs: &[(&str, &str)], os| {
        let env: HashMap<String, String> = pairs
            .iter()
            .map(|(k, v)| (k.to_string(), v.to_string()))
            .collect();
        Instances::locate(&env, os, home)
    };
    assert_eq!(
        locate(&[("INST_DIR", "/x/custom/manager")], Os::Linux),
        PathBuf::from("/x/custom")
    );
    assert_eq!(
        locate(&[], Os::Linux),
        home.join(".local/share/PrismLauncher/instances")
    );
    assert_eq!(
        locate(&[("XDG_DATA_HOME", "/data")], Os::Linux),
        PathBuf::from("/data/PrismLauncher/instances")
    );
    assert_eq!(
        locate(&[], Os::Windows),
        home.join("AppData/Roaming/PrismLauncher/instances")
    );
}

fn content(dir: &Path) -> Instance {
    Instance {
        root: dir.to_path_buf(),
        name: "A".into(),
        icon_key: "default".into(),
        minecraft: "1.20.1".into(),
        loader: Some(Loader::Forge),
        loader_version: "47.4.10".into(),
    }
}

fn file(dir: &Path, path: &str, text: &str) -> PathBuf {
    write(dir.join("minecraft").join(path), text)
}

fn titles(list: &[Installed]) -> Vec<String> {
    list.iter().map(Installed::title).collect()
}

#[test]
fn matches_records_by_file_name() {
    let dir = tempfile::tempdir().unwrap();
    file(dir.path(), "mods/abandoned_structures-1.0.0.jar", "a");
    let record = file(dir.path(), "mods/.index/abandoned.pw.toml", MODRINTH);
    file(dir.path(), "mods/zz.jar", "z");
    file(dir.path(), "mods/readme.txt", "no");
    fs::create_dir_all(dir.path().join("minecraft/mods/1.20.1")).unwrap();
    let list = library::list(&content(dir.path()), ContentKind::Mod).unwrap();
    assert_eq!(
        titles(&list),
        ["Abandoned Structures (by berezka)", "zz.jar"]
    );
    assert_eq!(list[0].record.as_ref().unwrap().project_id(), "uMDTnQAn");
    assert_eq!(list[0].record_file, Some(record));
    assert!(list[0].enabled);
    assert!(list[1].record.is_none());
}

#[test]
fn lists_disabled_files_under_their_real_name() {
    let dir = tempfile::tempdir().unwrap();
    file(
        dir.path(),
        "mods/abandoned_structures-1.0.0.jar.disabled",
        "a",
    );
    file(dir.path(), "mods/.index/abandoned.pw.toml", MODRINTH);
    let item = library::list(&content(dir.path()), ContentKind::Mod)
        .unwrap()
        .remove(0);
    assert!(!item.enabled);
    assert_eq!(item.filename(), "abandoned_structures-1.0.0.jar");
    assert_eq!(item.record.unwrap().project_id(), "uMDTnQAn");
}

#[test]
fn a_record_without_a_file_or_a_broken_one_changes_nothing() {
    let dir = tempfile::tempdir().unwrap();
    file(dir.path(), "mods/.index/abandoned.pw.toml", MODRINTH);
    assert!(
        library::list(&content(dir.path()), ContentKind::Mod)
            .unwrap()
            .is_empty()
    );
    assert!(
        library::list(&content(dir.path()), ContentKind::Shader)
            .unwrap()
            .is_empty()
    );
    file(dir.path(), "mods/abandoned_structures-1.0.0.jar", "a");
    file(dir.path(), "mods/.index/abandoned.pw.toml", "not = [");
    let item = library::list(&content(dir.path()), ContentKind::Mod)
        .unwrap()
        .remove(0);
    assert_eq!(item.title(), "abandoned_structures-1.0.0.jar");
    assert!(item.record.is_none());
}

#[test]
fn lists_a_folder_pack_without_a_record() {
    let dir = tempfile::tempdir().unwrap();
    file(dir.path(), "resourcepacks/Faithful/pack.mcmeta", "{}");
    file(dir.path(), "resourcepacks/bare.zip.disabled", "z");
    file(dir.path(), "resourcepacks/notes.jar", "no");
    let list = library::list(&content(dir.path()), ContentKind::ResourcePack).unwrap();
    assert_eq!(titles(&list), ["bare.zip", "Faithful"]);
    assert!(!list[0].directory);
    assert!(list[1].directory);
}

#[test]
fn reads_a_modrinth_record() {
    let record = ModRecord::parse(MODRINTH, "abandoned").unwrap();
    assert_eq!(record.name(), "Abandoned Structures (by berezka)");
    assert_eq!(record.filename(), "abandoned_structures-1.0.0.jar");
    assert_eq!(record.version_number(), "1.0.0");
    assert_eq!(record.release_type(), "release");
    assert_eq!(record.source(), Source::Modrinth);
    assert_eq!(record.project_id(), "uMDTnQAn");
    assert_eq!(record.version_id(), "E1fmxObW");
    assert_eq!(record.loaders(), ["forge"]);
    assert_eq!(record.required_projects(), ["hOq8z2B6"]);
    assert_eq!(record.side(), "both");
    assert_eq!(record.slug(), "abandoned");
    assert!(!record.locked());
}

#[test]
fn recognises_curseforge() {
    let record = ModRecord::parse(CURSEFORGE, "fairylights").unwrap();
    assert_eq!(record.source(), Source::CurseForge);
    assert_eq!(record.project_id(), "233342");
    assert_eq!(record.version_id(), "4961775");
    assert!(record.required_projects().is_empty());
}

#[test]
fn refuses_what_is_not_a_record() {
    for text in ["", "{", "name = 'x'", "filename = 3", "filename = ''"] {
        assert!(ModRecord::parse(text, "bad").is_none(), "{text}");
    }
    assert!(ModRecord::read(Path::new("/nowhere/x.pw.toml")).is_none());
}

fn summary(views: &[GroupView]) -> Vec<String> {
    views
        .iter()
        .map(|view| {
            let within = if view.subgroups.is_empty() {
                String::new()
            } else {
                format!("{:?}", summary(&view.subgroups))
            };
            format!("{}{:?}{within}", view.name, view.instances)
        })
        .collect()
}

fn arrange(dir: &Path, prism: Option<&str>, own: &str, folders: &[&str]) -> Vec<GroupView> {
    if let Some(prism) = prism {
        write(dir.join("instgroups.json"), prism);
    }
    write(dir.join("data/instance-groups.json"), own);
    let folders: Vec<String> = folders.iter().map(|f| f.to_string()).collect();
    groups::arrange(&instances(dir), &dir.join("data"), &folders)
}

fn prism_file(pairs: &[(&str, &str)]) -> String {
    let mut groups: BTreeMap<&str, Vec<&str>> = BTreeMap::new();
    for &(folder, group) in pairs {
        groups.entry(group).or_default().push(folder);
    }
    let groups: Vec<String> = groups
        .iter()
        .map(|(name, members)| format!(r#""{name}":{{"hidden":false,"instances":{members:?}}}"#))
        .collect();
    format!(
        r#"{{"formatVersion":"1","groups":{{{}}}}}"#,
        groups.join(",")
    )
}

const FILED: &str = r##"{"styles":{"Mine":{"color":"#00ff00","icon":"line.house"}},
  "subgroups":[{"id":"s1","parent":"Mine","name":"Servers","color":"#ff0000","icon":"line.server"}],
  "member":{"beta":"s1"},"moves":{},"created":[]}"##;

#[test]
fn lists_groups_by_name_with_the_ungrouped_last() {
    let dir = tempfile::tempdir().unwrap();
    let prism = prism_file(&[("alpha", "Mine"), ("beta", "Mine"), ("delta", "apart")]);
    let views = arrange(
        dir.path(),
        Some(&prism),
        FILED,
        &["alpha", "beta", "gamma", "delta"],
    );
    assert_eq!(
        summary(&views),
        [
            r#"apart["delta"]"#,
            r#"Mine["alpha"]["Servers[\"beta\"]"]"#,
            r#"["gamma"]"#
        ]
    );
    assert_eq!(views[1].color, "#00ff00");
    assert_eq!(views[1].icon, "line.house");
    assert_eq!(views[1].subgroups[0].color, "#ff0000");
    assert_eq!(views[1].subgroups[0].id, "s1");
}

#[test]
fn an_instance_moved_away_in_prism_leaves_its_subgroup() {
    let dir = tempfile::tempdir().unwrap();
    let views = arrange(
        dir.path(),
        Some(&prism_file(&[("beta", "Other")])),
        FILED,
        &["beta"],
    );
    assert_eq!(
        summary(&views),
        [r#"Mine[]["Servers[]"]"#, r#"Other["beta"]"#]
    );
}

#[test]
fn a_move_prism_has_not_taken_yet_is_shown_without_writing() {
    let dir = tempfile::tempdir().unwrap();
    let prism = prism_file(&[("alpha", "Old"), ("beta", "Third")]);
    let own = r#"{"moves":{"alpha":{"from":"Old","to":"Mine"},"beta":{"from":"Old","to":"Mine"}},"created":["New"]}"#;
    let views = arrange(dir.path(), Some(&prism), own, &["alpha", "beta"]);
    assert_eq!(
        summary(&views),
        [r#"Mine["alpha"]"#, "New[]", r#"Third["beta"]"#]
    );
    assert_eq!(
        fs::read_to_string(dir.path().join("instgroups.json")).unwrap(),
        prism
    );
    assert_eq!(
        fs::read_to_string(dir.path().join("data/instance-groups.json")).unwrap(),
        own
    );
}

#[test]
fn the_older_place_of_the_prism_file_is_read_when_it_is_the_only_one() {
    let dir = tempfile::tempdir().unwrap();
    write(
        dir.path().join("instances/instgroups.json"),
        prism_file(&[("alpha", "Mine")]),
    );
    assert_eq!(
        summary(&arrange(dir.path(), None, "{}", &["alpha"])),
        [r#"Mine["alpha"]"#]
    );
}

#[test]
fn files_that_cannot_be_understood_leave_everything_ungrouped() {
    let dir = tempfile::tempdir().unwrap();
    for prism in [
        "{",
        r#"{"formatVersion":"2","groups":{}}"#,
        r#"{"formatVersion":"1"}"#,
    ] {
        let own = r#"{"moves":{"alpha":{"from":"","to":"Mine"}}}"#;
        assert_eq!(
            summary(&arrange(dir.path(), Some(prism), own, &["alpha"])),
            [r#"["alpha"]"#],
            "{prism}"
        );
    }
    let damaged = arrange(
        dir.path(),
        Some(&prism_file(&[("alpha", "Mine")])),
        "[",
        &["alpha"],
    );
    assert_eq!(summary(&damaged), [r#"Mine["alpha"]"#]);
}

#[test]
fn counts_what_it_would_list() {
    let dir = tempfile::tempdir().unwrap();
    let mods = dir.path().join("minecraft/mods");
    std::fs::create_dir_all(mods.join("folder.jar")).unwrap();
    for name in [
        "a.jar",
        "b.JAR.disabled",
        "c.zip",
        ".hidden.jar",
        "notes.txt",
    ] {
        std::fs::write(mods.join(name), "x").unwrap();
    }
    let instance = crows_modpack::instance::Instance {
        root: dir.path().to_path_buf(),
        name: "x".into(),
        icon_key: "default".into(),
        minecraft: String::new(),
        loader: None,
        loader_version: String::new(),
    };

    assert_eq!(
        crows_modpack::library::count(&instance, crows_modpack::instance::ContentKind::Mod)
            .unwrap(),
        2
    );
}
