use crate::properties;
use crate::version::{Channel, Version};
use std::collections::{BTreeMap, BTreeSet};
use std::io;
use std::path::Path;

/// Which downloaded versions the starter uses; shared with the Java starter.
#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct State {
    pub current: Option<Version>,
    pub previous: Option<Version>,
    pub staged: Option<Version>,
    pub verified: Option<Version>,
    pub bad: BTreeSet<Version>,
}

impl State {
    pub fn load(file: &Path) -> State {
        let stored = properties::read(file);
        let version = |key: &str| stored.get(key).and_then(|text| text.parse().ok());
        let bad = stored.get("bad").map(String::as_str).unwrap_or_default();
        State {
            current: version("current"),
            previous: version("previous"),
            staged: version("staged"),
            verified: version("verified"),
            bad: bad
                .split(',')
                .filter_map(|text| text.parse().ok())
                .collect(),
        }
    }

    pub fn save(&self, file: &Path) -> io::Result<()> {
        let mut stored = BTreeMap::new();
        for (key, version) in [
            ("current", self.current),
            ("previous", self.previous),
            ("staged", self.staged),
            ("verified", self.verified),
        ] {
            if let Some(version) = version {
                stored.insert(key.to_string(), version.to_string());
            }
        }
        let bad: Vec<String> = self.bad.iter().map(ToString::to_string).collect();
        stored.insert("bad".to_string(), bad.join(","));
        properties::write(file, &stored)
    }

    pub fn discard_staged_outside(mut self, selected: Channel) -> State {
        if self
            .staged
            .is_some_and(|staged| !selected.accepted().contains(&staged.channel()))
        {
            self.staged = None;
        }
        self
    }
}
