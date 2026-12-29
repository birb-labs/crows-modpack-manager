use crows_core::dirs::Os;
use crows_core::settings::Theme;
use std::io::Read;
use std::process::{Command, Stdio};
use std::time::{Duration, Instant};

const LINUX_QUERY: [&str; 11] = [
    "gdbus",
    "call",
    "--session",
    "--dest",
    "org.freedesktop.portal.Desktop",
    "--object-path",
    "/org/freedesktop/portal/desktop",
    "--method",
    "org.freedesktop.portal.Settings.Read",
    "org.freedesktop.appearance",
    "color-scheme",
];
const WINDOWS_QUERY: [&str; 5] = [
    "reg",
    "query",
    r"HKCU\Software\Microsoft\Windows\CurrentVersion\Themes\Personalize",
    "/v",
    "AppsUseLightTheme",
];
const PATIENCE: Duration = Duration::from_secs(2);

/// "dark" or "light", asking the system only when the setting says to follow it.
pub fn resolve(theme: Theme, os: Os, run: impl FnOnce(&[&str]) -> Option<String>) -> &'static str {
    match theme {
        Theme::Dark => "dark",
        Theme::Light => "light",
        Theme::System => {
            let (query, light): (&[&str], _) = match os {
                Os::Windows => (&WINDOWS_QUERY, "0x1"),
                Os::Linux => (&LINUX_QUERY, "uint32 2"),
            };
            if run(query).is_some_and(|answer| answer.contains(light)) {
                "light"
            } else {
                "dark"
            }
        }
    }
}

pub fn run(command: &[&str]) -> Option<String> {
    let (program, args) = command.split_first()?;
    let mut command = Command::new(program);
    command
        .args(args)
        .stdin(Stdio::null())
        .stdout(Stdio::piped())
        .stderr(Stdio::null());
    #[cfg(windows)]
    {
        // No console window for the query.
        std::os::windows::process::CommandExt::creation_flags(&mut command, 0x0800_0000);
    }
    let mut child = command.spawn().ok()?;
    let start = Instant::now();
    let status = loop {
        match child.try_wait().ok()? {
            Some(status) => break status,
            None if start.elapsed() < PATIENCE => std::thread::sleep(Duration::from_millis(5)),
            None => {
                let _ = child.kill();
                let _ = child.wait();
                return None;
            }
        }
    };
    let mut output = String::new();
    child.stdout?.read_to_string(&mut output).ok()?;
    status.success().then_some(output)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn a_chosen_theme_asks_nothing() {
        let never = |_: &[&str]| -> Option<String> { panic!("asked") };

        assert_eq!(resolve(Theme::Dark, Os::Linux, never), "dark");
        assert_eq!(resolve(Theme::Light, Os::Windows, never), "light");
    }

    #[test]
    fn the_system_theme_is_read_as_java_reads_it() {
        let says = |text: &'static str| move |_: &[&str]| Some(text.to_string());

        assert_eq!(
            resolve(Theme::System, Os::Linux, says("(<<uint32 2>>,)")),
            "light"
        );
        assert_eq!(
            resolve(Theme::System, Os::Linux, says("(<<uint32 1>>,)")),
            "dark"
        );
        assert_eq!(
            resolve(
                Theme::System,
                Os::Windows,
                says("AppsUseLightTheme REG_DWORD 0x1")
            ),
            "light"
        );
        assert_eq!(resolve(Theme::System, Os::Windows, |_| None), "dark");
    }

    #[cfg(unix)]
    #[test]
    fn a_command_that_fails_or_hangs_says_nothing() {
        assert_eq!(run(&["echo", "yes"]).as_deref(), Some("yes\n"));
        assert_eq!(run(&["false"]), None);
        assert_eq!(run(&["sleep", "30"]), None);
        assert_eq!(run(&["no-such-command-here"]), None);
    }
}
