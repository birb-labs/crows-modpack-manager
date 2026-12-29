#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum Language {
    PtBr,
    EnUs,
    Es,
}

impl Language {
    pub fn tag(self) -> &'static str {
        match self {
            Language::PtBr => "pt-BR",
            Language::EnUs => "en-US",
            Language::Es => "es",
        }
    }

    pub fn from_tag(tag: &str) -> Option<Language> {
        [Language::PtBr, Language::EnUs, Language::Es]
            .into_iter()
            .find(|l| l.tag() == tag)
    }

    /// Takes `pt-BR`, `pt_BR.UTF-8` and the like.
    pub fn from_locale(locale: &str) -> Language {
        match locale.split(['-', '_', '.', '@']).next() {
            Some("pt") => Language::PtBr,
            Some("es") => Language::Es,
            _ => Language::EnUs,
        }
    }
}
