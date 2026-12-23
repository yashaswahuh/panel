use crate::covers::spawn_cover_extraction;
use crate::db::Database;
use crate::library::{scan_folder_sync, LibraryScanLock};
use futures_util::StreamExt;
use reqwest::header::{CONTENT_DISPOSITION, CONTENT_LENGTH, CONTENT_TYPE, RANGE};
use reqwest::redirect::Policy;
use reqwest::StatusCode;
use serde::Serialize;
use std::collections::HashMap;
use std::fs::{self, File, OpenOptions};
use std::io::{Read, Write};
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use std::time::Duration;
use tauri::{AppHandle, Emitter, Manager};

pub const ALLOWED_DOWNLOAD_EXTS: [&str; 12] = [
    "cbz", "cbr", "cbt", "cb7", "cbs", "cba",
    "zip", "rar", "7z", "tar", "pdf", "epub",
];

pub const BLOCKED_DOWNLOAD_EXTS: [&str; 18] = [
    "apk", "exe", "msi", "sh", "bat", "cmd", "js", "vbs", "ps1",
    "jar", "html", "htm", "php", "py", "dmg", "bin", "scr", "pkg",
];

pub const UNSUPPORTED_FILE_MESSAGE: &str =
    "Unsupported file type. Supported: .cbz, .cbr, .cbs, .cbt, .cb7, .zip, .pdf, .epub.";

const DESKTOP_USER_AGENT: &str =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36 PanelDesktop/0.3.1";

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
    pub title: String,
    pub filename: String,
    pub url: String,
    pub dest_dir: String,
    pub dest_path: String,
    pub folder_id: Option<i64>,
    pub status: DownloadStatus,
    pub bytes_downloaded: u64,
    pub total_bytes: Option<u64>,
    pub progress: u8,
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
            .user_agent(DESKTOP_USER_AGENT)
            .redirect(Policy::limited(10))
            .connect_timeout(Duration::from_secs(20))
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
        self.tasks.lock().map(|g| g.clone()).unwrap_or_default()
    }

    pub fn enqueue(
        self: &Arc<Self>,
        app: &AppHandle,
        db: &Arc<Database>,
        url_raw: String,
        title_override: Option<String>,
        allow_extensionless: bool,
        folder_id: Option<i64>,
        dest_dir_override: Option<String>,
        add_to_library: bool,
    ) -> Result<DownloadTask, String> {
        let parsed_url = validate_download_url(&url_raw)?;
        validate_enqueue_url(&parsed_url, allow_extensionless)?;

        let (resolved_folder_id, dest_dir) =
            resolve_destination_dir(app, db, folder_id, dest_dir_override.as_deref())?;

        let raw_title = title_override
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string)
            .or_else(|| extract_url_filename(&parsed_url))
            .unwrap_or_else(|| "Comic".to_string());

        let url_ext = extract_extension_from_str(parsed_url.path());
        let initial_ext = if is_allowed_ext(&url_ext) {
            url_ext
        } else {
            "cbz".to_string()
        };
        let initial_filename = build_safe_filename(&raw_title, &initial_ext);
        let dest_path = safe_join_dest(&dest_dir, &initial_filename)?;

        let id = format!(
            "dl_{}_{}",
            self.next_id.fetch_add(1, Ordering::Relaxed),
            crate::db::now_unix_ms()
        );

        let task = DownloadTask {
            id: id.clone(),
            title: raw_title,
            filename: initial_filename,
            url: parsed_url.to_string(),
            dest_dir: clean_display_path(&dest_dir),
            dest_path: clean_display_path(&dest_path),
            folder_id: resolved_folder_id,
            status: DownloadStatus::Queued,
            bytes_downloaded: 0,
            total_bytes: None,
            progress: 0,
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
            if matches!(t.status, DownloadStatus::Queued | DownloadStatus::Downloading) {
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
        let old_dest = self.with_task(id, |t| t.dest_path.clone())?;
        let _ = fs::remove_file(part_file_path(Path::new(&old_dest)));
        self.update_task(app, id, |t| {
            t.status = DownloadStatus::Queued;
            t.bytes_downloaded = 0;
            t.total_bytes = None;
            t.progress = 0;
            t.error = None;
            t.comic_id = None;
        })?;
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

    pub fn remove(&self, app: &AppHandle, id: &str) -> bool {
        if let Ok(guard) = self.controls.lock() {
            if let Some(ctrl) = guard.get(id) {
                ctrl.cancel_flag.store(true, Ordering::SeqCst);
            }
        }
        let Ok(mut guard) = self.tasks.lock() else {
            return false;
        };
        if let Some(pos) = guard.iter().position(|t| t.id == id) {
            let removed = guard.remove(pos);
            let _ = fs::remove_file(part_file_path(Path::new(&removed.dest_path)));
            drop(guard);
            let _ = app.emit("panel://download-removed", id);
            true
        } else {
            false
        }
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
        let guard = self
            .tasks
            .lock()
            .map_err(|_| "Downloads lock poisoned".to_string())?;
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
            let mut guard = self
                .tasks
                .lock()
                .map_err(|_| "Downloads lock poisoned".to_string())?;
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
        let prev_part_path = part_file_path(Path::new(&initial.dest_path));
        let existing_offset = if allow_resume && prev_part_path.is_file() {
            fs::metadata(&prev_part_path).map(|m| m.len()).unwrap_or(0)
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
            return Err(format!("HTTP {status_code}"));
        }

        let is_partial = status_code == StatusCode::PARTIAL_CONTENT && existing_offset > 0;
        let cd_filename = resp
            .headers()
            .get(CONTENT_DISPOSITION)
            .and_then(|v| v.to_str().ok())
            .and_then(parse_content_disposition_filename);
        let redirected_url = resp.url().to_string();
        let ct_header = resp
            .headers()
            .get(CONTENT_TYPE)
            .and_then(|v| v.to_str().ok())
            .unwrap_or("");
        let ct_ext = ext_from_content_type(ct_header);

        let content_len = resp
            .headers()
            .get(CONTENT_LENGTH)
            .and_then(|v| v.to_str().ok())
            .and_then(|s| s.parse::<u64>().ok());
        let total_bytes =
            content_len.map(|len| if is_partial { existing_offset + len } else { len });

        let resolved_plan = resolve_response_filename(
            &initial.title,
            &initial.url,
            &redirected_url,
            cd_filename.as_deref(),
            ct_ext,
        )?;

        let dest_dir = PathBuf::from(&initial.dest_dir);
        fs::create_dir_all(&dest_dir)
            .map_err(|e| format!("Failed to prepare download folder: {e}"))?;

        if is_partial {
            let final_dest_path = PathBuf::from(&initial.dest_path);
            let active_part_path = part_file_path(&final_dest_path);
            if !active_part_path.is_file() {
                return Err("Partial download file missing for resume.".to_string());
            }

            let mut head = [0u8; 64];
            let mut f_read = File::open(&active_part_path)
                .map_err(|e| format!("Failed to reopen partial download: {e}"))?;
            let n = f_read.read(&mut head).unwrap_or(0);
            inspect_magic_bytes(&head[..n])?;

            let mut file = OpenOptions::new()
                .append(true)
                .open(&active_part_path)
                .map_err(|e| format!("Failed to resume partial download: {e}"))?;

            let mut downloaded = existing_offset;
            self.update_task(app, id, |t| {
                t.status = DownloadStatus::Downloading;
                t.bytes_downloaded = downloaded;
                t.total_bytes = total_bytes;
                t.progress = compute_progress(downloaded, total_bytes);
                t.error = None;
            })?;

            downloaded = self
                .stream_body_to_file(
                    app,
                    id,
                    resp,
                    &mut file,
                    downloaded,
                    total_bytes,
                    pause_flag,
                    cancel_flag,
                )
                .await?;

            file.flush()
                .map_err(|e| format!("Failed to flush downloaded file: {e}"))?;
            drop(file);

            let unique_final = unique_dest_path(
                &dest_dir,
                final_dest_path
                    .file_name()
                    .and_then(|s| s.to_str())
                    .unwrap_or(&resolved_plan.filename),
            )?;
            fs::rename(&active_part_path, &unique_final)
                .map_err(|e| format!("Failed to save downloaded comic: {e}"))?;

            return self
                .finish_download(app, id, &initial, &dest_dir, &unique_final, downloaded)
                .await;
        }

        // Fresh download: buffer leading bytes first to reject HTML/executables and refine extension
        let mut stream = resp.bytes_stream();
        let mut header_buf: Vec<u8> = Vec::with_capacity(64);
        let mut first_overflow: Vec<u8> = Vec::new();

        while header_buf.len() < 64 {
            if cancel_flag.load(Ordering::SeqCst) {
                return Err("Cancelled".to_string());
            }
            if pause_flag.load(Ordering::SeqCst) {
                return Err("Paused".to_string());
            }
            match stream.next().await {
                Some(Ok(chunk)) => {
                    if chunk.is_empty() {
                        continue;
                    }
                    let need = 64 - header_buf.len();
                    let take = chunk.len().min(need);
                    header_buf.extend_from_slice(&chunk[..take]);
                    if chunk.len() > take {
                        first_overflow.extend_from_slice(&chunk[take..]);
                    }
                }
                Some(Err(e)) => return Err(format!("Download stream error: {e}")),
                None => break,
            }
        }

        let detected_ext = inspect_magic_bytes(&header_buf)?;
        let final_filename = if !resolved_plan.has_explicit_ext {
            if let Some(real_ext) = detected_ext {
                replace_extension(&resolved_plan.filename, real_ext)
            } else {
                resolved_plan.filename
            }
        } else {
            resolved_plan.filename
        };

        let final_dest_path = unique_dest_path(&dest_dir, &final_filename)?;
        let active_part_path = part_file_path(&final_dest_path);

        self.update_task(app, id, |t| {
            t.filename = final_dest_path
                .file_name()
                .and_then(|s| s.to_str())
                .unwrap_or(&final_filename)
                .to_string();
            t.dest_path = clean_display_path(&final_dest_path);
            t.status = DownloadStatus::Downloading;
            t.bytes_downloaded = 0;
            t.total_bytes = total_bytes;
            t.progress = 0;
            t.error = None;
        })?;

        let mut file = File::create(&active_part_path)
            .map_err(|e| format!("Failed to create download file: {e}"))?;

        if !header_buf.is_empty() {
            file.write_all(&header_buf)
                .map_err(|e| format!("Failed writing download file: {e}"))?;
        }
        if !first_overflow.is_empty() {
            file.write_all(&first_overflow)
                .map_err(|e| format!("Failed writing download file: {e}"))?;
        }

        let mut downloaded = (header_buf.len() + first_overflow.len()) as u64;
        let mut last_emit_bytes = downloaded;
        let mut last_pct = compute_progress(downloaded, total_bytes);

        let _ = self.update_task(app, id, |t| {
            t.bytes_downloaded = downloaded;
            t.progress = last_pct;
        });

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

            let chunk = match chunk_res {
                Ok(c) => c,
                Err(e) => {
                    drop(file);
                    let _ = fs::remove_file(&active_part_path);
                    return Err(format!("Download stream error: {e}"));
                }
            };
            if chunk.is_empty() {
                continue;
            }
            if let Err(e) = file.write_all(&chunk) {
                drop(file);
                let _ = fs::remove_file(&active_part_path);
                return Err(format!("Failed writing download file: {e}"));
            }

            downloaded += chunk.len() as u64;
            let pct = compute_progress(downloaded, total_bytes);
            if pct != last_pct || downloaded.saturating_sub(last_emit_bytes) >= 131_072 {
                last_pct = pct;
                last_emit_bytes = downloaded;
                let _ = self.update_task(app, id, |t| {
                    t.bytes_downloaded = downloaded;
                    t.progress = pct;
                });
            }
        }

        file.flush()
            .map_err(|e| format!("Failed to flush downloaded file: {e}"))?;
        drop(file);

        fs::rename(&active_part_path, &final_dest_path)
            .map_err(|e| format!("Failed to save downloaded comic: {e}"))?;

        self.finish_download(app, id, &initial, &dest_dir, &final_dest_path, downloaded)
            .await
    }

    async fn stream_body_to_file(
        &self,
        app: &AppHandle,
        id: &str,
        resp: reqwest::Response,
        file: &mut File,
        start_bytes: u64,
        total_bytes: Option<u64>,
        pause_flag: &AtomicBool,
        cancel_flag: &AtomicBool,
    ) -> Result<u64, String> {
        let mut downloaded = start_bytes;
        let mut last_emit_bytes = start_bytes;
        let mut last_pct = compute_progress(downloaded, total_bytes);
        let mut stream = resp.bytes_stream();

        while let Some(chunk_res) = stream.next().await {
            if cancel_flag.load(Ordering::SeqCst) {
                return Err("Cancelled".to_string());
            }
            if pause_flag.load(Ordering::SeqCst) {
                return Err("Paused".to_string());
            }
            let chunk = chunk_res.map_err(|e| format!("Download stream error: {e}"))?;
            if chunk.is_empty() {
                continue;
            }
            file.write_all(&chunk)
                .map_err(|e| format!("Failed writing download file: {e}"))?;
            downloaded += chunk.len() as u64;
            let pct = compute_progress(downloaded, total_bytes);
            if pct != last_pct || downloaded.saturating_sub(last_emit_bytes) >= 131_072 {
                last_pct = pct;
                last_emit_bytes = downloaded;
                let _ = self.update_task(app, id, |t| {
                    t.bytes_downloaded = downloaded;
                    t.progress = pct;
                });
            }
        }
        Ok(downloaded)
    }

    async fn finish_download(
        &self,
        app: &AppHandle,
        id: &str,
        initial: &DownloadTask,
        dest_dir: &Path,
        final_dest_path: &Path,
        downloaded: u64,
    ) -> Result<(), String> {
        let mut indexed_comic_id: Option<i64> = None;
        if initial.add_to_library {
            let db = app.state::<Arc<Database>>().inner().clone();
            let folder_id_for_scan = initial
                .folder_id
                .or_else(|| find_enclosing_folder_id(&db, dest_dir));

            if let Some(fid) = folder_id_for_scan {
                if let Ok(Some(folder)) = db.get_folder(fid) {
                    let lock = app.state::<LibraryScanLock>();
                    if let Ok(_guard) = lock.0.lock() {
                        let _ = scan_folder_sync(&db, fid, Path::new(&folder.path), |_| {});
                    }
                    let clean_dest = crate::clean_windows_verbatim_prefix(final_dest_path);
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
            t.progress = 100;
            t.dest_path = clean_display_path(final_dest_path);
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

fn compute_progress(downloaded: u64, total: Option<u64>) -> u8 {
    match total {
        Some(t) if t > 0 => ((downloaded.saturating_mul(100)) / t).min(100) as u8,
        _ => 0,
    }
}

pub fn default_download_dir(app: &AppHandle) -> PathBuf {
    if let Ok(dl) = app.path().download_dir() {
        return dl.join("PanelComics");
    }
    if let Some(home) = std::env::var_os("USERPROFILE").or_else(|| std::env::var_os("HOME")) {
        return PathBuf::from(home).join("Downloads").join("PanelComics");
    }
    if let Ok(data) = app.path().app_data_dir() {
        return data.join("PanelComics");
    }
    PathBuf::from("PanelComics")
}

pub fn validate_download_url(raw: &str) -> Result<reqwest::Url, String> {
    let trimmed = raw.trim();
    if trimmed.is_empty() {
        return Err("Download URL cannot be empty.".to_string());
    }
    let url = reqwest::Url::parse(trimmed).map_err(|_| "Invalid download URL.".to_string())?;
    match url.scheme() {
        "http" | "https" => Ok(url),
        _ => Err("Invalid download URL.".to_string()),
    }
}

pub fn extract_extension_from_str(url_or_name: &str) -> String {
    let without_query = url_or_name.split('?').next().unwrap_or(url_or_name);
    let without_frag = without_query.split('#').next().unwrap_or(without_query);
    let last_seg = without_frag.replace('\\', "/");
    let last_seg = last_seg.rsplit('/').next().unwrap_or("");
    if let Some((_, ext)) = last_seg.rsplit_once('.') {
        ext.trim().to_ascii_lowercase()
    } else {
        String::new()
    }
}

pub fn is_blocked_extension(url_or_name: &str) -> bool {
    let ext = extract_extension_from_str(url_or_name);
    !ext.is_empty() && BLOCKED_DOWNLOAD_EXTS.contains(&ext.as_str())
}

pub fn is_allowed_ext(ext: &str) -> bool {
    !ext.is_empty() && ALLOWED_DOWNLOAD_EXTS.contains(&ext.to_ascii_lowercase().as_str())
}

pub fn validate_enqueue_url(url: &reqwest::Url, allow_extensionless: bool) -> Result<(), String> {
    if allow_extensionless {
        return Ok(());
    }
    let ext = extract_extension_from_str(url.path());
    if is_blocked_extension(url.path()) || !is_allowed_ext(&ext) {
        return Err(UNSUPPORTED_FILE_MESSAGE.to_string());
    }
    Ok(())
}

pub fn parse_content_disposition_filename(header_val: &str) -> Option<String> {
    for part in header_val.split(';') {
        let trimmed = part.trim();
        if let Some(rest) = trimmed
            .strip_prefix("filename*=")
            .or_else(|| trimmed.strip_prefix("FILENAME*="))
        {
            let cleaned = rest.trim().trim_matches('"');
            let value = cleaned.split_once("''").map(|(_, v)| v).unwrap_or(cleaned);
            let decoded = percent_decode(value).trim().to_string();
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
            let cleaned = rest.trim().trim_matches('"').trim_matches('\'').trim();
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

pub fn build_safe_filename(title: &str, ext: &str) -> String {
    let clean_ext = if is_allowed_ext(ext) {
        ext.to_ascii_lowercase()
    } else {
        "cbz".to_string()
    };
    let mut safe_stem = String::with_capacity(title.len());
    let mut prev_us = false;
    for ch in title.chars() {
        if ch.is_ascii_alphanumeric() || matches!(ch, '.' | '_' | '-') {
            safe_stem.push(ch);
            prev_us = false;
        } else if !prev_us {
            safe_stem.push('_');
            prev_us = true;
        }
    }
    let trimmed = safe_stem.trim_matches('_');
    let base = if trimmed.is_empty() { "comic" } else { trimmed };
    let suffix = format!(".{clean_ext}");
    if base.to_ascii_lowercase().ends_with(&suffix) {
        base.to_string()
    } else {
        format!("{base}{suffix}")
    }
}

fn replace_extension(filename: &str, new_ext: &str) -> String {
    let p = Path::new(filename);
    let stem = p
        .file_stem()
        .and_then(|s| s.to_str())
        .filter(|s| !s.is_empty())
        .unwrap_or("comic");
    format!("{stem}.{new_ext}")
}

fn allowed_filename_from_url_str(url_str: &str) -> Option<String> {
    let no_query = url_str.split('?').next().unwrap_or(url_str);
    let no_frag = no_query.split('#').next().unwrap_or(no_query);
    let seg = no_frag.rsplit('/').next()?.trim();
    if seg.is_empty() {
        return None;
    }
    let decoded = percent_decode(seg);
    let clean = sanitize_filename(&decoded).ok()?;
    let ext = extract_extension_from_str(&clean);
    if is_allowed_ext(&ext) {
        Some(clean)
    } else {
        None
    }
}

fn ext_from_content_type(ct: &str) -> Option<&'static str> {
    let lower = ct.to_ascii_lowercase();
    if lower.contains("pdf") {
        Some("pdf")
    } else if lower.contains("rar") || lower.contains("cbr") {
        Some("cbr")
    } else if lower.contains("7z") || lower.contains("cb7") {
        Some("cb7")
    } else if lower.contains("tar") || lower.contains("cbt") {
        Some("cbt")
    } else if lower.contains("epub") {
        Some("epub")
    } else if lower.contains("zip") || lower.contains("cbz") {
        Some("cbz")
    } else {
        None
    }
}

#[derive(Debug, PartialEq, Eq)]
struct ResolvedFilenamePlan {
    filename: String,
    has_explicit_ext: bool,
}

fn resolve_response_filename(
    title: &str,
    initial_url: &str,
    redirected_url: &str,
    cd_filename: Option<&str>,
    ct_ext: Option<&str>,
) -> Result<ResolvedFilenamePlan, String> {
    if let Some(cd) = cd_filename {
        if is_blocked_extension(cd) {
            return Err(UNSUPPORTED_FILE_MESSAGE.to_string());
        }
        if let Ok(clean_cd) = sanitize_filename(cd) {
            let ext = extract_extension_from_str(&clean_cd);
            if is_allowed_ext(&ext) {
                return Ok(ResolvedFilenamePlan {
                    filename: clean_cd,
                    has_explicit_ext: true,
                });
            }
            let fallback_ext = ct_ext.unwrap_or("cbz");
            let with_ext = sanitize_filename(&format!("{clean_cd}.{fallback_ext}"))?;
            return Ok(ResolvedFilenamePlan {
                filename: with_ext,
                has_explicit_ext: ct_ext.is_some(),
            });
        }
    }

    if let Some(redir_name) = allowed_filename_from_url_str(redirected_url) {
        return Ok(ResolvedFilenamePlan {
            filename: redir_name,
            has_explicit_ext: true,
        });
    }

    if let Some(orig_name) = allowed_filename_from_url_str(initial_url) {
        return Ok(ResolvedFilenamePlan {
            filename: orig_name,
            has_explicit_ext: true,
        });
    }

    let ext = ct_ext.unwrap_or("cbz");
    Ok(ResolvedFilenamePlan {
        filename: build_safe_filename(title, ext),
        has_explicit_ext: ct_ext.is_some(),
    })
}

/// Rejects HTML error pages, scripts, and executables; detects comic archive format from magic bytes.
pub fn inspect_magic_bytes(bytes: &[u8]) -> Result<Option<&'static str>, String> {
    if bytes.is_empty() {
        return Err("Downloaded file is empty.".to_string());
    }

    let trimmed_ascii = String::from_utf8_lossy(&bytes[..bytes.len().min(64)])
        .trim_start()
        .to_ascii_lowercase();
    if trimmed_ascii.starts_with("<!doctype")
        || trimmed_ascii.starts_with("<html")
        || trimmed_ascii.starts_with("<head")
        || trimmed_ascii.starts_with("<?xml") && trimmed_ascii.contains("<html")
        || bytes.starts_with(b"MZ")
        || bytes.starts_with(b"\x7fELF")
        || bytes.starts_with(b"#!")
    {
        return Err(
            "Download aborted: server returned an HTML page or executable instead of a comic file."
                .to_string(),
        );
    }

    if bytes.starts_with(b"PK\x03\x04")
        || bytes.starts_with(b"PK\x05\x06")
        || bytes.starts_with(b"PK\x07\x08")
    {
        return Ok(Some("cbz"));
    }
    if bytes.starts_with(b"Rar!") {
        return Ok(Some("cbr"));
    }
    if bytes.windows(5).any(|w| w == b"%PDF-") {
        return Ok(Some("pdf"));
    }
    if bytes.starts_with(b"7z\xbc\xaf\x27\x1c") {
        return Ok(Some("cb7"));
    }
    Ok(None)
}

fn clean_display_path(path: &Path) -> String {
    let raw = path.to_string_lossy().to_string();
    raw.strip_prefix(r"\\?\").unwrap_or(&raw).to_string()
}

fn resolve_destination_dir(
    app: &AppHandle,
    db: &Database,
    folder_id: Option<i64>,
    dest_dir_override: Option<&str>,
) -> Result<(Option<i64>, PathBuf), String> {
    if let Some(fid) = folder_id {
        let folder = db
            .get_folder(fid)?
            .ok_or_else(|| "Selected library folder no longer exists.".to_string())?;
        let p = PathBuf::from(&folder.path);
        fs::create_dir_all(&p)
            .map_err(|e| format!("Failed to access library folder {}: {e}", p.display()))?;
        return Ok((Some(fid), fs::canonicalize(&p).unwrap_or(p)));
    }

    if let Some(raw_dir) = dest_dir_override.map(str::trim).filter(|s| !s.is_empty()) {
        let p = PathBuf::from(raw_dir);
        fs::create_dir_all(&p)
            .map_err(|e| format!("Failed to create destination folder {}: {e}", p.display()))?;
        let canon = fs::canonicalize(&p).unwrap_or(p);
        let fid = find_enclosing_folder_id(db, &canon);
        return Ok((fid, canon));
    }

    let default_dir = default_download_dir(app);
    fs::create_dir_all(&default_dir).map_err(|e| {
        format!(
            "Failed to create default download folder {}: {e}",
            default_dir.display()
        )
    })?;
    let canon = fs::canonicalize(&default_dir).unwrap_or(default_dir);
    let fid = find_enclosing_folder_id(db, &canon);
    Ok((fid, canon))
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
    fn validates_enqueue_extensionless_handling() {
        let php_url = validate_download_url("https://example.invalid/cat.php?id=123").unwrap();
        let dls_url = validate_download_url("https://example.invalid/dls/42/main").unwrap();
        let exe_url = validate_download_url("https://example.invalid/payload.exe").unwrap();
        let cbz_url = validate_download_url("https://example.invalid/issue.cbz").unwrap();

        assert!(validate_enqueue_url(&php_url, false).is_err());
        assert!(validate_enqueue_url(&dls_url, false).is_err());
        assert!(validate_enqueue_url(&exe_url, false).is_err());
        assert!(validate_enqueue_url(&cbz_url, false).is_ok());

        // Extensionless / .php links are allowed upfront when allow_extensionless is true
        assert!(validate_enqueue_url(&php_url, true).is_ok());
        assert!(validate_enqueue_url(&dls_url, true).is_ok());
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
        assert_eq!(
            build_safe_filename("Amazing Spider-Man #1 (1963)", "cbz"),
            "Amazing_Spider-Man_1_1963.cbz"
        );
    }

    #[test]
    fn resolves_response_filename_and_rejects_blocked_cd() {
        assert!(resolve_response_filename(
            "Spider-Man #1",
            "https://example.invalid/dls/1",
            "https://example.invalid/dls/1",
            Some("installer.exe"),
            None
        )
        .is_err());

        assert!(resolve_response_filename(
            "Spider-Man #1",
            "https://example.invalid/cat.php?id=1",
            "https://example.invalid/cat.php?id=1",
            Some("error.html"),
            None
        )
        .is_err());

        let plan = resolve_response_filename(
            "Spider-Man #1",
            "https://example.invalid/cat.php?id=1",
            "https://cdn.example.invalid/files/Spider-Man%20001.cbr",
            None,
            None,
        )
        .unwrap();
        assert_eq!(plan.filename, "Spider-Man 001.cbr");
        assert!(plan.has_explicit_ext);

        let fallback_plan = resolve_response_filename(
            "Spider-Man #1",
            "https://example.invalid/dls/1",
            "https://example.invalid/dls/1",
            None,
            None,
        )
        .unwrap();
        assert_eq!(fallback_plan.filename, "Spider-Man_1.cbz");
        assert!(!fallback_plan.has_explicit_ext);
    }

    #[test]
    fn inspects_magic_bytes_and_detects_format() {
        assert_eq!(inspect_magic_bytes(b"PK\x03\x04rest").unwrap(), Some("cbz"));
        assert_eq!(inspect_magic_bytes(b"Rar!\x1a\x07\x00").unwrap(), Some("cbr"));
        assert_eq!(inspect_magic_bytes(b"%PDF-1.7\n").unwrap(), Some("pdf"));
        assert_eq!(inspect_magic_bytes(b"7z\xbc\xaf\x27\x1c").unwrap(), Some("cb7"));

        // Unknown binary header (e.g. tar/cbt) should not fail; HTML/executables/empty must fail
        assert_eq!(inspect_magic_bytes(b"ustar\x00").unwrap(), None);
        assert!(inspect_magic_bytes(b"<!DOCTYPE html><html>404</html>").is_err());
        assert!(inspect_magic_bytes(b"<html><body>Denied</body></html>").is_err());
        assert!(inspect_magic_bytes(b"MZ\x90\x00").is_err());
        assert!(inspect_magic_bytes(b"").is_err());
    }
}
