pub mod account;
pub mod groups;
pub mod images;
pub mod instance;
pub mod library;
pub mod mod_record;
pub mod prism_ini;
pub mod sites;
mod web;

// The order of Java's String.CASE_INSENSITIVE_ORDER, which the Java version sorts by.
fn fold(text: &str) -> Vec<char> {
    text.chars()
        .map(|c| {
            let upper = c.to_uppercase().next().unwrap_or(c);
            upper.to_lowercase().next().unwrap_or(upper)
        })
        .collect()
}
