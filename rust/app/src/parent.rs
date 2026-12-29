use std::time::Duration;

/// Calls `gone` once, as soon as any of the processes has ended.
pub fn watch(parents: &[u32], every: Duration, gone: impl FnOnce() + Send + 'static) {
    if parents.is_empty() {
        return;
    }
    let parents: Vec<Process> = parents.iter().map(|&pid| Process::new(pid)).collect();
    std::thread::spawn(move || {
        while parents.iter().all(Process::alive) {
            std::thread::sleep(every);
        }
        gone();
    });
}

#[cfg(unix)]
struct Process(u32);

#[cfg(unix)]
impl Process {
    fn new(pid: u32) -> Process {
        Process(pid)
    }

    // A zombie has ended, even while nobody has collected it.
    fn alive(&self) -> bool {
        std::fs::read_to_string(format!("/proc/{}/stat", self.0)).is_ok_and(|stat| {
            stat.rsplit_once(") ")
                .is_some_and(|(_, rest)| !rest.starts_with(['Z', 'X']))
        })
    }
}

// The handle is taken at the start, so that a reused id is not mistaken for the parent.
#[cfg(windows)]
struct Process {
    handle: usize,
    denied: bool,
}

#[cfg(windows)]
impl Process {
    fn new(pid: u32) -> Process {
        use windows_sys::Win32::Foundation::{ERROR_ACCESS_DENIED, GetLastError};
        use windows_sys::Win32::System::Threading::{OpenProcess, PROCESS_SYNCHRONIZE};
        // SAFETY: plain system calls; the handle stays open for as long as the program runs.
        let handle = unsafe { OpenProcess(PROCESS_SYNCHRONIZE, 0, pid) } as usize;
        let denied = handle == 0 && unsafe { GetLastError() } == ERROR_ACCESS_DENIED;
        Process { handle, denied }
    }

    fn alive(&self) -> bool {
        use windows_sys::Win32::Foundation::WAIT_TIMEOUT;
        use windows_sys::Win32::System::Threading::WaitForSingleObject;
        // SAFETY: the handle is null or one opened above and never closed.
        self.denied
            || self.handle != 0
                && unsafe { WaitForSingleObject(self.handle as _, 0) } == WAIT_TIMEOUT
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::process::{Command, Stdio};
    use std::sync::mpsc;
    use std::time::Duration;

    #[cfg(unix)]
    fn sleeper() -> std::process::Child {
        Command::new("sleep")
            .arg("30")
            .stdout(Stdio::null())
            .spawn()
            .unwrap()
    }

    #[cfg(windows)]
    fn sleeper() -> std::process::Child {
        Command::new("ping")
            .args(["-n", "30", "127.0.0.1"])
            .stdout(Stdio::null())
            .spawn()
            .unwrap()
    }

    #[test]
    fn fires_only_once_one_of_the_parents_is_gone() {
        let mut stays = sleeper();
        let mut goes = sleeper();
        let (gone, fired) = mpsc::channel();

        watch(
            &[stays.id(), goes.id()],
            Duration::from_millis(20),
            move || gone.send(()).unwrap(),
        );

        assert!(
            fired.recv_timeout(Duration::from_millis(200)).is_err(),
            "both are alive"
        );
        goes.kill().unwrap();
        // Not waited for yet, as whoever killed it may not have either.
        fired.recv_timeout(Duration::from_secs(5)).unwrap();
        goes.wait().unwrap();
        stays.kill().unwrap();
        stays.wait().unwrap();
    }

    #[test]
    fn without_parents_nothing_is_watched() {
        let (gone, fired) = mpsc::channel::<()>();

        watch(&[], Duration::from_millis(10), move || {
            gone.send(()).unwrap()
        });

        assert!(matches!(
            fired.recv_timeout(Duration::from_millis(100)),
            Err(mpsc::RecvTimeoutError::Disconnected)
        ));
    }
}
