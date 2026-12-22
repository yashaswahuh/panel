use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::Mutex;
use tauri::menu::{Menu, MenuItem, PredefinedMenuItem, Submenu};
use tauri::{
    AppHandle, Emitter, Manager, PhysicalPosition, PhysicalSize, State, Theme, WebviewWindow,
    WindowEvent,
};
use tauri_plugin_dialog::{DialogExt, FilePath};

pub const MIN_WINDOW_WIDTH: u32 = 760;
pub const MIN_WINDOW_HEIGHT: u32 = 540;
pub const DEFAULT_WINDOW_WIDTH: u32 = 1280;
pub const DEFAULT_WINDOW_HEIGHT: u32 = 820;

const ALLOWED_COMIC_EXTENSIONS: [&str; 4] = ["cbz", "cbr", "zip", "pdf"];
const WINDOW_STATE_FILENAME: &str = "window_state.json";

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct WindowState {
    pub x: i32,
    pub y: i32,
    pub width: u32,
    pub height: u32,
    pub maximized: bool,
}

impl Default for WindowState {
    fn default() -> Self {
        Self {
            x: 100,
            y: 80,
            width: DEFAULT_WINDOW_WIDTH,
            height: DEFAULT_WINDOW_HEIGHT,
            maximized: false,
        }
    }
}

struct LaunchFilesState(Mutex<Vec<String>>);

struct WindowStateTracker {
    state: Mutex<WindowState>,
    has_position: Mutex<bool>,
}

/// Returns true iff `path` has an allowed comic archive/document extension
/// (`.cbz`, `.cbr`, `.zip`, or `.pdf`, case-insensitive).
pub fn is_allowed_comic_extension(path: &Path) -> bool {
    path.extension()
        .and_then(|ext| ext.to_str())
        .map(|ext| {
            let lower = ext.to_ascii_lowercase();
            ALLOWED_COMIC_EXTENSIONS.contains(&lower.as_str())
        })
        .unwrap_or(false)
}

/// Filters CLI arguments, rejecting flags and non-comic paths, and keeping only
/// existing regular files with `.cbz`, `.cbr`, `.zip`, or `.pdf` extensions.
pub fn filter_comic_file_args<I, S>(args: I) -> Vec<String>
where
    I: IntoIterator<Item = S>,
    S: AsRef<str>,
{
    let mut results = Vec::new();
    for raw in args {
        let arg = raw.as_ref().trim();
        if arg.is_empty() || arg.starts_with('-') {
            continue;
        }
        let path = Path::new(arg);
        if is_allowed_comic_extension(path) && path.is_file() {
            if let Ok(canon) = fs::canonicalize(path) {
                if is_allowed_comic_extension(&canon) && canon.is_file() {
                    let display = clean_windows_verbatim_prefix(&canon);
                    if !results.contains(&display) {
                        results.push(display);
                    }
                }
            }
        }
    }
    results
}

fn clean_windows_verbatim_prefix(path: &Path) -> String {
    let s = path.to_string_lossy().to_string();
    #[cfg(windows)]
    {
        if let Some(stripped) = s.strip_prefix(r"\\?\") {
            return stripped.to_string();
        }
    }
    s
}

/// Clamps window dimensions to at least `MIN_WINDOW_WIDTH` x `MIN_WINDOW_HEIGHT`.
pub fn clamp_window_state(mut state: WindowState) -> WindowState {
    state.width = state.width.max(MIN_WINDOW_WIDTH);
    state.height = state.height.max(MIN_WINDOW_HEIGHT);
    state
}

/// Parses window state JSON safely and applies minimum size clamping.
pub fn parse_window_state(json_str: &str) -> Option<WindowState> {
    serde_json::from_str::<WindowState>(json_str)
        .ok()
        .map(clamp_window_state)
}

/// Validates that a user/IPC path is an existing regular file with an allowed comic extension.
pub fn validate_readable_comic_path(raw_path: &str) -> Result<PathBuf, String> {
    let trimmed = raw_path.trim();
    if trimmed.is_empty() {
        return Err("Empty comic file path".to_string());
    }
    let candidate = Path::new(trimmed);
    if !is_allowed_comic_extension(candidate) {
        return Err(format!(
            "Unsupported file type for '{}'. Only .cbz, .cbr, .zip, and .pdf files are allowed.",
            candidate.display()
        ));
    }
    let canonical = fs::canonicalize(candidate)
        .map_err(|err| format!("Unable to access comic file '{}': {err}", candidate.display()))?;
    if !is_allowed_comic_extension(&canonical) {
        return Err("Resolved target does not have an allowed comic extension.".to_string());
    }
    let meta = fs::metadata(&canonical)
        .map_err(|err| format!("Unable to inspect comic file: {err}"))?;
    if !meta.is_file() {
        return Err("Selected path is not a regular file.".to_string());
    }
    Ok(canonical)
}

/// Maps theme strings (`"dark"`, `"light"`, `"system"`) to Tauri `Option<Theme>`.
pub fn parse_theme_mode(theme: &str) -> Result<Option<Theme>, String> {
    match theme.trim().to_ascii_lowercase().as_str() {
        "dark" => Ok(Some(Theme::Dark)),
        "light" => Ok(Some(Theme::Light)),
        "system" | "auto" => Ok(None),
        other => Err(format!("Unsupported theme mode: {other}")),
    }
}

fn window_state_file(app: &AppHandle) -> Option<PathBuf> {
    app.path()
        .app_config_dir()
        .ok()
        .map(|dir| dir.join(WINDOW_STATE_FILENAME))
}

fn load_window_state(app: &AppHandle) -> Option<WindowState> {
    let path = window_state_file(app)?;
    let raw = fs::read_to_string(path).ok()?;
    parse_window_state(&raw)
}

fn save_window_state(app: &AppHandle, state: &WindowState) {
    let Some(path) = window_state_file(app) else {
        return;
    };
    if let Some(parent) = path.parent() {
        let _ = fs::create_dir_all(parent);
    }
    let clamped = clamp_window_state(state.clone());
    if let Ok(json) = serde_json::to_string_pretty(&clamped) {
        let _ = fs::write(path, json);
    }
}

fn is_position_on_any_monitor(window: &WebviewWindow, x: i32, y: i32) -> bool {
    let Ok(monitors) = window.available_monitors() else {
        return x > -10000 && y > -10000;
    };
    if monitors.is_empty() {
        return x > -10000 && y > -10000;
    }
    monitors.iter().any(|m| {
        let pos = m.position();
        let size = m.size();
        let right = pos.x + size.width as i32;
        let bottom = pos.y + size.height as i32;
        x >= pos.x - 100 && x < right - 80 && y >= pos.y - 40 && y < bottom - 80
    })
}

fn restore_window_state(app: &AppHandle, window: &WebviewWindow) {
    let Some(saved) = load_window_state(app) else {
        return;
    };

    let clamped = clamp_window_state(saved);
    let _ = window.set_size(PhysicalSize::new(clamped.width, clamped.height));

    if is_position_on_any_monitor(window, clamped.x, clamped.y) {
        let _ = window.set_position(PhysicalPosition::new(clamped.x, clamped.y));
        if let Some(tracker) = app.try_state::<WindowStateTracker>() {
            if let Ok(mut has_pos) = tracker.has_position.lock() {
                *has_pos = true;
            }
        }
    }

    if let Some(tracker) = app.try_state::<WindowStateTracker>() {
        if let Ok(mut state) = tracker.state.lock() {
            *state = clamped.clone();
        }
    }

    if clamped.maximized {
        let _ = window.maximize();
    }
}

fn capture_window_state(app: &AppHandle, window: &WebviewWindow) {
    let Some(tracker) = app.try_state::<WindowStateTracker>() else {
        return;
    };
    let is_minimized = window.is_minimized().unwrap_or(false);
    if is_minimized {
        return;
    }
    let is_maximized = window.is_maximized().unwrap_or(false);
    if let Ok(mut state) = tracker.state.lock() {
        state.maximized = is_maximized;
        if !is_maximized {
            if let Ok(size) = window.inner_size() {
                if size.width >= MIN_WINDOW_WIDTH && size.height >= MIN_WINDOW_HEIGHT {
                    state.width = size.width;
                    state.height = size.height;
                }
            }
            if let Ok(pos) = window.outer_position() {
                if pos.x > -10000 && pos.y > -10000 {
                    state.x = pos.x;
                    state.y = pos.y;
                    if let Ok(mut has_pos) = tracker.has_position.lock() {
                        *has_pos = true;
                    }
                }
            }
        }
    };
}

fn persist_current_window_state(app: &AppHandle, window: &WebviewWindow) {
    capture_window_state(app, window);
    if let Some(tracker) = app.try_state::<WindowStateTracker>() {
        if let Ok(state) = tracker.state.lock() {
            save_window_state(app, &state);
        }
    }
}

fn build_app_menu(app: &AppHandle) -> tauri::Result<Menu<tauri::Wry>> {
    let open_comic = MenuItem::with_id(app, "open-comic", "Open Comic...", true, Some("CmdOrCtrl+O"))?;
    let add_folder = MenuItem::with_id(
        app,
        "add-folder",
        "Add Library Folder...",
        true,
        Some("CmdOrCtrl+Shift+O"),
    )?;
    let export_sync = MenuItem::with_id(app, "export-sync", "Export Sync JSON...", true, None::<&str>)?;
    let import_sync = MenuItem::with_id(app, "import-sync", "Import Sync JSON...", true, None::<&str>)?;
    let quit = PredefinedMenuItem::quit(app, Some("Quit"))?;

    let file_menu = Submenu::with_items(
        app,
        "File",
        true,
        &[
            &open_comic,
            &add_folder,
            &PredefinedMenuItem::separator(app)?,
            &export_sync,
            &import_sync,
            &PredefinedMenuItem::separator(app)?,
            &quit,
        ],
    )?;

    let rescan_all = MenuItem::with_id(app, "rescan-library", "Rescan All", true, Some("CmdOrCtrl+R"))?;
    let find_dups = MenuItem::with_id(app, "find-duplicates", "Find Duplicates", true, None::<&str>)?;
    let manage_folders = MenuItem::with_id(app, "manage-folders", "Manage Folders", true, None::<&str>)?;

    let library_menu = Submenu::with_items(
        app,
        "Library",
        true,
        &[&rescan_all, &find_dups, &manage_folders],
    )?;

    let toggle_sidebar =
        MenuItem::with_id(app, "toggle-sidebar", "Toggle Sidebar", true, Some("CmdOrCtrl+B"))?;
    let command_palette =
        MenuItem::with_id(app, "command-palette", "Command Palette", true, Some("CmdOrCtrl+K"))?;
    let fullscreen = MenuItem::with_id(app, "toggle-fullscreen", "Fullscreen", true, Some("F11"))?;

    let view_menu = Submenu::with_items(
        app,
        "View",
        true,
        &[
            &toggle_sidebar,
            &command_palette,
            &PredefinedMenuItem::separator(app)?,
            &fullscreen,
        ],
    )?;

    // Single-key reader shortcuts (M, I, Shift+/) are handled in the web layer when not typing
    // in an input, so we show the shortcut hint without registering bare OS-level accelerators
    // that would steal keystrokes from Search/Command Palette inputs.
    let prev_page = MenuItem::with_id(app, "reader-prev", "Previous Page", true, None::<&str>)?;
    let next_page = MenuItem::with_id(app, "reader-next", "Next Page", true, None::<&str>)?;
    let cycle_mode = MenuItem::with_id(app, "reader-mode", "Cycle Mode (M)", true, None::<&str>)?;
    let info_panel = MenuItem::with_id(app, "reader-info", "Info Panel (I)", true, None::<&str>)?;
    let reader_shortcuts =
        MenuItem::with_id(app, "reader-shortcuts", "Reader Shortcuts (Shift+/)", true, None::<&str>)?;

    let reading_menu = Submenu::with_items(
        app,
        "Reading",
        true,
        &[
            &prev_page,
            &next_page,
            &cycle_mode,
            &info_panel,
            &PredefinedMenuItem::separator(app)?,
            &reader_shortcuts,
        ],
    )?;

    let help_shortcuts =
        MenuItem::with_id(app, "shortcuts", "Keyboard Shortcuts", true, None::<&str>)?;
    let about_panel = MenuItem::with_id(app, "about", "About Panel", true, None::<&str>)?;

    let help_menu = Submenu::with_items(app, "Help", true, &[&help_shortcuts, &about_panel])?;

    Menu::with_items(
        app,
        &[&file_menu, &library_menu, &view_menu, &reading_menu, &help_menu],
    )
}

#[tauri::command]
fn set_window_theme(window: WebviewWindow, theme: String) -> Result<(), String> {
    let target = parse_theme_mode(&theme)?;
    window
        .set_theme(target)
        .map_err(|err| format!("Failed to update window theme: {err}"))
}

#[tauri::command]
fn take_launch_files(state: State<'_, LaunchFilesState>) -> Vec<String> {
    let Ok(mut files) = state.0.lock() else {
        return Vec::new();
    };
    std::mem::take(&mut *files)
}

#[tauri::command]
fn read_comic_file_bytes(path: String) -> Result<Vec<u8>, String> {
    let valid = validate_readable_comic_path(&path)?;
    fs::read(&valid).map_err(|err| format!("Failed to read comic file '{}': {err}", valid.display()))
}

#[tauri::command]
async fn pick_comic_files(app: AppHandle) -> Result<Vec<String>, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let picked = app
            .dialog()
            .file()
            .set_title("Open Comic Archive")
            .add_filter("Comic Archives", &ALLOWED_COMIC_EXTENSIONS)
            .blocking_pick_files();

        let Some(files) = picked else {
            return Ok(Vec::new());
        };

        let mut paths = Vec::new();
        for fp in files {
            if let FilePath::Path(p) = fp {
                if is_allowed_comic_extension(&p) && p.is_file() {
                    paths.push(p.to_string_lossy().to_string());
                }
            }
        }
        Ok(paths)
    })
    .await
    .map_err(|err| format!("Comic picker task failed: {err}"))?
}

#[tauri::command]
async fn pick_library_folder(app: AppHandle) -> Result<Option<String>, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let picked = app
            .dialog()
            .file()
            .set_title("Select Comics Library Folder")
            .blocking_pick_folder();

        Ok(picked.and_then(|fp| match fp {
            FilePath::Path(p) => Some(p.to_string_lossy().to_string()),
            _ => None,
        }))
    })
    .await
    .map_err(|err| format!("Folder picker task failed: {err}"))?
}

fn focus_main_window(app: &AppHandle) {
    if let Some(window) = app.get_webview_window("main") {
        let _ = window.unminimize();
        let _ = window.show();
        let _ = window.set_focus();
    }
}

#[cfg_attr(mobile, tauri::mobile_entry_point)]
pub fn run() {
    let initial_files = filter_comic_file_args(std::env::args().skip(1));

    tauri::Builder::default()
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_single_instance::init(|app, argv, _cwd| {
            focus_main_window(app);
            let files = filter_comic_file_args(argv.into_iter().skip(1));
            for file_path in files {
                let _ = app.emit_to("main", "panel://open-file", file_path);
            }
        }))
        .manage(LaunchFilesState(Mutex::new(initial_files)))
        .manage(WindowStateTracker {
            state: Mutex::new(WindowState::default()),
            has_position: Mutex::new(false),
        })
        .invoke_handler(tauri::generate_handler![
            set_window_theme,
            take_launch_files,
            read_comic_file_bytes,
            pick_comic_files,
            pick_library_folder,
        ])
        .setup(|app| {
            let menu = build_app_menu(app.handle())?;
            app.set_menu(menu)?;

            if let Some(main_win) = app.get_webview_window("main") {
                restore_window_state(app.handle(), &main_win);
            }

            Ok(())
        })
        .on_menu_event(|app, event| {
            let mapped = match event.id().as_ref() {
                "reader-shortcuts" => "shortcuts",
                "import-sync" => "export-sync",
                other => other,
            };
            let _ = app.emit_to("main", "panel://menu-action", mapped);
        })
        .on_window_event(|window, event| {
            if window.label() != "main" {
                return;
            }
            let app = window.app_handle();
            if let Some(web_win) = app.get_webview_window("main") {
                match event {
                    WindowEvent::Moved(_) | WindowEvent::Resized(_) => {
                        capture_window_state(app, &web_win);
                    }
                    WindowEvent::CloseRequested { .. } | WindowEvent::Destroyed => {
                        persist_current_window_state(app, &web_win);
                    }
                    _ => {}
                }
            }
        })
        .run(tauri::generate_context!())
        .expect("error while running Panel desktop application");
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::time::{SystemTime, UNIX_EPOCH};

    fn make_temp_dir(name: &str) -> PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let dir = std::env::temp_dir().join(format!("panel_test_{name}_{nanos}"));
        fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn allowlist_accepts_only_comic_extensions() {
        for valid in ["issue.cbz", "ISSUE.CBZ", "arc.cbr", "pack.zip", "book.pdf", "a.b.PdF"] {
            assert!(
                is_allowed_comic_extension(Path::new(valid)),
                "expected {valid} to be allowed"
            );
        }

        for invalid in [
            "malware.exe",
            "app.apk",
            "script.sh",
            "batch.bat",
            "page.html",
            "cover.png",
            "notes.txt",
            "noext",
        ] {
            assert!(
                !is_allowed_comic_extension(Path::new(invalid)),
                "expected {invalid} to be rejected"
            );
        }
    }

    #[test]
    fn filter_args_keeps_only_existing_comic_files() {
        let dir = make_temp_dir("args");
        let cbz = dir.join("spiderman.cbz");
        let exe = dir.join("bad.exe");
        let missing = dir.join("missing.cbz");
        fs::write(&cbz, b"PK\x03\x04").unwrap();
        fs::write(&exe, b"MZ").unwrap();

        let filtered = filter_comic_file_args([
            "--verbose".to_string(),
            cbz.to_string_lossy().to_string(),
            cbz.to_string_lossy().to_string(), // duplicate should be deduped
            exe.to_string_lossy().to_string(),
            missing.to_string_lossy().to_string(),
            dir.to_string_lossy().to_string(), // directory rejected
        ]);

        assert_eq!(filtered.len(), 1);
        assert!(filtered[0].ends_with("spiderman.cbz"));

        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn validate_readable_comic_rejects_disallowed_and_reads_valid() {
        let dir = make_temp_dir("read");
        let cbz = dir.join("sample.cbz");
        let html = dir.join("index.html");
        fs::write(&cbz, b"PK\x05\x06").unwrap();
        fs::write(&html, b"<html></html>").unwrap();

        assert!(validate_readable_comic_path(html.to_str().unwrap()).is_err());
        assert!(validate_readable_comic_path(dir.to_str().unwrap()).is_err());
        assert!(validate_readable_comic_path("").is_err());

        let valid = validate_readable_comic_path(cbz.to_str().unwrap()).unwrap();
        assert_eq!(fs::read(valid).unwrap(), b"PK\x05\x06");

        let _ = fs::remove_dir_all(dir);
    }

    #[test]
    fn window_state_clamps_to_minimum_dimensions() {
        let raw = r#"{"x":12,"y":24,"width":320,"height":200,"maximized":true}"#;
        let parsed = parse_window_state(raw).expect("valid JSON");
        assert_eq!(parsed.width, MIN_WINDOW_WIDTH);
        assert_eq!(parsed.height, MIN_WINDOW_HEIGHT);
        assert_eq!(parsed.x, 12);
        assert_eq!(parsed.y, 24);
        assert!(parsed.maximized);

        assert!(parse_window_state("{not json").is_none());
    }

    #[test]
    fn theme_mode_parser_maps_expected_values() {
        assert_eq!(parse_theme_mode("dark").unwrap(), Some(Theme::Dark));
        assert_eq!(parse_theme_mode("LIGHT").unwrap(), Some(Theme::Light));
        assert_eq!(parse_theme_mode("system").unwrap(), None);
        assert!(parse_theme_mode("neon").is_err());
    }
}
