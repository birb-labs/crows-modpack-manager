use crate::language::Language;
use crate::properties;
use std::collections::HashMap;

macro_rules! bundle {
    ($tag:literal) => {
        include_str!(concat!(
            "../../../../core/src/main/resources/com/birblabs/crows/core/messages_",
            $tag,
            ".properties"
        ))
    };
}

pub struct Messages {
    texts: HashMap<String, String>,
}

impl Messages {
    pub fn load(language: Language) -> Messages {
        let bundle = match language {
            Language::PtBr => bundle!("pt_BR"),
            Language::EnUs => bundle!("en_US"),
            Language::Es => bundle!("es"),
        };
        Messages {
            texts: properties::parse(bundle)
                .unwrap_or_default()
                .into_iter()
                .collect(),
        }
    }

    pub fn all(&self) -> &HashMap<String, String> {
        &self.texts
    }

    /// The key itself stands for a text that does not exist.
    pub fn get(&self, key: &str, args: &[&str]) -> String {
        self.texts
            .get(key)
            .map_or_else(|| key.to_string(), |text| fill(text, args))
    }

    pub fn count(&self, key: &str, amount: i64) -> String {
        let one = format!("{key}.one");
        let chosen = if amount == 1 && self.texts.contains_key(&one) {
            one.as_str()
        } else {
            key
        };
        self.get(chosen, &[&amount.to_string()])
    }
}

// Understands %s, %d, %1$s, %n and %%, which is all the bundles use.
fn fill(text: &str, args: &[&str]) -> String {
    let mut filled = String::with_capacity(text.len());
    let mut chars = text.chars();
    let mut next_argument = 0;
    while let Some(c) = chars.next() {
        if c != '%' {
            filled.push(c);
            continue;
        }
        let mut specifier = chars.next();
        let mut position = None;
        if let Some(digit) = specifier.and_then(|s| s.to_digit(10)) {
            position = (digit as usize).checked_sub(1);
            chars.next();
            specifier = chars.next();
        }
        match specifier {
            Some('n') => filled.push('\n'),
            Some('s' | 'd') => {
                let index = position.unwrap_or_else(|| {
                    next_argument += 1;
                    next_argument - 1
                });
                filled.push_str(args.get(index).copied().unwrap_or_default());
            }
            Some(other) => filled.push(other),
            None => filled.push('%'),
        }
    }
    filled
}
