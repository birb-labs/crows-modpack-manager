use crows_core::dirs::{DataDirs, Os};
use crows_core::language::Language;
use crows_core::messages::Messages;
use crows_core::properties;
use crows_core::settings::{Provider, Settings, Theme};
use crows_core::version::{Channel, Version};
use std::collections::{BTreeMap, HashMap};
use std::fs;
use std::path::{Path, PathBuf};

fn version(text: &str) -> Version {
    text.parse().unwrap()
}

fn env(pairs: &[(&str, &str)]) -> HashMap<String, String> {
    pairs
        .iter()
        .map(|(k, v)| (k.to_string(), v.to_string()))
        .collect()
}

#[test]
fn orders_prereleases_below_the_final_version() {
    let mut sorted: Vec<Version> = [
        "1.0.0",
        "1.0.0-beta.1",
        "0.9.9",
        "1.0.0-alpha.2",
        "1.0.0-alpha.10",
    ]
    .map(version)
    .to_vec();
    sorted.sort();
    let texts: Vec<String> = sorted.iter().map(ToString::to_string).collect();
    assert_eq!(
        texts,
        [
            "0.9.9",
            "1.0.0-alpha.2",
            "1.0.0-alpha.10",
            "1.0.0-beta.1",
            "1.0.0"
        ]
    );
}

#[test]
fn rejects_malformed_versions() {
    for bad in [
        "",
        "1.0",
        "1.0.0-rc.1",
        "v1.0.0",
        "1.0.0-alpha",
        "../1.0.0",
        "99999999999.0.0",
        "+1.0.0",
        "1.0.0 ",
    ] {
        assert!(bad.parse::<Version>().is_err(), "{bad}");
    }
}

#[test]
fn each_channel_accepts_itself_and_more_stable_ones() {
    assert_eq!(Channel::Stable.accepted(), [Channel::Stable]);
    assert_eq!(Channel::Beta.accepted(), [Channel::Beta, Channel::Stable]);
    assert_eq!(
        Channel::Alpha.accepted(),
        [Channel::Alpha, Channel::Beta, Channel::Stable]
    );
    assert_eq!(Channel::from_id("beta"), Some(Channel::Beta));
    assert_eq!(Channel::from_id("nightly"), None);
}

#[test]
fn crows_home_wins_then_platform_defaults() {
    let home = Path::new("/home/u");
    let root = |pairs: &[(&str, &str)], os| {
        DataDirs::resolve(&env(pairs), os, home)
            .root()
            .to_path_buf()
    };
    assert_eq!(
        root(&[("CROWS_HOME", "/x")], Os::Linux),
        PathBuf::from("/x")
    );
    assert_eq!(
        root(&[("XDG_DATA_HOME", "/data")], Os::Linux),
        PathBuf::from("/data/crows-modpack-manager")
    );
    assert_eq!(
        root(&[("XDG_DATA_HOME", "")], Os::Linux),
        home.join(".local/share/crows-modpack-manager")
    );
    assert_eq!(
        root(&[("APPDATA", "/appdata")], Os::Windows),
        PathBuf::from("/appdata/crows-modpack-manager")
    );
    assert_eq!(
        root(&[], Os::Windows),
        home.join("AppData/Roaming/crows-modpack-manager")
    );
}

#[test]
fn lays_out_files_below_the_root() {
    let dirs = DataDirs::new("/r");
    assert_eq!(
        dirs.version(&version("1.0.0")),
        PathBuf::from("/r/versions/1.0.0")
    );
    assert_eq!(dirs.logs(), PathBuf::from("/r/logs"));
    assert_eq!(dirs.state(), PathBuf::from("/r/state.properties"));
    assert_eq!(dirs.settings(), PathBuf::from("/r/settings.properties"));
}

fn settings_file(dir: &Path, content: &str) -> PathBuf {
    let file = dir.join("settings.properties");
    fs::write(&file, content).unwrap();
    file
}

#[test]
fn defaults_follow_the_system_language() {
    let dir = tempfile::tempdir().unwrap();
    let settings = Settings::load(&dir.path().join("missing"), "pt_PT.UTF-8", None);
    assert_eq!(
        settings,
        Settings {
            language: Language::PtBr,
            theme: Theme::System,
            channel: Channel::Stable,
            auto_update: true,
            notifications: true,
            provider: Provider::Modrinth,
            photos: Provider::Modrinth,
        }
    );
    assert_eq!(Language::from_locale("es-AR"), Language::Es);
    assert_eq!(Language::from_locale("de_DE"), Language::EnUs);
}

#[test]
fn invalid_values_fall_back_key_by_key() {
    let dir = tempfile::tempdir().unwrap();
    let file = settings_file(
        dir.path(),
        "channel=nightly\ntheme=LIGHT\nautoUpdate=maybe\n",
    );
    let settings = Settings::load(&file, "pt-PT", None);
    assert_eq!(
        settings,
        Settings {
            theme: Theme::Light,
            ..Settings::defaults("pt-PT")
        }
    );
}

#[test]
fn unreadable_file_falls_back_entirely() {
    let dir = tempfile::tempdir().unwrap();
    let file = settings_file(dir.path(), "theme=LIGHT\n\\u00");
    assert_eq!(
        Settings::load(&file, "pt-PT", None),
        Settings::defaults("pt-PT")
    );
}

#[test]
fn settings_round_trip_through_a_new_directory() {
    let dir = tempfile::tempdir().unwrap();
    let file = dir.path().join("a/b/settings.properties");
    let settings = Settings {
        language: Language::Es,
        theme: Theme::Dark,
        channel: Channel::Alpha,
        auto_update: false,
        notifications: false,
        provider: Provider::CurseForge,
        photos: Provider::CurseForge,
    };
    settings.save(&file).unwrap();
    assert_eq!(Settings::load(&file, "pt-PT", None), settings);
}

#[test]
fn follows_the_channel_of_the_installed_version_until_one_is_chosen() {
    let dir = tempfile::tempdir().unwrap();
    let missing = dir.path().join("missing");
    let alpha = version("0.2.0-alpha.1");
    let channel =
        |file: &Path, running: &Version| Settings::load(file, "pt-PT", Some(running)).channel;
    assert_eq!(channel(&missing, &alpha), Channel::Alpha);
    assert_eq!(channel(&missing, &version("1.0.0-beta.2")), Channel::Beta);
    assert_eq!(channel(&missing, &version("1.0.0")), Channel::Stable);
    assert_eq!(
        channel(&settings_file(dir.path(), "theme=DARK"), &alpha),
        Channel::Alpha
    );
    assert_eq!(
        channel(&settings_file(dir.path(), "channel=stable"), &alpha),
        Channel::Stable
    );
}

fn expected_from_java() -> BTreeMap<String, String> {
    [
        ("a key", " leading and trailing "),
        ("equals=colon:", "#not a comment!"),
        ("lines", "one\ntwo\tthree\r"),
        ("path", "C:\\Users\\ção"),
        ("empty", ""),
    ]
    .into_iter()
    .map(|(k, v)| (k.to_string(), v.to_string()))
    .collect()
}

#[test]
fn reads_a_file_java_wrote() {
    let file = Path::new(env!("CARGO_MANIFEST_DIR")).join("tests/fixtures/java.properties");
    assert_eq!(properties::read(&file), expected_from_java());
}

#[test]
fn round_trips_the_same_values() {
    let dir = tempfile::tempdir().unwrap();
    let file = dir.path().join("x.properties");
    properties::write(&file, &expected_from_java()).unwrap();
    assert_eq!(properties::read(&file), expected_from_java());
}

#[test]
fn reads_separators_comments_and_continuations() {
    let dir = tempfile::tempdir().unwrap();
    let file = dir.path().join("x.properties");
    fs::write(
        &file,
        "  # note \\\n! other\r\n\r\n a : 1\r b 2\nc=one \\\n    two\nd\\u0041=x\\\\\ne\nf=three \\\r\n  four\r\n",
    )
    .unwrap();
    let read = properties::read(&file);
    let get = |k: &str| read.get(k).map(String::as_str);
    assert_eq!(get("a"), Some("1"));
    assert_eq!(get("b"), Some("2"));
    assert_eq!(get("c"), Some("one two"));
    assert_eq!(get("dA"), Some("x\\"));
    assert_eq!(get("e"), Some(""));
    assert_eq!(get("f"), Some("three four"));
    assert_eq!(read.len(), 6);
}

const LANGUAGES: [Language; 3] = [Language::PtBr, Language::EnUs, Language::Es];

#[test]
fn every_message_uses_only_supported_formats() {
    let mut keys: Vec<_> = Messages::load(Language::PtBr)
        .all()
        .keys()
        .cloned()
        .collect();
    keys.sort();
    for language in LANGUAGES {
        let messages = Messages::load(language);
        let mut own: Vec<_> = messages.all().keys().cloned().collect();
        own.sort();
        assert_eq!(own, keys, "{}", language.tag());
        for (key, text) in messages.all() {
            let mut chars = text.chars();
            while let Some(c) = chars.next() {
                if c != '%' {
                    continue;
                }
                let mut next = chars.next();
                if next.is_some_and(|n| n.is_ascii_digit()) {
                    assert_eq!(chars.next(), Some('$'), "{key}: {text}");
                    next = chars.next();
                    assert!(matches!(next, Some('s' | 'd')), "{key}: {text}");
                }
                assert!(matches!(next, Some('s' | 'd' | 'n' | '%')), "{key}: {text}");
            }
        }
    }
}

#[test]
fn fills_in_the_arguments() {
    let messages = Messages::load(Language::PtBr);
    assert_eq!(
        messages.get("starter.startFailed", &["/l"]),
        "O programa não abriu. Veja o registro em /l"
    );
    assert!(
        messages
            .get("starter.downloadFailed", &["x"])
            .ends_with(".\n\nx")
    );
    assert_eq!(messages.get("no.such.key", &[]), "no.such.key");
}

#[test]
fn counts_of_one_use_the_singular_text() {
    for language in LANGUAGES {
        let messages = Messages::load(language);
        for key in [
            "modpacks.mod_count",
            "modpacks.filter",
            "modpacks.confirm_title",
        ] {
            let one = format!("{key}.one");
            assert!(messages.all().contains_key(&one), "{key}");
            assert_eq!(messages.count(key, 1), messages.get(&one, &["1"]));
            assert_eq!(messages.count(key, 2), messages.get(key, &["2"]));
            assert_eq!(messages.count(key, 0), messages.get(key, &["0"]));
        }
    }
}
