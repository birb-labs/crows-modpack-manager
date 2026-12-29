use crows_core::version::Version;

#[derive(Default)]
pub struct Args {
    pub probe: bool,
    pub version: Option<Version>,
    pub parents: Vec<u32>,
}

pub fn parse(args: impl IntoIterator<Item = String>) -> Args {
    let mut read = Args::default();
    let mut args = args.into_iter().peekable();
    while let Some(arg) = args.next() {
        match arg.as_str() {
            "--probe" => read.probe = true,
            "--version" => read.version = args.next().and_then(|value| value.parse().ok()),
            "--parent" => {
                if let Some(pid) = args.peek().and_then(|value| value.parse().ok()) {
                    read.parents.push(pid);
                    args.next();
                }
            }
            _ => {}
        }
    }
    read
}

#[cfg(test)]
mod tests {
    use super::*;

    fn read(args: &[&str]) -> Args {
        parse(args.iter().map(|a| a.to_string()))
    }

    #[test]
    fn reads_what_the_bridge_passes() {
        let args = read(&[
            "--version",
            "0.5.0-alpha.1",
            "--parent",
            "12",
            "--parent",
            "34",
        ]);

        assert_eq!(args.version.unwrap().to_string(), "0.5.0-alpha.1");
        assert_eq!(args.parents, [12, 34]);
        assert!(!args.probe);
    }

    #[test]
    fn ignores_what_it_does_not_understand() {
        let args = read(&[
            "--launch",
            "x",
            "--version",
            "new",
            "--parent",
            "-1",
            "--parent",
            "--probe",
        ]);

        assert!(args.version.is_none());
        assert_eq!(args.parents, Vec::<u32>::new());
        assert!(args.probe);
    }
}
