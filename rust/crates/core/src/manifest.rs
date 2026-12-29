use crate::dirs::Os;
use crate::language::Language;
use crate::version::{Channel, Version};
use base64::alphabet;
use base64::engine::{DecodePaddingMode, Engine, GeneralPurpose, GeneralPurposeConfig};
use ed25519_dalek::pkcs8::DecodePublicKey;
use ed25519_dalek::{Signature, VerifyingKey};
use std::collections::HashMap;
use std::fmt;

const HEADER: &str = "crows-manifest\t1";
const SIGNATURE: &str = "signature\t";
const PUBLIC_KEY: &str =
    include_str!("../../../../core/src/main/resources/com/birblabs/crows/core/release-public.key");
const BASE64: GeneralPurpose = GeneralPurpose::new(
    &alphabet::STANDARD,
    GeneralPurposeConfig::new().with_decode_padding_mode(DecodePaddingMode::Indifferent),
);

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Entry {
    pub os: String,
    pub path: String,
    pub size: u64,
    pub sha256: String,
    pub url: String,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Manifest {
    pub channel: Channel,
    pub version: Version,
    pub min_starter: u32,
    pub notes: HashMap<Language, Vec<String>>,
    pub files: Vec<Entry>,
    pub signed_text: String,
}

impl Manifest {
    pub fn files_for(&self, os: Os) -> impl Iterator<Item = &Entry> {
        self.files
            .iter()
            .filter(move |file| file.os == "any" || file.os == os.id())
    }
}

#[derive(Debug, PartialEq, Eq)]
pub struct ManifestError(String);

impl fmt::Display for ManifestError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.write_str(&self.0)
    }
}

impl std::error::Error for ManifestError {}

fn error(message: &str) -> ManifestError {
    ManifestError(message.to_string())
}

pub fn embedded_key() -> VerifyingKey {
    let der = BASE64
        .decode(PUBLIC_KEY.trim())
        .expect("the embedded key is base64");
    VerifyingKey::from_public_key_der(&der).expect("the embedded key is an Ed25519 public key")
}

pub fn parse(signed: &str, key: &VerifyingKey) -> Result<Manifest, ManifestError> {
    let body = verified_body(signed, key)?;
    let mut lines = body.trim_end_matches('\n').split('\n');
    if lines.next() != Some(HEADER) {
        return Err(error("Unsupported manifest format"));
    }
    let mut channel = None;
    let mut version = None;
    let mut min_starter = 1;
    let mut notes: HashMap<Language, Vec<String>> = HashMap::new();
    let mut files = Vec::new();
    for line in lines {
        let fields: Vec<&str> = line.split('\t').collect();
        let field = |index: usize| {
            fields
                .get(index)
                .copied()
                .ok_or_else(|| error("Malformed manifest"))
        };
        match fields[0] {
            "channel" => {
                channel = Some(Channel::from_id(field(1)?).ok_or_else(|| error("Unknown channel"))?)
            }
            "version" => {
                version = Some(
                    field(1)?
                        .parse::<Version>()
                        .map_err(|_| error("Invalid version"))?,
                )
            }
            "min-starter" => {
                min_starter = field(1)?.parse().map_err(|_| error("Malformed manifest"))?
            }
            "note" => {
                if let Some(language) = Language::from_tag(field(1)?) {
                    notes
                        .entry(language)
                        .or_default()
                        .push(field(2)?.to_string());
                }
            }
            "file" => {
                let entry = Entry {
                    os: field(1)?.to_string(),
                    path: field(2)?.to_string(),
                    size: field(3)?.parse().map_err(|_| error("Invalid file size"))?,
                    sha256: field(4)?.to_string(),
                    url: field(5)?.to_string(),
                };
                if !safe(&entry) {
                    return Err(error(&format!("Invalid file entry: {}", entry.path)));
                }
                files.push(entry);
            }
            _ => {}
        }
    }
    match (channel, version) {
        (Some(channel), Some(version)) if version.channel() == channel => Ok(Manifest {
            channel,
            version,
            min_starter,
            notes,
            files,
            signed_text: signed.to_string(),
        }),
        _ => Err(error("Version does not match the channel")),
    }
}

fn safe(entry: &Entry) -> bool {
    let climbs = |part: &str| part.is_empty() || part.bytes().all(|b| b == b'.');
    !entry.path.contains(['\\', ':'])
        && !entry.path.split('/').any(climbs)
        && ["any", "linux", "windows"].contains(&entry.os.as_str())
        && entry.sha256.len() == 64
        && entry
            .sha256
            .bytes()
            .all(|b| matches!(b, b'0'..=b'9' | b'a'..=b'f'))
}

fn verified_body<'a>(signed: &'a str, key: &VerifyingKey) -> Result<&'a str, ManifestError> {
    let marker = format!("\n{SIGNATURE}");
    let start = signed
        .rfind(&marker)
        .map(|index| index + 1)
        .ok_or_else(|| error("Missing signature"))?;
    let line = &signed[start..];
    if line.find('\n') != Some(line.len() - 1) {
        return Err(error("Missing signature"));
    }
    let body = &signed[..start];
    let invalid = || error("Invalid signature");
    let bytes = BASE64
        .decode(&line[SIGNATURE.len()..line.len() - 1])
        .map_err(|_| invalid())?;
    let signature = Signature::from_slice(&bytes).map_err(|_| invalid())?;
    key.verify_strict(body.as_bytes(), &signature)
        .map_err(|_| invalid())?;
    Ok(body)
}
