use base64::Engine;
use base64::engine::general_purpose::STANDARD;
use crows_core::dirs::Os;
use crows_core::language::Language;
use crows_core::manifest::{self, ManifestError};
use crows_core::state::State;
use crows_core::version::{Channel, Version};
use ed25519_dalek::{Signer, SigningKey, VerifyingKey};
use std::fs;
use std::path::PathBuf;

fn version(text: &str) -> Version {
    text.parse().unwrap()
}

fn fixture(name: &str) -> PathBuf {
    PathBuf::from(env!("CARGO_MANIFEST_DIR"))
        .join("tests/fixtures")
        .join(name)
}

fn signing() -> SigningKey {
    SigningKey::from_bytes(&[7; 32])
}

fn public() -> VerifyingKey {
    signing().verifying_key()
}

fn sign(body: &str) -> String {
    let signature = signing().sign(body.as_bytes());
    format!(
        "{body}signature\t{}\n",
        STANDARD.encode(signature.to_bytes())
    )
}

fn sample(path: &str) -> String {
    let hash = "a".repeat(64);
    sign(&format!(
        "crows-manifest\t1\nchannel\tbeta\nversion\t0.2.0-beta.1\nmin-starter\t1\n\
         note\tpt-BR\tPrimeira linha\nnote\tpt-BR\tSegunda linha\nnote\tes\tLinea\nnote\tfr\tLigne\n\
         file\tany\t{path}\t10\t{hash}\thttps://example.com/a.jar\n\
         file\tlinux\tnative/crows\t20\t{hash}\thttps://example.com/l\n\
         file\twindows\tnative/crows.exe\t30\t{hash}\thttps://example.com/w\n"
    ))
}

fn parse(signed: &str) -> Result<manifest::Manifest, ManifestError> {
    manifest::parse(signed, &public())
}

#[test]
fn reads_a_signed_manifest() {
    let signed = sample("crows-app.jar");
    let parsed = parse(&signed).unwrap();
    assert_eq!(parsed.channel, Channel::Beta);
    assert_eq!(parsed.version, version("0.2.0-beta.1"));
    assert_eq!(parsed.min_starter, 1);
    assert_eq!(
        parsed.notes[&Language::PtBr],
        ["Primeira linha", "Segunda linha"]
    );
    assert_eq!(parsed.notes.len(), 2);
    assert_eq!(parsed.signed_text, signed);
    let linux: Vec<_> = parsed
        .files_for(Os::Linux)
        .map(|f| (f.path.as_str(), f.size))
        .collect();
    assert_eq!(linux, [("crows-app.jar", 10), ("native/crows", 20)]);
}

#[test]
fn rejects_any_changed_byte() {
    let signed = sample("crows-app.jar");
    assert!(parse(&signed.replace("0.2.0-beta.1", "0.3.0-beta.1")).is_err());
    assert!(parse(&signed[..signed.rfind("signature").unwrap()]).is_err());
    let extra = format!(
        "{signed}file\tany\tevil.jar\t1\t{}\thttps://example.com/e\n",
        "a".repeat(64)
    );
    assert!(parse(&extra).is_err());
    let other = SigningKey::from_bytes(&[8; 32]).verifying_key();
    assert!(manifest::parse(&signed, &other).is_err());
    assert!(parse("").is_err());
    assert!(parse("signature\t!!!\n").is_err());
}

#[test]
fn rejects_unsafe_paths() {
    for path in [
        "../x.jar",
        "/etc/x",
        "lib\\x.jar",
        "C:x",
        "lib/../../x",
        "lib//x",
        "",
    ] {
        assert!(parse(&sample(path)).is_err(), "{path}");
    }
}

#[test]
fn rejects_a_version_outside_its_channel() {
    assert!(
        parse(&sign(
            "crows-manifest\t1\nchannel\tstable\nversion\t1.0.0-beta.1\nmin-starter\t1\n"
        ))
        .is_err()
    );
}

#[test]
fn ignores_unknown_lines() {
    let signed =
        sign("crows-manifest\t1\nchannel\tstable\nversion\t1.0.0\nmin-starter\t1\nfuture\tx\ty\n");
    assert_eq!(parse(&signed).unwrap().version, version("1.0.0"));
}

#[test]
fn the_published_manifest_is_accepted() {
    let signed = fs::read_to_string(fixture("alpha-manifest.txt")).unwrap();
    let published = manifest::parse(&signed, &manifest::embedded_key()).unwrap();
    assert_eq!(published.version, version("0.4.0-alpha.5"));
    let jar = published
        .files
        .iter()
        .find(|f| f.path == "crows-app.jar")
        .unwrap();
    assert_eq!(jar.size, 12_724_952);
}

fn sample_state() -> State {
    State {
        current: Some(version("0.5.0-alpha.1")),
        previous: Some(version("0.4.0-alpha.5")),
        staged: None,
        verified: Some(version("0.4.0-alpha.5")),
        bad: [version("0.4.0-alpha.4")].into(),
    }
}

#[test]
fn saved_state_matches_the_fixture() {
    let dir = tempfile::tempdir().unwrap();
    let file = dir.path().join("state.properties");
    sample_state().save(&file).unwrap();
    let without_comments = |path: PathBuf| -> Vec<String> {
        fs::read_to_string(path)
            .unwrap()
            .lines()
            .filter(|l| !l.starts_with('#'))
            .map(String::from)
            .collect()
    };
    assert_eq!(
        without_comments(file),
        without_comments(fixture("rust-state.properties"))
    );
    assert_eq!(
        State::load(&fixture("rust-state.properties")),
        sample_state()
    );
}

#[test]
fn state_round_trips_with_every_field() {
    let dir = tempfile::tempdir().unwrap();
    let file = dir.path().join("state.properties");
    let state = State {
        staged: Some(version("1.1.0-beta.1")),
        bad: [version("0.9.1"), version("0.9.2")].into(),
        ..sample_state()
    };
    state.save(&file).unwrap();
    assert_eq!(State::load(&file), state);
}

#[test]
fn invalid_versions_in_the_state_are_ignored() {
    let dir = tempfile::tempdir().unwrap();
    let file = dir.path().join("state.properties");
    fs::write(&file, "current=abc\nbad=1.0.0,,zzz\n").unwrap();
    let state = State::load(&file);
    assert_eq!(state.current, None);
    assert_eq!(state.bad, [version("1.0.0")].into());
    assert_eq!(State::load(&dir.path().join("missing")), State::default());
}

#[test]
fn forgets_a_staged_version_the_new_channel_does_not_accept() {
    let staged = State {
        staged: Some(version("1.1.0-alpha.1")),
        ..State::default()
    };
    assert_eq!(
        staged
            .clone()
            .discard_staged_outside(Channel::Stable)
            .staged,
        None
    );
    assert_eq!(
        staged.clone().discard_staged_outside(Channel::Alpha),
        staged
    );
    assert_eq!(
        State::default().discard_staged_outside(Channel::Stable),
        State::default()
    );
}
