use reqwest::blocking::{Client, RequestBuilder, Response};
use reqwest::redirect::Policy;
use std::io::Read;
use std::sync::LazyLock;
use std::time::Duration;

pub const AGENT: &str = "birb-labs/crows-modpack-manager";

pub static CLIENT: LazyLock<Client> = LazyLock::new(|| {
    let follow = Policy::custom(|attempt| {
        let downgrade = attempt.url().scheme() == "http"
            && attempt
                .previous()
                .last()
                .is_some_and(|from| from.scheme() == "https");
        if downgrade || attempt.previous().len() > 5 {
            attempt.stop()
        } else {
            attempt.follow()
        }
    });
    Client::builder()
        .connect_timeout(Duration::from_secs(5))
        .timeout(Duration::from_secs(20))
        .redirect(follow)
        .build()
        .expect("the TLS backend starts")
});

/// Sends the request, sitting out a short wait that a rate limit announces.
pub fn patiently(request: RequestBuilder) -> Option<Response> {
    for _ in 0..3 {
        let response = request.try_clone()?.send().ok()?;
        let reset = response
            .headers()
            .get("X-Ratelimit-Reset")
            .and_then(|value| value.to_str().ok()?.parse::<u64>().ok())
            .filter(|seconds| *seconds <= 60);
        match reset {
            Some(seconds) if response.status().as_u16() == 429 => {
                std::thread::sleep(Duration::from_millis(seconds * 1000 + 500));
            }
            _ => return Some(response),
        }
    }
    request.send().ok()
}

/// The body of a 200 answer no larger than `limit`.
pub fn download(url: &str, limit: usize) -> Option<Vec<u8>> {
    let response = CLIENT.get(url).header("User-Agent", AGENT).send().ok()?;
    if response.status().as_u16() != 200 {
        return None;
    }
    let mut bytes = Vec::new();
    response
        .take(limit as u64 + 1)
        .read_to_end(&mut bytes)
        .ok()?;
    (!bytes.is_empty() && bytes.len() <= limit).then_some(bytes)
}
