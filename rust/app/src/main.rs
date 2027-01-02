#![cfg_attr(all(windows, not(debug_assertions)), windows_subsystem = "windows")]

mod args;
mod commands;
mod parent;
mod shelf;
mod theme;

use commands::{App, Pictures, Ready};
use crows_core::dirs::{DataDirs, Os};
use crows_core::messages::Messages;
use crows_core::settings::Settings;
use crows_modpack::instance::Instances;
use shelf::Shelf;
use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::Arc;
use std::time::Duration;
use tauri::{Manager, WindowEvent};

fn main() {
    // With OpenGL, WebKitGTK loads the graphics driver into the page: about 50 MB more to draw plain tables.
    #[cfg(target_os = "linux")]
    if std::env::var_os("GDK_GL").is_none() {
        // SAFETY: this is the first thing the program does, no other thread exists yet.
        unsafe { std::env::set_var("GDK_GL", "disable") };
    }

    let args = args::parse(
        std::env::args_os()
            .skip(1)
            .map(|arg| arg.to_string_lossy().into_owned()),
    );
    if args.probe {
        std::process::exit(if tauri::webview_version().is_ok() {
            0
        } else {
            3
        });
    }

    let env: HashMap<String, String> = std::env::vars_os()
        .filter_map(|(name, value)| Some((name.into_string().ok()?, value.into_string().ok()?)))
        .collect();
    let os = Os::current();
    let home = std::env::home_dir().unwrap_or_default();
    let dirs = DataDirs::resolve(&env, os, &home);
    let locale = sys_locale::get_locale().unwrap_or_default();
    let settings = Settings::load(&dirs.settings(), &locale, args.version.as_ref());
    // The instance this program runs from; without one, its own folder keeps nothing out of the list.
    let own = env.get("INST_DIR").filter(|dir| !dir.trim().is_empty());
    let own = own.map_or_else(|| dirs.root().to_path_buf(), PathBuf::from);
    let instances = Instances::new(Instances::locate(&env, os, &home), own);
    let shelf = Arc::new(Shelf::new(instances, dirs.root().to_path_buf()));
    let state = App {
        shelf: shelf.clone(),
        data: dirs.root().to_path_buf(),
        language: settings.language.tag(),
        theme: theme::resolve(settings.theme, os, theme::run),
        messages: Messages::load(settings.language),
        ready: Ready::default(),
    };
    let pictures = Pictures::start(shelf);
    let parents = args.parents;

    tauri::Builder::default()
        .manage(state)
        .register_asynchronous_uri_scheme_protocol("crows-img", move |_, request, responder| {
            pictures.ask(request.uri().path(), responder);
        })
        .invoke_handler(tauri::generate_handler![
            commands::bootstrap,
            commands::instances,
            commands::installed,
            commands::icons,
            commands::painted
        ])
        .on_window_event(|window, event| {
            // Closed by the user before the page reported: still a version that works.
            if let WindowEvent::CloseRequested { .. } = event {
                window.state::<App>().ready.announce(&mut std::io::stdout());
            }
        })
        .setup(move |app| {
            let handle = app.app_handle().clone();
            parent::watch(&parents, Duration::from_millis(500), move || handle.exit(0));
            Ok(())
        })
        .run(tauri::generate_context!())
        .expect("the window opens");
}
