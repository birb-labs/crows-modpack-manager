use std::cmp::{Ordering, Reverse};
use std::fmt;
use std::str::FromStr;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash, PartialOrd, Ord)]
pub enum Channel {
    Stable,
    Beta,
    Alpha,
}

impl Channel {
    const ALL: [Channel; 3] = [Channel::Stable, Channel::Beta, Channel::Alpha];

    pub fn id(self) -> &'static str {
        match self {
            Channel::Stable => "stable",
            Channel::Beta => "beta",
            Channel::Alpha => "alpha",
        }
    }

    pub fn from_id(id: &str) -> Option<Channel> {
        Channel::ALL.into_iter().find(|channel| channel.id() == id)
    }

    /// This channel first, then the more stable ones.
    pub fn accepted(self) -> Vec<Channel> {
        Channel::ALL
            .into_iter()
            .filter(|&c| c <= self)
            .rev()
            .collect()
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct Version {
    pub major: u32,
    pub minor: u32,
    pub patch: u32,
    pub channel: Channel,
    pub pre: u32,
}

impl Version {
    pub fn channel(&self) -> Channel {
        self.channel
    }

    fn order(&self) -> (u32, u32, u32, Reverse<Channel>, u32) {
        (
            self.major,
            self.minor,
            self.patch,
            Reverse(self.channel),
            self.pre,
        )
    }
}

impl Ord for Version {
    fn cmp(&self, other: &Self) -> Ordering {
        self.order().cmp(&other.order())
    }
}

impl PartialOrd for Version {
    fn partial_cmp(&self, other: &Self) -> Option<Ordering> {
        Some(self.cmp(other))
    }
}

#[derive(Debug)]
pub struct InvalidVersion;

impl FromStr for Version {
    type Err = InvalidVersion;

    fn from_str(text: &str) -> Result<Self, InvalidVersion> {
        let (base, pre) = match text.split_once('-') {
            Some((base, pre)) => (base, Some(pre)),
            None => (text, None),
        };
        let mut parts = base.split('.').map(number);
        let mut next = || parts.next().flatten().ok_or(InvalidVersion);
        let (major, minor, patch) = (next()?, next()?, next()?);
        if parts.next().is_some() {
            return Err(InvalidVersion);
        }
        let (channel, pre) = match pre {
            None => (Channel::Stable, 0),
            Some(pre) => {
                let (id, count) = pre.split_once('.').ok_or(InvalidVersion)?;
                let channel = Channel::from_id(id)
                    .filter(|&c| c != Channel::Stable)
                    .ok_or(InvalidVersion)?;
                (channel, number(count).ok_or(InvalidVersion)?)
            }
        };
        Ok(Version {
            major,
            minor,
            patch,
            channel,
            pre,
        })
    }
}

fn number(text: &str) -> Option<u32> {
    let digits = (1..=9).contains(&text.len()) && text.bytes().all(|b| b.is_ascii_digit());
    digits.then(|| text.parse().ok()).flatten()
}

impl fmt::Display for Version {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "{}.{}.{}", self.major, self.minor, self.patch)?;
        if self.channel != Channel::Stable {
            write!(f, "-{}.{}", self.channel.id(), self.pre)?;
        }
        Ok(())
    }
}
