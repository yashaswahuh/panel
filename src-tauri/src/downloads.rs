use crate::covers::spawn_cover_extraction;
use crate::db::Database;
use crate::library::{scan_folder_sync, LibraryScanLock};
use crate::metadata::{comic_format_from_path, is_allowed_comic_extension};
use futures_util::StreamExt;
use reqwest::header::{CONTENT_DISPOSITION, CONTENT_LENGTH, RANGE};
use reqwest::StatusCode;
use serde::Serialize;
use std::collections::HashMap;
use std::fs::{self, File, OpenOptions};
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use tauri::{AppHandle, Emitter, Manager};

#[derive(Debug, Clone, Serialize, PartialEq, Eq)]
#[serde(rename_all = "lowercase")]
pub enum DownloadStatus {
    Queued,
    Downloading,
    Paused,
    Completed,
    Failed,
    Cancelled,
}

#[derive(Debug, Clone, Serialize)]
pub struct DownloadTask {
    pub id: String,
    pub filename: String,
    pub url: String,
    pub dest_dir: String,
    pub dest_path: String,
    pub folder_id: Option<i64>,
    pub status: DownloadStatus,
    pub bytes_downloaded: u64,
    pub total_bytes: Option<u64>,
    pub error: Option<String>,
    pub add_to_library: bool,
    pub comic_id: Option<i64>,
}

struct ActiveControl {
    pause_flag: Arc<AtomicBool>,
    cancel_flag: Arc<AtomicBool>,
}

pub struct DownloadsManager {
    tasks: Mutex<Vec<DownloadTask>>,
    controls: Mutex<HashMap<String, ActiveControl>>,
    next_id: AtomicU64,
    client: reqwest::Client,
}

impl Default for DownloadsManager {
    fn default() -> Self {
        Self::new()
    }
}

impl DownloadsManager {
    pub fn new() -> Self {
        let client = reqwest::Client::builder()
            .user_agent("PanelDesktop/0.3.0")
            .build()
            .unwrap_or_else(|_| reqwest::Client::new());
        Self {
            tasks: Mutex::new(Vec::new()),
            controls: Mutex::new(HashMap::new()),
            next_id: AtomicU64::new(1),
            client,
        }
    }

    pub fn list(&self) -> Vec<DownloadTask> {
        self.tasks
            .lock()
            .map(|g| g.clone())
            .unwrap_or_default()
    }

    pub fn enqueue(
        self: &Arc<Self>,
        app: &AppHandle,
        db: &Arc<Database>,
        url_raw: String,
        filename_override: Option<String>,
        folder_id: Option<i64>,
        dest_dir_override: Option<String>,
        add_to_library: bool,
    ) -> Result<DownloadTask, String> {
        let parsed_url = validate_download_url(&url_raw)?;

        // Resolve and validate destination directory
        let (resolved_folder_id, dest_dir) =
            resolve_destination_dir(db, folder_id, dest_dir_override.as_deref())?;

        // Determine initial filename from override or URL path (if URL has no extension yet,
        // Content-Disposition will be checked during response before writing).
        let url_guess = extract_url_filename(&parsed_url);
        let initial_name_raw = filename_override
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string)
            .or(url_guess);

        let initial_filename = if let Some(raw) = initial_name_raw {
            let clean = sanitize_filename(&raw)?;
            if Path::new(&clean).extension().is_some() && !is_allowed_comic_extension(Path::new(&clean)) {
                return Err(format!(
                    "Unsupported file type '{clean}'. Only .cbz, .cbr, .zip, and .pdf files are allowed."
                ));
            }
            clean
        } else {
            // Will validate extension strictly from Content-Disposition once response headers arrive
            format!("download_{}.pending", self.next_id.load(Ordering::Relaxed))
        };

        let dest_path = safe_join_dest(&dest_dir, &initial_filename)?;
        let id = format!(
            "dl_{}_{}",
            self.next_id.fetch_add(1, Ordering::Relaxed),
            crate::db::now_unix_ms()
        );

        let task = DownloadTask {
            id: id.clone(),
            filename: initial_filename,
            url: parsed_url.to_string(),
            dest_dir: dest_dir.to_string_lossy().to_string(),
            dest_path: dest_path.to_string_lossy().to_string(),
            folder_id: resolved_folder_id,
            status: DownloadStatus::Queued,
            bytes_downloaded: 0,
            total_bytes: None,
            error: None,
            add_to_library,
            comic_id: None,
        };

        if let Ok(mut guard) = self.tasks.lock() {
            guard.insert(0, task.clone());
        }
        emit_progress(app, &task);
        self.spawn_worker(app.clone(), id, false);
        Ok(task)
    }

    pub fn pause(&self, app: &AppHandle, id: &str) -> Result<(), String> {
        if let Ok(guard) = self.controls.lock() {
            if let Some(ctrl) = guard.get(id) {
                ctrl.pause_flag.store(true, Ordering::SeqCst);
            }
        }
        self.update_task(app, id, |t| {
            if t.status == DownloadStatus::Queued || t.status == DownloadStatus::Downloading {
                t.status = DownloadStatus::Paused;
            }
        })
    }

    pub fn resume(self: &Arc<Self>, app: &AppHandle, id: &str) -> Result<(), String> {
        let can_resume = self.with_task(id, |t| {
            matches!(t.status, DownloadStatus::Paused | DownloadStatus::Failed)
        })?;
        if !can_resume {
            return Err("Download cannot be resumed in its current state.".to_string());
        }
        self.update_task(app, id, |t| {
            t.status = DownloadStatus::Queued;
            t.error = None;
        })?;
        self.spawn_worker(app.clone(), id.to_string(), true);
        Ok(())
    }

    pub fn retry(self: &Arc<Self>, app: &AppHandle, id: &str) -> Result<(), String> {
        self.update_task(app, id, |t| {
            t.status = DownloadStatus::Queued;
            t.bytes_downloaded = 0;
            t.error = None;
            t.comic_id = None;
        })?;
        if let Some(part) = self.with_task(id, |t| part_file_path(Path::new(&t.dest_path))).ok() {
            let _ = fs::remove_file(part);
        }
        self.spawn_worker(app.clone(), id.to_string(), false);
        Ok(())
    }

    pub fn cancel(&self, app: &AppHandle, id: &str) -> Result<(), String> {
        if let Ok(guard) = self.controls.lock() {
            if let Some(ctrl) = guard.get(id) {
                ctrl.cancel_flag.store(true, Ordering::SeqCst);
            }
        }
        let dest = self.with_task(id, |t| t.dest_path.clone())?;
        let _ = fs::remove_file(part_file_path(Path::new(&dest)));
        self.update_task(app, id, |t| {
            t.status = DownloadStatus::Cancelled;
            t.error = None;
        })
    }

    pub fn clear_completed(&self) -> usize {
        let Ok(mut guard) = self.tasks.lock() else {
            return 0;
        };
        let before = guard.len();
        guard.retain(|t| {
            !matches!(
                t.status,
                DownloadStatus::Completed | DownloadStatus::Cancelled | DownloadStatus::Failed
            )
        });
        before.saturating_sub(guard.len())
    }

    fn with_task<R>(&self, id: &str, f: impl FnOnce(&DownloadTask) -> R) -> Result<R, String> {
        let guard = self.tasks.lock().map_err(|_| "Downloads lock poisoned".to_string())?;
        guard
            .iter()
            .find(|t| t.id == id)
            .map(f)
            .ok_or_else(|| format!("Download '{id}' not found"))
    }

    fn update_task(
        &self,
        app: &AppHandle,
        id: &str,
        f: impl FnOnce(&mut DownloadTask),
    ) -> Result<(), String> {
        let updated = {
            let mut guard = self.tasks.lock().map_err(|_| "Downloads lock poisoned".to_string())?;
            let task = guard
                .iter_mut()
                .find(|t| t.id == id)
                .ok_or_else(|| format!("Download '{id}' not found"))?;
            f(task);
            task.clone()
        };
        emit_progress(app, &updated);
        Ok(())
    }

    fn spawn_worker(self: &Arc<Self>, app: AppHandle, id: String, allow_resume: bool) {
        let manager = Arc::clone(self);
        let pause_flag = Arc::new(AtomicBool::new(false));
        let cancel_flag = Arc::new(AtomicBool::new(false));

        if let Ok(mut ctrls) = manager.controls.lock() {
            ctrls.insert(
                id.clone(),
                ActiveControl {
                    pause_flag: Arc::clone(&pause_flag),
                    cancel_flag: Arc::clone(&cancel_flag),
                },
            );
        }

        tauri::async_runtime::spawn(async move {
            let res = manager
                .run_download(&app, &id, allow_resume, &pause_flag, &cancel_flag)
                .await;

            if let Ok(mut ctrls) = manager.controls.lock() {
                ctrls.remove(&id);
            }

            if let Err(err) = res {
                let is_paused = pause_flag.load(Ordering::SeqCst);
                let is_cancelled = cancel_flag.load(Ordering::SeqCst);
                if is_cancelled {
                    if let Ok(dest) = manager.with_task(&id, |t| t.dest_path.clone()) {
                        let _ = fs::remove_file(part_file_path(Path::new(&dest)));
                    }
                    let _ = manager.update_task(&app, &id, |t| {
                        t.status = DownloadStatus::Cancelled;
                        t.error = None;
                    });
                } else if is_paused {
                    let _ = manager.update_task(&app, &id, |t| {
                        t.status = DownloadStatus::Paused;
                        t.error = None;
                    });
                } else {
                    if let Ok(dest) = manager.with_task(&id, |t| t.dest_path.clone()) {
                        let _ = fs::remove_file(part_file_path(Path::new(&dest)));
                    }
                    let _ = manager.update_task(&app, &id, |t| {
                        t.status = DownloadStatus::Failed;
                        t.error = Some(err);
                    });
                }
            }
        });
    }

    async fn run_download(
        &self,
        app: &AppHandle,
        id: &str,
        allow_resume: bool,
        pause_flag: &AtomicBool,
        cancel_flag: &AtomicBool,
    ) -> Result<(), String> {
        let initial = self.with_task(id, |t| t.clone())?;
        let part_path = part_file_path(Path::new(&initial.dest_path));
        let existing_offset = if allow_resume && part_path.is_file() {
            fs::metadata(&part_path).map(|m| m.len()).unwrap_or(0)
        } else {
            0
        };

        let mut req = self.client.get(&initial.url);
        if existing_offset > 0 {
            req = req.header(RANGE, format!("bytes={existing_offset}-"));
        }

        let resp = req
            .send()
            .await
            .map_err(|e| format!("Network request failed: {e}"))?;

        let status_code = resp.status();
        if !status_code.is_success() {
            return Err(format!("Server returned HTTP {status_code}"));
        }

        let is_partial = status_code == StatusCode::PARTIAL_CONTENT && existing_offset > 0;
        let cd_filename = resp
            .headers()
            .get(CONTENT_DISPOSITION)
            .and_then(|v| v.to_str().ok())
            .and_then(parse_content_disposition_filename);

        let final_filename = resolve_final_filename(&initial.filename, cd_filename.as_deref())?;
        let dest_dir = PathBuf::from(&initial.dest_dir);
        let final_dest_path = unique_dest_path(&dest_dir, &final_filename)?;
        let active_part_path = part_file_path(&final_dest_path);

        if is_partial && active_part_path != part_path && part_path.exists() {
            let _ = fs::rename(&part_path, &active_part_path);
        }

        let content_len = resp
            .headers()
            .get(CONTENT_LENGTH)
            .and_then(|v| v.to_str().ok())
            .and_then(|s| s.parse::<u64>().ok());
        let total_bytes = content_len.map(|len| if is_partial { existing_offset + len } else { len });

        let ext = comic_format_from_path(&final_dest_path);
        let start_bytes = if is_partial { existing_offset } else { 0 };

        self.update_task(app, id, |t| {
            t.filename = final_dest_path
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or(&final_filename)
                .to_string();
            t.dest_path = final_dest_path.to_string_lossy().to_string();
            t.status = DownloadStatus::Downloading;
            t.bytes_downloaded = start_bytes;
            t.total_bytes = total_bytes;
            t.error = None;
        })?;

        if let Some(parent) = active_part_path.parent() {
            fs::create_dir_all(parent).map_err(|e| format!("Failed to prepare folder: {e}"))?;
        }

        let mut file = if is_partial {
            // Re-validate magic bytes on existing .part header before appending
            let mut head = [0u8; 16];
            let mut f_read = File::open(&active_part_path)
                .map_err(|e| format!("Failed to reopen .part file: {e}"))?;
            let n = f_read.read(&mut head).unwrap_or(0);
            validate_magic_bytes(&ext, &head[..n])?;
            OpenOptions::new()
                .append(true)
                .open(&active_part_path)
                .map_err(|e| format!("Failed to open .part for resume: {e}"))?
        } else {
            File::create(&active_part_path)
                .map_err(|e| format!("Failed to create .part file: {e}"))?
        };

        let mut downloaded = start_bytes;
        let mut magic_checked = is_partial;
        let mut header_buf: Vec<u8> = Vec::with_capacity(16);
        let mut last_emit_bytes = start_bytes;
        let mut stream = resp.bytes_stream();

        while let Some(chunk_res) = stream.next().await {
            if cancel_flag.load(Ordering::SeqCst) {
                drop(file);
                let _ = fs::remove_file(&active_part_path);
                return Err("Cancelled".to_string());
            }
            if pause_flag.load(Ordering::SeqCst) {
                drop(file);
                return Err("Paused".to_string());
            }

            let chunk = chunk_res.map_err(|e| format!("Download stream error: {e}"))?;
            if chunk.is_empty() {
                continue;
            }

            if !magic_checked {
                header_buf.extend_from_slice(&chunk[..chunk.len().min(16 - header_buf.len())]);
                if header_buf.len() >= 5 || content_len.map(|l| l <= header_buf.len() as u64).unwrap_or(false) {
                    if let Err(err) = validate_magic_bytes(&ext, &header_buf) {
                        drop(file);
                        let _ = fs::remove_file(&active_part_path);
                        return Err(err);
                    }
                    magic_checked = true;
                }
            }

            file.write_all(&chunk)
                .map_err(|e| format!("Failed writing .part file: {e}"))?;
            downloaded += chunk.len() as u64;

            if downloaded.saturating_sub(last_emit_bytes) >= 131_072 {
                last_emit_bytes = downloaded;
                let _ = self.update_task(app, id, |t| {
                    t.bytes_downloaded = downloaded;
                });
            }
        }

        if !magic_checked {
            drop(file);
            let err = validate_magic_bytes(&ext, &header_buf)
                .err()
                .unwrap_or_else(|| "Empty or invalid comic file downloaded.".to_string());
            let _ = fs::remove_file(&active_part_path);
            return Err(err);
        }

        file.flush().map_err(|e| format!("Failed to flush file: {e}"))?;
        drop(file);

        fs::rename(&active_part_path, &final_dest_path)
            .map_err(|e| format!("Failed to save downloaded comic: {e}"))?;

        let mut indexed_comic_id: Option<i64> = None;
        if initial.add_to_library {
            let db = app.state::<Arc<Database>>().inner().clone();
            let folder_id_for_scan = if let Some(fid) = initial.folder_id {
                Some(fid)
            } else {
                find_enclosing_folder_id(&db, &dest_dir)
            };

            if let Some(fid) = folder_id_for_scan {
                if let Ok(Some(folder)) = db.get_folder(fid) {
                    let lock = app.state::<LibraryScanLock>();
                    if let Ok(_guard) = lock.0.lock() {
                        let _ = scan_folder_sync(&db, fid, Path::new(&folder.path), |_| {});
                    }
                    let clean_dest = crate::clean_windows_verbatim_prefix(&final_dest_path);
                    if let Ok(Some(rec)) = db.get_comic_by_path(&clean_dest) {
                        indexed_comic_id = Some(rec.id);
                    }
                    let _ = app.emit(
                        "panel://library-updated",
                        serde_json::json!({ "folder_id": fid }),
                    );
                    spawn_cover_extraction(app);
                }
            }
        }

        self.update_task(app, id, |t| {
            t.status = DownloadStatus::Completed;
            t.bytes_downloaded = downloaded;
            t.total_bytes = t.total_bytes.or(Some(downloaded));
            t.comic_id = indexed_comic_id;
            t.error = None;
        })?;

        Ok(())
    }
}

fn emit_progress(app: &AppHandle, task: &DownloadTask) {
    let _ = app.emit("panel://download-progress", task);
}

fn part_file_path(dest: &Path) -> PathBuf {
    let mut os = dest.as_os_str().to_os_string();
    os.push(".part");
    PathBuf::from(os)
}

/// Validates that `raw` is an `http://` or `https://` URL.
pub fn validate_download_url(raw: &str) -> Result<reqwest::Url, String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return Err("Download URL cannot be empty.".to_string());
    }
    let url = reqwest::Url::parse(trimmed)
        .map_err(|e| format!("Invalid download URL: {e}"))?;
    match url.scheme() {
        "http" | "https" => Ok(url),
        other => Err(format!(
            "Blocked URL scheme '{other}'. Only http:// and https:// comic downloads are allowed."
        )),
    }
}

/// Extracts filename from `Content-Disposition` header if present.
pub fn parse_content_disposition_filename(header_val: &str) -> Option<String> {
    for part in header_val.split(';') {
        let trimmed = part.trim();
        if let Some(rest) = trimmed
            .strip_prefix("filename*=")
            .or_else(|| trimmed.strip_prefix("FILENAME*="))
        {
            let cleaned = rest.trim().trim_matches('"');
            let value = cleaned
                .split_once("''")
                .map(|(_, v)| v)
                .unwrap_or(cleaned);
            let decoded = percent_decode(value);
            if !decoded.is_empty() {
                return Some(decoded);
            }
        }
    }
    for part in header_val.split(';') {
        let trimmed = part.trim();
        if let Some(rest) = trimmed
            .strip_prefix("filename=")
            .or_else(|| trimmed.strip_prefix("FILENAME="))
        {
            let cleaned = rest.trim().trim_matches('"').trim_matches('\'');
            if !cleaned.is_empty() {
                return Some(cleaned.to_string());
            }
        }
    }
    None
}

fn percent_decode(input: &str) -> String {
    let bytes = input.as_bytes();
    let mut out = Vec::with_capacity(bytes.len());
    let mut i = 0;
    while i < bytes.len() {
        if bytes[i] == b'%' && i + 2 < bytes.len() {
            if let Ok(hex_str) = std::str::from_utf8(&bytes[i + 1..i + 3]) {
                if let Ok(val) = u8::from_str_radix(hex_str, 16) {
                    out.push(val);
                    i += 3;
                    continue;
                }
            }
        }
        out.push(bytes[i]);
        i += 1;
    }
    String::from_utf8_lossy(&out).to_string()
}

fn extract_url_filename(url: &reqwest::Url) -> Option<String> {
    url.path_segments()
        .and_then(|mut segs| segs.next_back())
        .map(percent_decode)
        .map(|s| s.trim().to_string())
        .filter(|s| !s.is_empty())
}

/// Sanitizes a comic filename, removing path components and illegal characters.
pub fn sanitize_filename(raw: &str) -> Result<String, String> {
    let normalized = raw.replace('\\', "/");
    let base = normalized.rsplit('/').next().unwrap_or("").trim();
    if base.is_empty() || base == "." || base == ".." {
        return Err("Invalid filename.".to_string());
    }
    let mut clean: String = base
        .chars()
        .map(|c| {
            if c.is_control() || matches!(c, '\\' | '/' | ':' | '*' | '?' | '"' | '<' | '>' | '|') {
                '_'
            } else {
                c
            }
        })
        .collect();
    clean = clean.trim().trim_matches('.').to_string();
    if clean.is_empty() {
        return Err("Invalid sanitized filename.".to_string());
    }
    if clean.len() > 180 {
        let ext = Path::new(&clean)
            .extension()
            .and_then(|e| e.to_str())
            .map(|e| format!(".{e}"))
            .unwrap_or_default();
        let stem_max = 180usize.saturating_sub(ext.len());
        let truncated: String = clean.chars().take(stem_max).collect();
        clean = format!("{truncated}{ext}");
    }
    Ok(clean)
}

fn resolve_final_filename(initial: &str, cd_filename: Option<&str>) -> Result<String, String> {
    let candidate = if let Some(cd) = cd_filename {
        sanitize_filename(cd)?
    } else if initial.ends_with(".pending") {
        return Err("Unable to determine comic filename or extension from URL or server headers.".to_string());
    } else {
        sanitize_filename(initial)?
    };

    if !is_allowed_comic_extension(Path::new(&candidate)) {
        return Err(format!(
            "Rejected download '{candidate}': only .cbz, .cbr, .zip, and .pdf files are allowed."
        ));
    }
    Ok(candidate)
}

/// Validates leading magic bytes against the expected comic extension.
pub fn validate_magic_bytes(ext: &str, bytes: &[u8]) -> Result<(), String> {
    if bytes.is_empty() {
        return Err("Downloaded file is empty.".to_string());
    }

    let trimmed_ascii = String::from_utf8_lossy(&bytes[..bytes.len().min(64)])
        .trim_start()
        .to_ascii_lowercase();
    if trimmed_ascii.starts_with("<!doctype")
        || trimmed_ascii.starts_with("<html")
        || bytes.starts_with(b"MZ")
        || bytes.starts_with(b"\x7fELF")
        || bytes.starts_with(b"#!")
    {
        return Err(format!(
            "Download aborted: server returned HTML or executable content instead of a .{ext} comic file."
        ));
    }

    let ok = match ext.to_ascii_lowercase().as_str() {
        "cbz" | "zip" => {
            bytes.starts_with(b"PK\x03\x04")
                || bytes.starts_with(b"PK\x05\x06")
                || bytes.starts_with(b"PK\x07\x08")
        }
        "cbr" => bytes.starts_with(b"Rar!"),
        "pdf" => bytes.windows(5).any(|w| w == b"%PDF-"),
        _ => false,
    };

    if !ok {
        return Err(format!(
            "Download aborted: content magic bytes do not match .{ext} format."
        ));
    }
    Ok(())
}

fn resolve_destination_dir(
    db: &Database,
    folder_id: Option<i64>,
    dest_dir_override: Option<&str>,
) -> Result<(Option<i64>, PathBuf), String> {
    if let Some(fid) = folder_id {
        let folder = db
            .get_folder(fid)?
            .ok_or_else(|| "Selected library folder no longer exists.".to_string())?;
        let p = PathBuf::from(&folder.path);
        if !p.is_dir() {
            return Err(format!("Library folder does not exist on disk: {}", p.display()));
        }
        return Ok((Some(fid), fs::canonicalize(&p).unwrap_or(p)));
    }

    if let Some(raw_dir) = dest_dir_override.map(str::trim).filter(|s| !s.is_empty()) {
        let p = Path::new(raw_dir);
        if !p.is_dir() {
            return Err(format!("Destination folder does not exist: {}", p.display()));
        }
        let canon = fs::canonicalize(p).unwrap_or_else(|_| p.to_path_buf());
        let fid = find_enclosing_folder_id(db, &canon);
        return Ok((fid, canon));
    }

    // Fall back to first linked library folder if available
    if let Some(first) = db.list_folders()?.into_iter().next() {
        let p = PathBuf::from(&first.path);
        if p.is_dir() {
            return Ok((Some(first.id), fs::canonicalize(&p).unwrap_or(p)));
        }
    }

    Err("Select a destination library folder before downloading.".to_string())
}

fn find_enclosing_folder_id(db: &Database, dir: &Path) -> Option<i64> {
    let dir_canon = fs::canonicalize(dir).unwrap_or_else(|_| dir.to_path_buf());
    db.list_folders()
        .ok()?
        .into_iter()
        .find(|f| {
            let fp = fs::canonicalize(&f.path).unwrap_or_else(|_| PathBuf::from(&f.path));
            dir_canon.starts_with(&fp)
        })
        .map(|f| f.id)
}

fn safe_join_dest(dest_dir: &Path, filename: &str) -> Result<PathBuf, String> {
    let clean = sanitize_filename(filename)?;
    let joined = dest_dir.join(&clean);
    if joined.parent() != Some(dest_dir) {
        return Err("Invalid destination path traversal detected.".to_string());
    }
    Ok(joined)
}

fn unique_dest_path(dest_dir: &Path, filename: &str) -> Result<PathBuf, String> {
    let candidate = safe_join_dest(dest_dir, filename)?;
    if !candidate.exists() {
        return Ok(candidate);
    }
    let stem = Path::new(filename)
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or("comic");
    let ext = Path::new(filename)
        .extension()
        .and_then(|e| e.to_str())
        .unwrap_or("cbz");
    for n in 1..1000 {
        let alt_name = format!("{stem} ({n}).{ext}");
        let alt = safe_join_dest(dest_dir, &alt_name)?;
        if !alt.exists() {
            return Ok(alt);
        }
    }
    Ok(candidate)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn validates_http_and_https_urls_only() {
        assert!(validate_download_url("https://example.com/issue.cbz").is_ok());
        assert!(validate_download_url("http://localhost:8080/book.pdf").is_ok());
        assert!(validate_download_url("file:///C:/Windows/cmd.exe").is_err());
        assert!(validate_download_url("javascript:alert(1)").is_err());
        assert!(validate_download_url("").is_err());
    }

    #[test]
    fn parses_content_disposition_and_sanitizes_filenames() {
        assert_eq!(
            parse_content_disposition_filename(r#"attachment; filename="Spider-Man #1.cbz""#),
            Some("Spider-Man #1.cbz".to_string())
        );
        assert_eq!(
            parse_content_disposition_filename("attachment; filename*=UTF-8''X-Men%20%231.cbz"),
            Some("X-Men #1.cbz".to_string())
        );

        assert_eq!(
            sanitize_filename("../../evil:file?.cbz").unwrap(),
            "evil_file_.cbz"
        );
        assert!(sanitize_filename("..").is_err());
        assert!(resolve_final_filename("payload.exe", None).is_err());
        assert!(resolve_final_filename("download_1.pending", Some("page.html")).is_err());
        assert_eq!(
            resolve_final_filename("download_1.pending", Some("Saga #01.cbz")).unwrap(),
            "Saga #01.cbz"
        );
    }

    #[test]
    fn validates_magic_bytes_strictly() {
        assert!(validate_magic_bytes("cbz", b"PK\x03\x04rest").is_ok());
        assert!(validate_magic_bytes("zip", b"PK\x05\x06").is_ok());
        assert!(validate_magic_bytes("cbr", b"Rar!\x1a\x07\x00").is_ok());
        assert!(validate_magic_bytes("pdf", b"%PDF-1.7\n").is_ok());

        // HTML error pages & executables rejected
        assert!(validate_magic_bytes("cbz", b"<!DOCTYPE html><html>404</html>").is_err());
        assert!(validate_magic_bytes("cbz", b"<html><body>Denied</body></html>").is_err());
        assert!(validate_magic_bytes("cbz", b"MZ\x90\x00").is_err());
        assert!(validate_magic_bytes("pdf", b"PK\x03\x04").is_err());
        assert!(validate_magic_bytes("cbz", b"").is_err());
    }
}
