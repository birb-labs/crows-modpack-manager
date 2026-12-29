use crate::language::Language;
use crate::properties;
use crate::version::{Channel, Version};
use std::collections::BTreeMap;
use std::io;
use std::path::Path;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Theme {
    System,
    Dark,
    Light,
}

impl Theme {
    fn name(self) -> &'static str {
        match self {
            Theme::System => "SYSTEM",
            Theme::Dark => "DARK",
            Theme::Light => "LIGHT",
        }
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum Provider {
    Modrinth,
    CurseForge,
}

impl Provider {
    fn name(self) -> &'static str {
        match self {
            Provider::Modrinth => "MODRINTH",
            Provider::CurseForge => "CURSEFORGE",
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct Settings {
    pub language: Language,
    pub theme: Theme,
    pub channel: Channel,
    pub auto_update: bool,
    pub notifications: bool,
    pub provider: Provider,
    pub photos: Provider,
}

impl Settings {
    pub fn defaults(locale: &str) -> Settings {
        Settings {
            language: Language::from_locale(locale),
            theme: Theme::System,
            channel: Channel::Stable,
            auto_update: true,
            notifications: true,
            provider: Provider::Modrinth,
            photos: Provider::Modrinth,
        }
    }

    /// Without a chosen channel, the running version's one is followed.
    pub fn load(file: &Path, locale: &str, running: Option<&Version>) -> Settings {
        let mut settings = Settings::defaults(locale);
        if let Some(version) = running {
            settings.channel = version.channel();
        }
        let stored = properties::read(file);
        let value = |key: &str| stored.get(key).map(String::as_str);
        if let Some(language) = value("language").and_then(Language::from_tag) {
            settings.language = language;
        }
        let themes = [Theme::System, Theme::Dark, Theme::Light];
        if let Some(theme) = themes
            .into_iter()
            .find(|t| value("theme") == Some(t.name()))
        {
            settings.theme = theme;
        }
        if let Some(channel) = value("channel").and_then(Channel::from_id) {
            settings.channel = channel;
        }
        settings.auto_update = flag(value("autoUpdate"), settings.auto_update);
        settings.notifications = flag(value("notifications"), settings.notifications);
        let providers = [Provider::Modrinth, Provider::CurseForge];
        let provider = |key: &str| providers.into_iter().find(|p| value(key) == Some(p.name()));
        settings.provider = provider("provider").unwrap_or(settings.provider);
        settings.photos = provider("photos").unwrap_or(settings.photos);
        settings
    }

    pub fn save(&self, file: &Path) -> io::Result<()> {
        let values: BTreeMap<String, String> = [
            ("language", self.language.tag().to_string()),
            ("theme", self.theme.name().to_string()),
            ("channel", self.channel.id().to_string()),
            ("autoUpdate", self.auto_update.to_string()),
            ("notifications", self.notifications.to_string()),
            ("provider", self.provider.name().to_string()),
            ("photos", self.photos.name().to_string()),
        ]
        .into_iter()
        .map(|(key, value)| (key.to_string(), value))
        .collect();
        properties::write(file, &values)
    }
}

fn flag(value: Option<&str>, fallback: bool) -> bool {
    match value {
        Some("true") => true,
        Some("false") => false,
        _ => fallback,
    }
}
