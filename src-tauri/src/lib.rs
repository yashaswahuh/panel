pub mod covers;
pub mod db;
pub mod downloads;
pub mod library;
pub mod metadata;
pub mod reader;
pub mod updates;
pub mod watcher;

use covers::{
    clear_cover_cache, get_asset_origin as asset_origin_impl, get_cache_stats, serve_panel_asset,
    spawn_cover_extraction, CacheStats, CoverWorkerState,
};
use db::{
    AdjacentIssues, BookmarkRecord, ComicPatch, ComicQuery, ComicQueryResult, Database,
    DuplicateGroup, FolderRecord, FolderTreeNode, ReadingListRecord, SeriesGroup, SeriesPrefs,
    SmartFilterRecord, SyncImportResult, SyncLibraryExport, TagCount,
};
use downloads::{DownloadTask, DownloadsManager};
use library::{trigger_background_scan, LibraryScanLock};
use metadata::is_allowed_comic_extension;
use reader::{ReaderSessionInfo, ReaderState};
use serde::{Deserialize, Serialize};
use std::fs;
use std::path::{Path, PathBuf};
use std::sync::atomic::AtomicBool;
use std::sync::{Arc, Mutex};
use tauri::menu::{Menu, MenuItem, PredefinedMenuItem};
#[cfg(not(target_os = "windows"))]
use tauri::menu::Submenu;
use tauri::tray::{MouseButton, MouseButtonState, TrayIconBuilder, TrayIconEvent};
use tauri::{
    AppHandle, Emitter, Manager, PhysicalPosition, PhysicalSize, State, Theme, WebviewWindow,
    WindowEvent,
};
use tauri_plugin_dialog::{DialogExt, FilePath};
use watcher::{sync_watcher_with_db, WatcherState};

pub const MIN_WINDOW_WIDTH: u32 = 760;
pub const MIN_WINDOW_HEIGHT: u32 = 540;
pub const DEFAULT_WINDOW_WIDTH: u32 = 1280;
pub const DEFAULT_WINDOW_HEIGHT: u32 = 820;

const WINDOW_STATE_FILENAME: &str = "window_state.json";
const DESKTOP_PREFS_FILENAME: &str = "desktop_prefs.json";
const TRAY_ID: &str = "panel-tray";

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct DesktopPrefs {
    pub tray_enabled: bool,
    pub scan_on_startup: bool,
    pub auto_crop_default: bool,
}

impl Default for DesktopPrefs {
    fn default() -> Self {
        Self {
            tray_enabled: false,
            scan_on_startup: true,
            auto_crop_default: false,
        }
    }
}

struct DesktopPrefsState(Mutex<DesktopPrefs>);

/// Accepts an `i64` encoded as either a JSON number or a decimal string (from DOM `data-*` attributes).
#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct FlexId(pub i64);

impl<'de> serde::Deserialize<'de> for FlexId {
    fn deserialize<D>(deserializer: D) -> Result<Self, D::Error>
    where
        D: serde::Deserializer<'de>,
    {
        struct FlexIdVisitor;
        impl<'de> serde::de::Visitor<'de> for FlexIdVisitor {
            type Value = FlexId;
            fn expecting(&self, f: &mut std::fmt::Formatter) -> std::fmt::Result {
                f.write_str("an integer or numeric string ID")
            }
            fn visit_i64<E: serde::de::Error>(self, v: i64) -> Result<FlexId, E> {
                Ok(FlexId(v))
            }
            fn visit_u64<E: serde::de::Error>(self, v: u64) -> Result<FlexId, E> {
                i64::try_from(v).map(FlexId).map_err(E::custom)
            }
            fn visit_str<E: serde::de::Error>(self, v: &str) -> Result<FlexId, E> {
                v.trim()
                    .parse::<i64>()
                    .map(FlexId)
                    .map_err(|_| E::custom(format!("invalid numeric id '{v}'")))
            }
        }
        deserializer.deserialize_any(FlexIdVisitor)
    }
}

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

fn desktop_prefs_file(app: &AppHandle) -> Option<PathBuf> {
    app.path()
        .app_config_dir()
        .ok()
        .map(|dir| dir.join(DESKTOP_PREFS_FILENAME))
}

fn load_desktop_prefs(app: &AppHandle) -> DesktopPrefs {
    let Some(path) = desktop_prefs_file(app) else {
        return DesktopPrefs::default();
    };
    let Ok(raw) = fs::read_to_string(path) else {
        return DesktopPrefs::default();
    };
    serde_json::from_str::<DesktopPrefs>(&raw).unwrap_or_default()
}

fn save_desktop_prefs(app: &AppHandle, prefs: &DesktopPrefs) {
    let Some(path) = desktop_prefs_file(app) else {
        return;
    };
    if let Some(parent) = path.parent() {
        let _ = fs::create_dir_all(parent);
    }
    if let Ok(json) = serde_json::to_string_pretty(prefs) {
        let _ = fs::write(path, json);
    }
}

fn apply_tray_visibility(app: &AppHandle, enabled: bool) -> Result<(), String> {
    if let Some(tray) = app.tray_by_id(TRAY_ID) {
        return tray
            .set_visible(enabled)
            .map_err(|e| format!("Failed to toggle tray icon visibility: {e}"));
    }
    if !enabled {
        return Ok(());
    }

    let continue_item = MenuItem::with_id(
        app,
        "tray-continue",
        "Continue Reading",
        true,
        None::<&str>,
    )
    .map_err(|e| format!("Tray menu error: {e}"))?;
    let library_item =
        MenuItem::with_id(app, "tray-library", "Open Library", true, None::<&str>)
            .map_err(|e| format!("Tray menu error: {e}"))?;
    let quit_item = MenuItem::with_id(app, "tray-quit", "Quit Panel", true, None::<&str>)
        .map_err(|e| format!("Tray menu error: {e}"))?;
    let sep = PredefinedMenuItem::separator(app).map_err(|e| format!("Tray menu error: {e}"))?;
    let tray_menu = Menu::with_items(app, &[&continue_item, &library_item, &sep, &quit_item])
        .map_err(|e| format!("Tray menu error: {e}"))?;

    let mut builder = TrayIconBuilder::with_id(TRAY_ID)
        .menu(&tray_menu)
        .tooltip("Panel — Comic Reader & Library")
        .show_menu_on_left_click(false)
        .on_menu_event(|app, event| match event.id().as_ref() {
            "tray-continue" => {
                focus_main_window(app);
                let _ = app.emit_to("main", "panel://tray-action", "continue-reading");
            }
            "tray-library" => {
                focus_main_window(app);
                let _ = app.emit_to("main", "panel://tray-action", "open-library");
            }
            "tray-quit" => {
                app.exit(0);
            }
            _ => {}
        })
        .on_tray_icon_event(|tray, event| {
            if let TrayIconEvent::Click {
                button: MouseButton::Left,
                button_state: MouseButtonState::Up,
                ..
            } = event
            {
                focus_main_window(tray.app_handle());
            }
        });

    if let Some(icon) = app.default_window_icon().cloned() {
        builder = builder.icon(icon);
    }

    builder
        .build(app)
        .map_err(|e| format!("Failed to build system tray icon: {e}"))?;
    Ok(())
}

#[cfg(not(target_os = "windows"))]
fn build_app_menu(app: &AppHandle) -> tauri::Result<Menu<tauri::Wry>> {
    let open_comic =
        MenuItem::with_id(app, "open-comic", "Open Comic...", true, Some("CmdOrCtrl+O"))?;
    let add_folder = MenuItem::with_id(
        app,
        "add-folder",
        "Add Library Folder...",
        true,
        Some("CmdOrCtrl+Shift+O"),
    )?;
    let export_sync =
        MenuItem::with_id(app, "export-sync", "Export Sync JSON...", true, None::<&str>)?;
    let import_sync =
        MenuItem::with_id(app, "import-sync", "Import Sync JSON...", true, None::<&str>)?;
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

    let rescan_all =
        MenuItem::with_id(app, "rescan-library", "Rescan All", true, Some("CmdOrCtrl+R"))?;
    let find_dups =
        MenuItem::with_id(app, "find-duplicates", "Find Duplicates", true, None::<&str>)?;
    let manage_folders =
        MenuItem::with_id(app, "manage-folders", "Manage Folders", true, None::<&str>)?;

    let library_menu = Submenu::with_items(
        app,
        "Library",
        true,
        &[&rescan_all, &find_dups, &manage_folders],
    )?;

    let toggle_sidebar =
        MenuItem::with_id(app, "toggle-sidebar", "Toggle Sidebar", true, Some("CmdOrCtrl+B"))?;
    let command_palette = MenuItem::with_id(
        app,
        "command-palette",
        "Command Palette",
        true,
        Some("CmdOrCtrl+K"),
    )?;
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

    let prev_page = MenuItem::with_id(app, "reader-prev", "Previous Page", true, None::<&str>)?;
    let next_page = MenuItem::with_id(app, "reader-next", "Next Page", true, None::<&str>)?;
    let cycle_mode = MenuItem::with_id(app, "reader-mode", "Cycle Mode (M)", true, None::<&str>)?;
    let info_panel = MenuItem::with_id(app, "reader-info", "Info Panel (I)", true, None::<&str>)?;
    let reader_shortcuts = MenuItem::with_id(
        app,
        "reader-shortcuts",
        "Reader Shortcuts (Shift+/)",
        true,
        None::<&str>,
    )?;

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

#[tauri::command(rename_all = "snake_case")]
fn set_window_theme(window: WebviewWindow, theme: String) -> Result<(), String> {
    let target = parse_theme_mode(&theme)?;
    window
        .set_theme(target)
        .map_err(|err| format!("Failed to update window theme: {err}"))
}

#[tauri::command(rename_all = "snake_case")]
fn window_minimize(window: WebviewWindow) -> Result<(), String> {
    window
        .minimize()
        .map_err(|err| format!("Failed to minimize window: {err}"))
}

#[tauri::command(rename_all = "snake_case")]
fn window_toggle_maximize(app: AppHandle, window: WebviewWindow) -> Result<bool, String> {
    let is_max = window
        .is_maximized()
        .map_err(|err| format!("Failed to inspect window maximize state: {err}"))?;
    if is_max {
        window
            .unmaximize()
            .map_err(|err| format!("Failed to unmaximize window: {err}"))?;
    } else {
        window
            .maximize()
            .map_err(|err| format!("Failed to maximize window: {err}"))?;
    }
    let next = !is_max;
    let _ = app.emit_to("main", "panel://window-maximized", next);
    Ok(next)
}

#[tauri::command(rename_all = "snake_case")]
fn window_close(window: WebviewWindow) -> Result<(), String> {
    window
        .close()
        .map_err(|err| format!("Failed to close window: {err}"))
}

#[tauri::command(rename_all = "snake_case")]
fn window_is_maximized(window: WebviewWindow) -> bool {
    window.is_maximized().unwrap_or(false)
}

#[tauri::command(rename_all = "snake_case")]
fn take_launch_files(state: State<'_, LaunchFilesState>) -> Vec<String> {
    let Ok(mut files) = state.0.lock() else {
        return Vec::new();
    };
    std::mem::take(&mut *files)
}

#[tauri::command(rename_all = "snake_case")]
fn read_comic_file_bytes(path: String) -> Result<Vec<u8>, String> {
    let valid = validate_readable_comic_path(&path)?;
    fs::read(&valid).map_err(|err| format!("Failed to read comic file '{}': {err}", valid.display()))
}

#[tauri::command(rename_all = "snake_case")]
async fn pick_comic_files(app: AppHandle) -> Result<Vec<String>, String> {
    tauri::async_runtime::spawn_blocking(move || {
        let picked = app
            .dialog()
            .file()
            .set_title("Open Comic Archive")
            .add_filter("Comic Archives", &metadata::ALLOWED_COMIC_EXTENSIONS)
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

#[tauri::command(rename_all = "snake_case")]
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

#[tauri::command(rename_all = "snake_case")]
fn get_asset_origin() -> String {
    asset_origin_impl()
}

#[tauri::command(rename_all = "snake_case")]
fn library_list_folders(db: State<'_, Arc<Database>>) -> Result<Vec<FolderRecord>, String> {
    db.list_folders()
}

#[tauri::command(rename_all = "snake_case")]
fn library_add_folder(
    app: AppHandle,
    db: State<'_, Arc<Database>>,
    path: String,
    label: Option<String>,
) -> Result<FolderRecord, String> {
    let dir = Path::new(path.trim());
    if !dir.is_dir() {
        return Err(format!("Selected folder does not exist: {}", dir.display()));
    }
    let canon = fs::canonicalize(dir).unwrap_or_else(|_| dir.to_path_buf());
    let clean = clean_windows_verbatim_prefix(&canon);
    let record = db.add_folder(&clean, label.as_deref())?;
    sync_watcher_with_db(&app);
    trigger_background_scan(&app, Some(record.id));
    Ok(record)
}

#[tauri::command(rename_all = "snake_case")]
fn library_remove_folder(
    app: AppHandle,
    db: State<'_, Arc<Database>>,
    folder_id: FlexId,
) -> Result<(), String> {
    db.remove_folder(folder_id.0)?;
    sync_watcher_with_db(&app);
    let _ = app.emit(
        "panel://library-updated",
        serde_json::json!({ "folder_id": folder_id.0 }),
    );
    Ok(())
}

#[tauri::command(rename_all = "snake_case")]
fn library_scan(app: AppHandle, folder_id: Option<FlexId>) -> Result<(), String> {
    trigger_background_scan(&app, folder_id.map(|f| f.0));
    Ok(())
}

#[tauri::command(rename_all = "snake_case")]
fn library_get_folder_tree(
    db: State<'_, Arc<Database>>,
    folder_id: Option<FlexId>,
) -> Result<Vec<FolderTreeNode>, String> {
    db.get_folder_tree(folder_id.map(|f| f.0))
}

#[allow(clippy::too_many_arguments)]
#[tauri::command(rename_all = "snake_case")]
fn library_query_comics(
    db: State<'_, Arc<Database>>,
    search: Option<String>,
    folder_id: Option<FlexId>,
    folder_path: Option<String>,
    section: Option<String>,
    list_id: Option<FlexId>,
    publisher: Option<String>,
    status: Option<String>,
    year: Option<i64>,
    tag: Option<String>,
    series: Option<String>,
    sort_by: Option<String>,
    sort_dir: Option<String>,
    offset: Option<i64>,
    limit: Option<i64>,
) -> Result<ComicQueryResult, String> {
    db.query_comics(&ComicQuery {
        search,
        folder_id: folder_id.map(|f| f.0),
        folder_path,
        section,
        list_id: list_id.map(|l| l.0),
        publisher,
        status,
        year,
        tag,
        series,
        sort_by,
        sort_dir,
        offset,
        limit,
    })
}

#[tauri::command(rename_all = "snake_case")]
fn library_get_series_groups(
    db: State<'_, Arc<Database>>,
    search: Option<String>,
    folder_id: Option<FlexId>,
    status: Option<String>,
    publisher: Option<String>,
) -> Result<Vec<SeriesGroup>, String> {
    db.get_series_groups(
        search.as_deref(),
        folder_id.map(|f| f.0),
        status.as_deref(),
        publisher.as_deref(),
    )
}

#[tauri::command(rename_all = "snake_case")]
fn library_update_comics(
    app: AppHandle,
    db: State<'_, Arc<Database>>,
    comic_ids: Vec<FlexId>,
    patch: ComicPatch,
) -> Result<usize, String> {
    let raw_ids: Vec<i64> = comic_ids.into_iter().map(|c| c.0).collect();
    let updated = db.update_comics(&raw_ids, &patch)?;
    let _ = app.emit(
        "panel://library-updated",
        serde_json::json!({ "updated": updated }),
    );
    Ok(updated)
}

#[tauri::command(rename_all = "snake_case")]
fn library_remove_comics(
    app: AppHandle,
    db: State<'_, Arc<Database>>,
    comic_ids: Vec<FlexId>,
) -> Result<usize, String> {
    let raw_ids: Vec<i64> = comic_ids.into_iter().map(|c| c.0).collect();
    let removed = db.remove_comics(&raw_ids)?;
    let _ = app.emit(
        "panel://library-updated",
        serde_json::json!({ "removed": removed }),
    );
    Ok(removed)
}

#[tauri::command(rename_all = "snake_case")]
fn library_find_duplicates(
    db: State<'_, Arc<Database>>,
    mode: Option<String>,
) -> Result<Vec<DuplicateGroup>, String> {
    db.find_duplicates(mode.as_deref())
}

#[tauri::command(rename_all = "snake_case")]
fn library_get_lists(db: State<'_, Arc<Database>>) -> Result<Vec<ReadingListRecord>, String> {
    db.get_lists()
}

#[tauri::command(rename_all = "snake_case")]
fn library_create_list(
    db: State<'_, Arc<Database>>,
    name: String,
    description: Option<String>,
) -> Result<ReadingListRecord, String> {
    db.create_list(&name, description.as_deref())
}

#[tauri::command(rename_all = "snake_case")]
fn library_delete_list(db: State<'_, Arc<Database>>, list_id: FlexId) -> Result<(), String> {
    db.delete_list(list_id.0)
}

#[tauri::command(rename_all = "snake_case")]
fn library_add_to_list(
    db: State<'_, Arc<Database>>,
    list_id: FlexId,
    comic_ids: Vec<FlexId>,
) -> Result<(), String> {
    let raw_ids: Vec<i64> = comic_ids.into_iter().map(|c| c.0).collect();
    db.add_to_list(list_id.0, &raw_ids)
}

#[tauri::command(rename_all = "snake_case")]
fn library_remove_from_list(
    db: State<'_, Arc<Database>>,
    list_id: FlexId,
    comic_ids: Vec<FlexId>,
) -> Result<(), String> {
    let raw_ids: Vec<i64> = comic_ids.into_iter().map(|c| c.0).collect();
    db.remove_from_list(list_id.0, &raw_ids)
}

#[tauri::command(rename_all = "snake_case")]
fn library_reorder_list(
    db: State<'_, Arc<Database>>,
    list_id: FlexId,
    comic_ids: Vec<FlexId>,
) -> Result<(), String> {
    let raw_ids: Vec<i64> = comic_ids.into_iter().map(|c| c.0).collect();
    db.reorder_list(list_id.0, &raw_ids)
}

#[tauri::command(rename_all = "snake_case")]
fn library_tags_list(db: State<'_, Arc<Database>>) -> Result<Vec<TagCount>, String> {
    db.tags_list()
}

#[tauri::command(rename_all = "snake_case")]
fn library_list_smart_filters(
    db: State<'_, Arc<Database>>,
) -> Result<Vec<SmartFilterRecord>, String> {
    db.list_smart_filters()
}

#[tauri::command(rename_all = "snake_case")]
fn library_save_smart_filter(
    db: State<'_, Arc<Database>>,
    id: Option<FlexId>,
    name: String,
    query_json: String,
) -> Result<SmartFilterRecord, String> {
    db.save_smart_filter(id.map(|i| i.0), &name, &query_json)
}

#[tauri::command(rename_all = "snake_case")]
fn library_delete_smart_filter(
    db: State<'_, Arc<Database>>,
    filter_id: FlexId,
) -> Result<(), String> {
    db.delete_smart_filter(filter_id.0)
}

#[tauri::command(rename_all = "snake_case")]
fn library_show_in_folder(db: State<'_, Arc<Database>>, comic_id: FlexId) -> Result<(), String> {
    let Some((raw_path, _, _)) = db.get_comic_path_and_format(comic_id.0)? else {
        return Err("Comic not found in library.".to_string());
    };
    let valid = validate_readable_comic_path(&raw_path)?;
    let clean = clean_windows_verbatim_prefix(&valid);

    #[cfg(target_os = "windows")]
    {
        use std::os::windows::process::CommandExt;
        let escaped = clean.replace('"', "");
        std::process::Command::new("explorer.exe")
            .raw_arg(format!("/select,\"{escaped}\""))
            .spawn()
            .map_err(|e| format!("Failed to open Explorer: {e}"))?;
    }
    #[cfg(target_os = "macos")]
    {
        std::process::Command::new("open")
            .args(["-R", &clean])
            .spawn()
            .map_err(|e| format!("Failed to open Finder: {e}"))?;
    }
    #[cfg(all(unix, not(target_os = "macos")))]
    {
        if let Some(parent) = Path::new(&clean).parent() {
            std::process::Command::new("xdg-open")
                .arg(parent)
                .spawn()
                .map_err(|e| format!("Failed to open file manager: {e}"))?;
        }
    }
    Ok(())
}

#[tauri::command(rename_all = "snake_case")]
fn library_get_cache_stats(cover_state: State<'_, CoverWorkerState>) -> CacheStats {
    get_cache_stats(&cover_state.cache_dir)
}

#[tauri::command(rename_all = "snake_case")]
fn library_clear_cover_cache(
    app: AppHandle,
    db: State<'_, Arc<Database>>,
    cover_state: State<'_, CoverWorkerState>,
) -> Result<(), String> {
    clear_cover_cache(&db, &cover_state.cache_dir)?;
    spawn_cover_extraction(&app);
    Ok(())
}

#[tauri::command(rename_all = "snake_case")]
fn reader_open_comic(
    db: State<'_, Arc<Database>>,
    reader: State<'_, Arc<ReaderState>>,
    comic_id: Option<FlexId>,
    path: Option<String>,
) -> Result<ReaderSessionInfo, String> {
    reader.open_comic_session(&db, comic_id.map(|c| c.0), path.as_deref())
}

#[tauri::command(rename_all = "snake_case")]
fn reader_preload_pages(
    reader: State<'_, Arc<ReaderState>>,
    session_id: String,
    page_index: usize,
) -> Result<(), String> {
    ReaderState::spawn_preload(Arc::clone(reader.inner()), session_id, page_index);
    Ok(())
}

#[tauri::command(rename_all = "snake_case")]
fn reader_close_session(
    reader: State<'_, Arc<ReaderState>>,
    session_id: String,
) -> Result<(), String> {
    reader.close_session(&session_id);
    Ok(())
}

#[tauri::command(rename_all = "snake_case")]
fn reader_save_progress(
    app: AppHandle,
    db: State<'_, Arc<Database>>,
    comic_id: FlexId,
    current_page: i64,
    page_count: Option<i64>,
    saved_zoom: Option<f64>,
    read_status: Option<String>,
) -> Result<(), String> {
    db.update_comic_progress(
        comic_id.0,
        current_page,
        page_count,
        saved_zoom,
        read_status.as_deref(),
    )?;
    let _ = app.emit(
        "panel://library-updated",
        serde_json::json!({ "comic_id": comic_id.0 }),
    );
    Ok(())
}

#[tauri::command(rename_all = "snake_case")]
fn reader_toggle_bookmark(
    db: State<'_, Arc<Database>>,
    comic_id: FlexId,
    page: i64,
    label: Option<String>,
) -> Result<Vec<BookmarkRecord>, String> {
    db.toggle_bookmark(comic_id.0, page, label.as_deref())
}

#[tauri::command(rename_all = "snake_case")]
fn reader_list_bookmarks(
    db: State<'_, Arc<Database>>,
    comic_id: FlexId,
) -> Result<Vec<BookmarkRecord>, String> {
    db.list_bookmarks(comic_id.0)
}

#[tauri::command(rename_all = "snake_case")]
fn reader_set_series_prefs(
    db: State<'_, Arc<Database>>,
    series_key: String,
    mode: String,
    fit: String,
    bg: String,
) -> Result<SeriesPrefs, String> {
    db.set_series_prefs(&series_key, &mode, &fit, &bg)
}

#[tauri::command(rename_all = "snake_case")]
fn reader_get_adjacent_issues(
    db: State<'_, Arc<Database>>,
    comic_id: FlexId,
) -> Result<AdjacentIssues, String> {
    db.get_adjacent_issues(comic_id.0)
}

#[tauri::command(rename_all = "snake_case")]
fn downloads_enqueue(
    app: AppHandle,
    db: State<'_, Arc<Database>>,
    downloads: State<'_, Arc<DownloadsManager>>,
    url: String,
    title: Option<String>,
    allow_extensionless: Option<bool>,
    folder_id: Option<FlexId>,
    dest_dir: Option<String>,
    add_to_library: Option<bool>,
) -> Result<DownloadTask, String> {
    downloads.enqueue(
        &app,
        db.inner(),
        url,
        title,
        allow_extensionless.unwrap_or(false),
        folder_id.map(|f| f.0),
        dest_dir,
        add_to_library.unwrap_or(true),
    )
}

#[tauri::command(rename_all = "snake_case")]
fn downloads_get_default_dir(app: AppHandle) -> Result<String, String> {
    let dir = downloads::default_download_dir(&app);
    let raw = dir.to_string_lossy().to_string();
    Ok(raw.strip_prefix(r"\\?\").unwrap_or(&raw).to_string())
}

#[tauri::command(rename_all = "snake_case")]
fn downloads_list(downloads: State<'_, Arc<DownloadsManager>>) -> Vec<DownloadTask> {
    downloads.list()
}

#[tauri::command(rename_all = "snake_case")]
fn downloads_pause(
    app: AppHandle,
    downloads: State<'_, Arc<DownloadsManager>>,
    id: String,
) -> Result<(), String> {
    downloads.pause(&app, &id)
}

#[tauri::command(rename_all = "snake_case")]
fn downloads_resume(
    app: AppHandle,
    downloads: State<'_, Arc<DownloadsManager>>,
    id: String,
) -> Result<(), String> {
    downloads.resume(&app, &id)
}

#[tauri::command(rename_all = "snake_case")]
fn downloads_cancel(
    app: AppHandle,
    downloads: State<'_, Arc<DownloadsManager>>,
    id: String,
) -> Result<(), String> {
    downloads.cancel(&app, &id)
}

#[tauri::command(rename_all = "snake_case")]
fn downloads_retry(
    app: AppHandle,
    downloads: State<'_, Arc<DownloadsManager>>,
    id: String,
) -> Result<(), String> {
    downloads.retry(&app, &id)
}

#[tauri::command(rename_all = "snake_case")]
fn downloads_remove(
    app: AppHandle,
    downloads: State<'_, Arc<DownloadsManager>>,
    id: String,
) -> bool {
    downloads.remove(&app, &id)
}

#[tauri::command(rename_all = "snake_case")]
fn downloads_clear_completed(downloads: State<'_, Arc<DownloadsManager>>) -> usize {
    downloads.clear_completed()
}

#[tauri::command(rename_all = "snake_case")]
fn downloads_show_in_folder(
    downloads: State<'_, Arc<DownloadsManager>>,
    id: String,
) -> Result<(), String> {
    let task = downloads
        .list()
        .into_iter()
        .find(|t| t.id == id)
        .ok_or_else(|| "Download not found.".to_string())?;
    let clean = task.dest_path.strip_prefix(r"\\?\").unwrap_or(&task.dest_path).to_string();
    let p = Path::new(&clean);
    if !p.exists() {
        return Err("Downloaded file does not exist on disk.".to_string());
    }
    #[cfg(target_os = "windows")]
    {
        use std::os::windows::process::CommandExt;
        let escaped = clean.replace('"', "");
        std::process::Command::new("explorer.exe")
            .raw_arg(format!("/select,\"{escaped}\""))
            .spawn()
            .map_err(|e| format!("Failed to open Explorer: {e}"))?;
    }
    #[cfg(target_os = "macos")]
    {
        std::process::Command::new("open")
            .args(["-R", &clean])
            .spawn()
            .map_err(|e| format!("Failed to open Finder: {e}"))?;
    }
    #[cfg(all(unix, not(target_os = "macos")))]
    {
        if let Some(parent) = p.parent() {
            std::process::Command::new("xdg-open")
                .arg(parent)
                .spawn()
                .map_err(|e| format!("Failed to open file manager: {e}"))?;
        }
    }
    Ok(())
}

#[tauri::command(rename_all = "snake_case")]
async fn source_fetch_wp_search(host: String, query: String) -> Result<String, String> {
    let host_norm = host.trim().to_ascii_lowercase();
    if host_norm != "getcomics.org" && host_norm != "comics.codes" {
        return Err(format!("Unsupported search host: {host_norm}"));
    }
    let q = query.trim();
    if q.is_empty() {
        return Ok("[]".to_string());
    }
    let url = reqwest::Url::parse_with_params(
        &format!("https://{host_norm}/wp-json/wp/v2/search"),
        &[("search", q), ("per_page", "8"), ("_fields", "url,title")],
    )
    .map_err(|e| format!("Failed to build search URL: {e}"))?;
    let client = reqwest::Client::builder()
        .user_agent("PanelDesktop/0.3.1")
        .timeout(std::time::Duration::from_secs(12))
        .build()
        .map_err(|e| format!("HTTP client error: {e}"))?;
    let resp = client
        .get(url)
        .send()
        .await
        .map_err(|e| format!("Search request failed: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!("HTTP {}", resp.status()));
    }
    resp.text()
        .await
        .map_err(|e| format!("Failed to read response: {e}"))
}

#[tauri::command(rename_all = "snake_case")]
async fn source_fetch_page_html(url: String) -> Result<String, String> {
    let trimmed = url.trim();
    let parsed = reqwest::Url::parse(trimmed).map_err(|_| "Invalid page URL.".to_string())?;
    if parsed.scheme() != "http" && parsed.scheme() != "https" {
        return Err("Unsupported URL scheme.".to_string());
    }
    let host = parsed.host_str().unwrap_or("").to_ascii_lowercase();
    if host != "getcomics.org" && host != "www.getcomics.org" {
        return Err("Unsupported page host.".to_string());
    }
    let low = trimmed.to_ascii_lowercase();
    if low.contains("?s=")
        || low.contains("/?s=")
        || low.contains("/dls/")
        || low.contains("/cat/")
        || low.contains("/tag/")
        || low.contains("/how-to-download")
    {
        return Err("URL is not a comic post page.".to_string());
    }
    let path = parsed.path().trim_matches('/');
    if path.is_empty() || path.to_ascii_lowercase().starts_with("page/") {
        return Err("URL is not a comic post page.".to_string());
    }
    let client = reqwest::Client::builder()
        .user_agent("PanelDesktop/0.3.1")
        .timeout(std::time::Duration::from_secs(12))
        .build()
        .map_err(|e| format!("HTTP client error: {e}"))?;
    let resp = client
        .get(parsed)
        .send()
        .await
        .map_err(|e| format!("Page request failed: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!("HTTP {}", resp.status()));
    }
    resp.text()
        .await
        .map_err(|e| format!("Failed to read page HTML: {e}"))
}

#[tauri::command(rename_all = "snake_case")]
fn open_external_url(url: String) -> Result<(), String> {
    let trimmed = url.trim();
    let parsed = reqwest::Url::parse(trimmed).map_err(|_| "Invalid external URL.".to_string())?;
    if parsed.scheme() != "http" && parsed.scheme() != "https" {
        return Err("Only http:// and https:// URLs can be opened externally.".to_string());
    }
    let safe_url = parsed.to_string();
    #[cfg(target_os = "windows")]
    {
        std::process::Command::new("explorer.exe")
            .arg(&safe_url)
            .spawn()
            .map_err(|e| format!("Failed to open browser: {e}"))?;
    }
    #[cfg(target_os = "macos")]
    {
        std::process::Command::new("open")
            .arg(&safe_url)
            .spawn()
            .map_err(|e| format!("Failed to open browser: {e}"))?;
    }
    #[cfg(all(unix, not(target_os = "macos")))]
    {
        std::process::Command::new("xdg-open")
            .arg(&safe_url)
            .spawn()
            .map_err(|e| format!("Failed to open browser: {e}"))?;
    }
    Ok(())
}

#[tauri::command(rename_all = "snake_case")]
async fn updates_check(include_prerelease: Option<bool>) -> Result<updates::UpdateInfo, String> {
    updates::check_for_updates(include_prerelease.unwrap_or(false)).await
}

#[tauri::command(rename_all = "snake_case")]
async fn updates_download_and_install(
    app: AppHandle,
    url: String,
    filename: String,
) -> Result<String, String> {
    updates::download_and_launch_update(app, url, filename).await
}

#[tauri::command(rename_all = "snake_case")]
fn get_desktop_prefs(state: State<'_, DesktopPrefsState>) -> DesktopPrefs {
    state
        .0
        .lock()
        .map(|g| g.clone())
        .unwrap_or_default()
}

#[tauri::command(rename_all = "snake_case")]
fn set_desktop_prefs(
    app: AppHandle,
    state: State<'_, DesktopPrefsState>,
    tray_enabled: Option<bool>,
    scan_on_startup: Option<bool>,
    auto_crop_default: Option<bool>,
) -> Result<DesktopPrefs, String> {
    let mut updated = state
        .0
        .lock()
        .map_err(|_| "Desktop prefs lock poisoned".to_string())?;
    if let Some(v) = tray_enabled {
        apply_tray_visibility(&app, v)?;
        updated.tray_enabled = v;
    }
    if let Some(v) = scan_on_startup {
        updated.scan_on_startup = v;
    }
    if let Some(v) = auto_crop_default {
        updated.auto_crop_default = v;
    }
    save_desktop_prefs(&app, &updated);
    Ok(updated.clone())
}

#[tauri::command(rename_all = "snake_case")]
fn set_tray_enabled(
    app: AppHandle,
    state: State<'_, DesktopPrefsState>,
    enabled: bool,
) -> Result<DesktopPrefs, String> {
    apply_tray_visibility(&app, enabled)?;
    let mut updated = state
        .0
        .lock()
        .map_err(|_| "Desktop prefs lock poisoned".to_string())?;
    updated.tray_enabled = enabled;
    save_desktop_prefs(&app, &updated);
    Ok(updated.clone())
}

#[tauri::command(rename_all = "snake_case")]
fn sync_export_library_state(
    db: State<'_, Arc<Database>>,
) -> Result<SyncLibraryExport, String> {
    db.sync_export_library_state()
}

#[tauri::command(rename_all = "snake_case")]
fn sync_import_library_state(
    app: AppHandle,
    db: State<'_, Arc<Database>>,
    payload: serde_json::Value,
) -> Result<SyncImportResult, String> {
    let res = db.sync_import_library_state(&payload)?;
    let _ = app.emit(
        "panel://library-updated",
        serde_json::json!({ "synced": res.updated_comics }),
    );
    Ok(res)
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
        .register_uri_scheme_protocol("panel-asset", |ctx, request| {
            serve_panel_asset(ctx.app_handle(), request.uri())
        })
        .manage(LaunchFilesState(Mutex::new(initial_files)))
        .manage(LibraryScanLock(Mutex::new(())))
        .manage(Arc::new(ReaderState::new()))
        .manage(Arc::new(DownloadsManager::new()))
        .manage(WindowStateTracker {
            state: Mutex::new(WindowState::default()),
            has_position: Mutex::new(false),
        })
        .invoke_handler(tauri::generate_handler![
            set_window_theme,
            window_minimize,
            window_toggle_maximize,
            window_close,
            window_is_maximized,
            take_launch_files,
            read_comic_file_bytes,
            pick_comic_files,
            pick_library_folder,
            get_asset_origin,
            library_list_folders,
            library_add_folder,
            library_remove_folder,
            library_scan,
            library_get_folder_tree,
            library_query_comics,
            library_get_series_groups,
            library_update_comics,
            library_remove_comics,
            library_find_duplicates,
            library_get_lists,
            library_create_list,
            library_delete_list,
            library_add_to_list,
            library_remove_from_list,
            library_reorder_list,
            library_tags_list,
            library_list_smart_filters,
            library_save_smart_filter,
            library_delete_smart_filter,
            library_show_in_folder,
            library_get_cache_stats,
            library_clear_cover_cache,
            reader_open_comic,
            reader_preload_pages,
            reader_close_session,
            reader_save_progress,
            reader_toggle_bookmark,
            reader_list_bookmarks,
            reader_set_series_prefs,
            reader_get_adjacent_issues,
            downloads_enqueue,
            downloads_get_default_dir,
            downloads_list,
            downloads_pause,
            downloads_resume,
            downloads_cancel,
            downloads_retry,
            downloads_remove,
            downloads_clear_completed,
            downloads_show_in_folder,
            source_fetch_wp_search,
            source_fetch_page_html,
            open_external_url,
            updates_check,
            updates_download_and_install,
            get_desktop_prefs,
            set_desktop_prefs,
            set_tray_enabled,
            sync_export_library_state,
            sync_import_library_state,
        ])
        .setup(|app| {
            let data_dir = app
                .path()
                .app_data_dir()
                .map_err(|e| format!("Cannot resolve app_data_dir: {e}"))?;
            let db_path = data_dir.join("panel_library.db");
            let db = Arc::new(Database::open(&db_path)?);

            let cache_dir = app
                .path()
                .app_cache_dir()
                .map_err(|e| format!("Cannot resolve app_cache_dir: {e}"))?
                .join("covers");
            let _ = fs::create_dir_all(&cache_dir);

            let prefs = load_desktop_prefs(app.handle());
            if prefs.tray_enabled {
                let _ = apply_tray_visibility(app.handle(), true);
            }
            let scan_on_startup = prefs.scan_on_startup;

            app.manage(Arc::clone(&db));
            app.manage(DesktopPrefsState(Mutex::new(prefs)));
            app.manage(CoverWorkerState {
                cache_dir,
                running: Arc::new(AtomicBool::new(false)),
            });

            let watcher = WatcherState::start(app.handle());
            watcher.sync_folders(&db);
            app.manage(watcher);

            #[cfg(not(target_os = "windows"))]
            {
                let menu = build_app_menu(app.handle())?;
                app.set_menu(menu)?;
            }

            if let Some(main_win) = app.get_webview_window("main") {
                restore_window_state(app.handle(), &main_win);
                let _ = app.emit_to(
                    "main",
                    "panel://window-maximized",
                    main_win.is_maximized().unwrap_or(false),
                );
            }

            if scan_on_startup && !db.list_folders().unwrap_or_default().is_empty() {
                trigger_background_scan(app.handle(), None);
            } else {
                spawn_cover_extraction(app.handle());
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
                    WindowEvent::Moved(_) => {
                        capture_window_state(app, &web_win);
                    }
                    WindowEvent::Resized(_) => {
                        capture_window_state(app, &web_win);
                        let is_max = web_win.is_maximized().unwrap_or(false);
                        let _ = app.emit_to("main", "panel://window-maximized", is_max);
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
            cbz.to_string_lossy().to_string(),
            exe.to_string_lossy().to_string(),
            missing.to_string_lossy().to_string(),
            dir.to_string_lossy().to_string(),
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
