use std::collections::BTreeMap;
use std::fs;
use std::io::{self, ErrorKind};
use std::path::Path;

/// The `[General]` section, in the dialect Qt writes. A missing file reads as empty.
pub fn read(file: &Path) -> io::Result<BTreeMap<String, String>> {
    let text = match fs::read_to_string(file) {
        Ok(text) => text,
        Err(error) if error.kind() == ErrorKind::NotFound => return Ok(BTreeMap::new()),
        Err(error) => return Err(error),
    };
    let mut values = BTreeMap::new();
    let mut general = true;
    for line in text.split(['\n', '\r']) {
        if line.starts_with('[') {
            general = line.trim() == "[General]";
        } else if general
            && let Some((key, value)) = line.split_once('=')
            && !key.is_empty()
        {
            values.insert(key.to_string(), decode(value));
        }
    }
    Ok(values)
}

fn decode(raw: &str) -> String {
    let quoted = raw.len() > 1 && raw.starts_with('"') && raw.ends_with('"');
    let value = if quoted { &raw[1..raw.len() - 1] } else { raw };
    let mut units = Vec::with_capacity(value.len());
    let mut chars = value.chars().peekable();
    while let Some(current) = chars.next() {
        let decoded = match current {
            '\\' => match chars.next() {
                Some('n') => '\n',
                Some('t') => '\t',
                Some('x') => {
                    let mut code = None;
                    for _ in 0..4 {
                        let Some(digit) = chars.peek().and_then(|c| c.to_digit(16)) else {
                            break;
                        };
                        code = Some(code.unwrap_or(0) * 16 + digit);
                        chars.next();
                    }
                    match code {
                        Some(code) => {
                            units.push(code as u16);
                            continue;
                        }
                        None => 'x',
                    }
                }
                Some(other) => other,
                None => '\\',
            },
            other => other,
        };
        units.extend_from_slice(decoded.encode_utf16(&mut [0; 2]));
    }
    let mut decoded = String::from_utf16_lossy(&units);
    if decoded.starts_with("@@") {
        decoded.remove(0);
    }
    decoded
}
