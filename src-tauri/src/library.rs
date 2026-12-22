use crate::covers::spawn_cover_extraction;
use crate::db::{Database, ScannedComicInput};
use crate::metadata::{
    comic_format_from_path, compute_partial_sha256, inspect_zip_comic, is_allowed_comic_extension,
    parse_comic_filename,
};
use serde::Serialize;
use std::collections::HashSet;
use std::path::{Path, PathBuf};
use std::sync::{Arc, Mutex};
use std::time::UNIX_EPOCH;
use tauri::{AppHandle, Emitter, Manager};
use walkdir::WalkDir;

#[derive(Debug, Clone, Serialize)]
pub struct ScanProgressPayload {
    pub folder_id: i64,
    pub scanned: usize,
    pub total: usize,
    pub current_file: String,
    pub done: bool,
}

pub struct LibraryScanLock(pub Mutex<()>);

pub fn scan_folder_sync(
    db: &Database,
    folder_id: i64,
    folder_path: &Path,
    mut on_progress: impl FnMut(ScanProgressPayload),
) -> Result<usize, String> {
    if !folder_path.is_dir() {
        return Err(format!("Folder does not exist: {}", folder_path.display()));
    }

    let existing = db.get_folder_scan_index(folder_id)?;
    let mut candidate_files: Vec<PathBuf> = Vec::new();

    for entry in WalkDir::new(folder_path).follow_links(false).into_iter().flatten() {
        if !entry.file_type().is_file() {
            continue;
        }
        let path = entry.path();
        if is_allowed_comic_extension(path) {
            candidate_files.push(path.to_path_buf());
        }
    }

    let total = candidate_files.len();
    let mut seen_paths = HashSet::with_capacity(total);
    let mut updated_count = 0usize;

    for (idx, file_path) in candidate_files.iter().enumerate() {
        let abs_str = normalize_path_string(file_path);
        seen_paths.insert(abs_str.clone());

        let filename = file_path
            .file_name()
            .and_then(|s| s.to_str())
            .unwrap_or("comic")
            .to_string();

        if idx % 10 == 0 || idx + 1 == total {
            on_progress(ScanProgressPayload {
                folder_id,
                scanned: idx + 1,
                total,
                current_file: filename.clone(),
                done: false,
            });
        }

        let Ok(meta) = std::fs::metadata(file_path) else {
            continue;
        };
        let file_size = meta.len() as i64;
        let mtime = meta
            .modified()
            .ok()
            .and_then(|t| t.duration_since(UNIX_EPOCH).ok())
            .map(|d| d.as_secs() as i64)
            .unwrap_or(0);

        if let Some((_, prev_mtime, prev_size)) = existing.get(&abs_str) {
            if *prev_mtime == mtime && *prev_size == file_size {
                continue;
            }
        }

        let format = comic_format_from_path(file_path);
        let rel_dir = file_path
            .parent()
            .and_then(|p| p.strip_prefix(folder_path).ok())
            .map(|p| p.to_string_lossy().replace('\\', "/"))
            .unwrap_or_default();

        let parsed = parse_comic_filename(&filename);
        let mut title = parsed.title;
        let mut series = parsed.series;
        let mut issue_num = parsed.issue_num;
        let mut volume = parsed.volume;
        let mut year = parsed.year;
        let mut publisher = String::new();
        let mut creators = String::new();
        let mut summary = String::new();
        let mut page_count = 0i64;
        let mut comic_info_json = "{}".to_string();
        let cover_status = if format == "cbr" {
            "unsupported_cbr".to_string()
        } else if format == "pdf" {
            "placeholder".to_string()
        } else {
            "pending".to_string()
        };

        if format == "cbz" || format == "zip" {
            if let Ok(inspected) = inspect_zip_comic(file_path) {
                page_count = inspected.page_count;
                if let Some(ci) = inspected.comic_info {
                    if !ci.series.is_empty() {
                        series = ci.series.clone();
                    }
                    if !ci.number.is_empty() {
                        issue_num = ci.number.clone();
                    }
                    if !ci.title.is_empty() {
                        title = if !series.is_empty() && !issue_num.is_empty() && !ci.title.contains(&series) {
                            format!("{series} #{issue_num} — {}", ci.title)
                        } else {
                            ci.title.clone()
                        };
                    } else if !series.is_empty() && !issue_num.is_empty() {
                        title = format!("{series} #{issue_num}");
                    }
                    if !ci.volume.is_empty() {
                        volume = ci.volume.clone();
                    }
                    if ci.year.is_some() {
                        year = ci.year;
                    }
                    if !ci.publisher.is_empty() {
                        publisher = ci.publisher.clone();
                    }
                    if !ci.creators.is_empty() {
                        creators = ci.creators.clone();
                    }
                    if !ci.summary.is_empty() {
                        summary = ci.summary.clone();
                    }
                    if let Some(pc) = ci.page_count {
                        if page_count == 0 {
                            page_count = pc;
                        }
                    }
                    if let Ok(json) = serde_json::to_string(&ci) {
                        comic_info_json = json;
                    }
                }
            }
        }

        let file_hash = compute_partial_sha256(file_path, file_size as u64).unwrap_or_default();

        db.upsert_scanned_comic(&ScannedComicInput {
            folder_id,
            path: abs_str,
            rel_dir,
            filename,
            format,
            title,
            series,
            issue_num,
            volume,
            year,
            publisher,
            creators,
            summary,
            page_count,
            file_size,
            file_hash,
            mtime,
            cover_status,
            comic_info_json,
        })?;
        updated_count += 1;
    }

    let pruned = db.prune_missing_comics(folder_id, &seen_paths)?;
    db.mark_folder_scanned(folder_id)?;

    on_progress(ScanProgressPayload {
        folder_id,
        scanned: total,
        total,
        current_file: String::new(),
        done: true,
    });

    Ok(updated_count + pruned)
}

pub fn trigger_background_scan(app: &AppHandle, target_folder_id: Option<i64>) {
    let app_handle = app.clone();
    std::thread::spawn(move || {
        let lock = app_handle.state::<LibraryScanLock>();
        let Ok(_guard) = lock.0.lock() else {
            return;
        };
        let db = app_handle.state::<Arc<Database>>().inner().clone();
        let Ok(folders) = db.list_folders() else {
            return;
        };

        let mut any_changed = false;
        for folder in folders {
            if let Some(fid) = target_folder_id {
                if folder.id != fid {
                    continue;
                }
            }
            let folder_id = folder.id;
            let folder_path = PathBuf::from(&folder.path);
            let res = scan_folder_sync(&db, folder_id, &folder_path, |progress| {
                let _ = app_handle.emit("panel://scan-progress", progress);
            });
            if let Ok(changed) = res {
                if changed > 0 {
                    any_changed = true;
                }
                let _ = app_handle.emit(
                    "panel://library-updated",
                    serde_json::json!({ "folder_id": folder_id }),
                );
            }
        }

        if any_changed || target_folder_id.is_some() {
            spawn_cover_extraction(&app_handle);
        }
    });
}

fn normalize_path_string(path: &Path) -> String {
    let s = path.to_string_lossy().to_string();
    #[cfg(windows)]
    {
        if let Some(stripped) = s.strip_prefix(r"\\?\") {
            return stripped.to_string();
        }
    }
    s
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::io::Write;
    use std::time::{SystemTime, UNIX_EPOCH};
    use zip::write::SimpleFileOptions;
    use zip::ZipWriter;

    fn make_temp_dir(name: &str) -> PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let dir = std::env::temp_dir().join(format!("panel_scan_{name}_{nanos}"));
        std::fs::create_dir_all(&dir).unwrap();
        dir
    }

    fn write_test_cbz(path: &Path, series: &str, number: &str) {
        let file = std::fs::File::create(path).unwrap();
        let mut zip = ZipWriter::new(file);
        let opts = SimpleFileOptions::default();

        zip.start_file("ComicInfo.xml", opts).unwrap();
        let xml = format!(
            "<ComicInfo><Series>{series}</Series><Number>{number}</Number><Publisher>Marvel</Publisher><Year>2024</Year></ComicInfo>"
        );
        zip.write_all(xml.as_bytes()).unwrap();

        zip.start_file("01.jpg", opts).unwrap();
        zip.write_all(b"\xFF\xD8\xFF\xD9").unwrap();
        zip.start_file("02.jpg", opts).unwrap();
        zip.write_all(b"\xFF\xD8\xFF\xD9").unwrap();
        zip.finish().unwrap();
    }

    #[test]
    fn incremental_scan_ignores_non_comics_and_detects_duplicates() {
        let dir = make_temp_dir("inc");
        let sub = dir.join("Marvel");
        std::fs::create_dir_all(&sub).unwrap();

        let cbz1 = sub.join("Spider-Man #1.cbz");
        let cbz2 = sub.join("Spider-Man #1 copy.cbz");
        let bad = sub.join("installer.exe");
        write_test_cbz(&cbz1, "Amazing Spider-Man", "1");
        write_test_cbz(&cbz2, "Amazing Spider-Man", "1");
        std::fs::write(&bad, b"MZ").unwrap();

        let db = Database::open_in_memory().unwrap();
        let folder = db.add_folder(dir.to_str().unwrap(), Some("Test")).unwrap();

        let changed = scan_folder_sync(&db, folder.id, &dir, |_| {}).unwrap();
        assert_eq!(changed, 2);

        // Second incremental scan with unchanged mtime/size should update 0
        let changed_again = scan_folder_sync(&db, folder.id, &dir, |_| {}).unwrap();
        assert_eq!(changed_again, 0);

        let res = db.query_comics(&Default::default()).unwrap();
        assert_eq!(res.total, 2);
        assert_eq!(res.items[0].page_count, 2);
        assert_eq!(res.items[0].publisher, "Marvel");

        let dupes = db.find_duplicates(Some("hash")).unwrap();
        assert_eq!(dupes.len(), 1);
        assert_eq!(dupes[0].items.len(), 2);

        // Remove one file and rescan -> pruned
        std::fs::remove_file(&cbz2).unwrap();
        let changed_prune = scan_folder_sync(&db, folder.id, &dir, |_| {}).unwrap();
        assert_eq!(changed_prune, 1);
        assert_eq!(db.query_comics(&Default::default()).unwrap().total, 1);

        let _ = std::fs::remove_dir_all(dir);
    }
}
