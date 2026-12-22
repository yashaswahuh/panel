use crate::db::{AdjacentIssue, BookmarkRecord, Database, SeriesPrefs};
use crate::metadata::{
    comic_format_from_path, is_image_entry, natural_cmp, parse_comic_filename,
};
use crate::validate_readable_comic_path;
use serde::Serialize;
use std::collections::HashMap;
use std::fs::File;
use std::io::Read;
use std::path::Path;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::{Arc, Mutex};
use zip::ZipArchive;

pub const PAGE_CACHE_MAX_BYTES: usize = 128 * 1024 * 1024;

#[derive(Debug, Clone)]
pub struct ReaderSession {
    pub session_id: String,
    pub comic_id: Option<i64>,
    pub path: String,
    pub format: String,
    pub page_entries: Vec<String>,
}

#[derive(Debug, Clone, Serialize)]
pub struct ReaderSessionInfo {
    pub session_id: String,
    pub comic_id: Option<i64>,
    pub path: String,
    pub title: String,
    pub series: String,
    pub issue_num: String,
    pub publisher: String,
    pub year: Option<i64>,
    pub creators: String,
    pub summary: String,
    pub format: String,
    pub page_count: i64,
    pub current_page: i64,
    pub saved_zoom: f64,
    pub read_status: String,
    pub bookmarks: Vec<BookmarkRecord>,
    pub series_prefs: Option<SeriesPrefs>,
    pub prev_comic: Option<AdjacentIssue>,
    pub next_comic: Option<AdjacentIssue>,
}

#[derive(Debug, Clone)]
struct CachedPage {
    bytes: Vec<u8>,
    mime: String,
    last_used: u64,
}

pub struct PageLruCache {
    max_bytes: usize,
    total_bytes: usize,
    tick: u64,
    entries: HashMap<(String, usize), CachedPage>,
}

impl PageLruCache {
    pub fn with_capacity(max_bytes: usize) -> Self {
        Self {
            max_bytes,
            total_bytes: 0,
            tick: 0,
            entries: HashMap::new(),
        }
    }

    pub fn get(&mut self, session_id: &str, page_index: usize) -> Option<(Vec<u8>, String)> {
        self.tick += 1;
        let tick = self.tick;
        let key = (session_id.to_string(), page_index);
        if let Some(entry) = self.entries.get_mut(&key) {
            entry.last_used = tick;
            return Some((entry.bytes.clone(), entry.mime.clone()));
        }
        None
    }

    pub fn contains(&self, session_id: &str, page_index: usize) -> bool {
        self.entries
            .contains_key(&(session_id.to_string(), page_index))
    }

    pub fn insert(&mut self, session_id: &str, page_index: usize, bytes: Vec<u8>, mime: String) {
        let size = bytes.len();
        if size > self.max_bytes {
            return;
        }
        let key = (session_id.to_string(), page_index);
        if let Some(prev) = self.entries.remove(&key) {
            self.total_bytes = self.total_bytes.saturating_sub(prev.bytes.len());
        }

        while self.total_bytes + size > self.max_bytes && !self.entries.is_empty() {
            if let Some(oldest_key) = self
                .entries
                .iter()
                .min_by_key(|(_, v)| v.last_used)
                .map(|(k, _)| k.clone())
            {
                if let Some(removed) = self.entries.remove(&oldest_key) {
                    self.total_bytes = self.total_bytes.saturating_sub(removed.bytes.len());
                }
            } else {
                break;
            }
        }

        self.tick += 1;
        self.total_bytes += size;
        self.entries.insert(
            key,
            CachedPage {
                bytes,
                mime,
                last_used: self.tick,
            },
        );
    }

    pub fn evict_session(&mut self, session_id: &str) {
        let keys: Vec<(String, usize)> = self
            .entries
            .keys()
            .filter(|(sid, _)| sid == session_id)
            .cloned()
            .collect();
        for k in keys {
            if let Some(removed) = self.entries.remove(&k) {
                self.total_bytes = self.total_bytes.saturating_sub(removed.bytes.len());
            }
        }
    }

    pub fn total_bytes(&self) -> usize {
        self.total_bytes
    }
}

pub struct ReaderState {
    sessions: Mutex<HashMap<String, ReaderSession>>,
    cache: Mutex<PageLruCache>,
    next_id: AtomicU64,
}

impl Default for ReaderState {
    fn default() -> Self {
        Self::new()
    }
}

impl ReaderState {
    pub fn new() -> Self {
        Self {
            sessions: Mutex::new(HashMap::new()),
            cache: Mutex::new(PageLruCache::with_capacity(PAGE_CACHE_MAX_BYTES)),
            next_id: AtomicU64::new(1),
        }
    }

    pub fn open_comic_session(
        &self,
        db: &Database,
        comic_id: Option<i64>,
        raw_path: Option<&str>,
    ) -> Result<ReaderSessionInfo, String> {
        let db_record = if let Some(cid) = comic_id {
            db.get_comic_by_id(cid)?
        } else if let Some(p) = raw_path {
            db.get_comic_by_path(p)?
        } else {
            None
        };

        let resolved_input_path = match (&db_record, raw_path) {
            (Some(rec), _) => rec.path.clone(),
            (None, Some(p)) => p.to_string(),
            (None, None) => return Err("Either comic_id or path must be provided.".to_string()),
        };

        let valid_path = validate_readable_comic_path(&resolved_input_path)?;
        let clean_path = crate::clean_windows_verbatim_prefix(&valid_path);
        let format = comic_format_from_path(&valid_path);

        if format == "cbr" {
            return Err(
                "CBR (RAR) native decoding is not bundled; convert to .cbz, .zip, or .pdf to read."
                    .to_string(),
            );
        }

        let (page_entries, page_count) = if format == "cbz" || format == "zip" {
            let entries = list_zip_page_entries(&valid_path)?;
            let count = entries.len() as i64;
            (entries, count)
        } else if format == "pdf" {
            let count = db_record.as_ref().map(|r| r.page_count).unwrap_or(0);
            (Vec::new(), count)
        } else {
            return Err(format!("Unsupported comic format: .{format}"));
        };

        let effective_comic_id = db_record.as_ref().map(|r| r.id).or(comic_id);
        if let Some(cid) = effective_comic_id {
            if page_count > 0 {
                let cur = db_record.as_ref().map(|r| r.current_page).unwrap_or(0);
                let _ = db.update_comic_progress(cid, cur, Some(page_count), None, None);
            }
        }

        let filename = valid_path
            .file_name()
            .and_then(|s| s.to_str())
            .unwrap_or("comic")
            .to_string();
        let parsed = parse_comic_filename(&filename);

        let title = db_record
            .as_ref()
            .map(|r| r.title.clone())
            .filter(|s| !s.is_empty())
            .unwrap_or_else(|| parsed.title.clone());
        let series = db_record
            .as_ref()
            .map(|r| r.series.clone())
            .unwrap_or_else(|| parsed.series.clone());
        let issue_num = db_record
            .as_ref()
            .map(|r| r.issue_num.clone())
            .unwrap_or_else(|| parsed.issue_num.clone());
        let publisher = db_record
            .as_ref()
            .map(|r| r.publisher.clone())
            .unwrap_or_default();
        let year = db_record.as_ref().and_then(|r| r.year).or(parsed.year);
        let creators = db_record
            .as_ref()
            .map(|r| r.creators.clone())
            .unwrap_or_default();
        let summary = db_record
            .as_ref()
            .map(|r| r.summary.clone())
            .unwrap_or_default();
        let current_page = db_record.as_ref().map(|r| r.current_page).unwrap_or(0);
        let saved_zoom = db_record.as_ref().map(|r| r.saved_zoom).unwrap_or(1.0);
        let read_status = db_record
            .as_ref()
            .map(|r| r.read_status.clone())
            .unwrap_or_else(|| "unread".to_string());

        let series_key = if !series.trim().is_empty() {
            series.trim().to_ascii_lowercase()
        } else {
            parsed.series.trim().to_ascii_lowercase()
        };
        let series_prefs = if !series_key.is_empty() {
            db.get_series_prefs(&series_key).ok().flatten()
        } else {
            None
        };

        let bookmarks = if let Some(cid) = effective_comic_id {
            db.list_bookmarks(cid).unwrap_or_default()
        } else {
            Vec::new()
        };

        let adjacent = if let Some(cid) = effective_comic_id {
            db.get_adjacent_issues(cid).unwrap_or_default()
        } else {
            Default::default()
        };

        let seq = self.next_id.fetch_add(1, Ordering::Relaxed);
        let session_id = format!("s{seq}_{}", crate::db::now_unix_ms());

        let session = ReaderSession {
            session_id: session_id.clone(),
            comic_id: effective_comic_id,
            path: clean_path.clone(),
            format: format.to_ascii_uppercase(),
            page_entries,
        };

        if let Ok(mut guard) = self.sessions.lock() {
            guard.insert(session_id.clone(), session);
        }

        Ok(ReaderSessionInfo {
            session_id,
            comic_id: effective_comic_id,
            path: clean_path,
            title,
            series,
            issue_num,
            publisher,
            year,
            creators,
            summary,
            format: format.to_ascii_uppercase(),
            page_count,
            current_page,
            saved_zoom,
            read_status,
            bookmarks,
            series_prefs,
            prev_comic: adjacent.prev_comic,
            next_comic: adjacent.next_comic,
        })
    }

    pub fn get_or_extract_page(
        &self,
        session_id: &str,
        page_index: usize,
    ) -> Result<(Vec<u8>, String), String> {
        if let Ok(mut cache) = self.cache.lock() {
            if let Some(hit) = cache.get(session_id, page_index) {
                return Ok(hit);
            }
        }

        let (archive_path, entry_name) = {
            let guard = self
                .sessions
                .lock()
                .map_err(|_| "Session lock poisoned".to_string())?;
            let session = guard
                .get(session_id)
                .ok_or_else(|| format!("Reader session '{session_id}' not found"))?;
            let entry = session
                .page_entries
                .get(page_index)
                .cloned()
                .ok_or_else(|| format!("Page index {page_index} out of bounds"))?;
            (session.path.clone(), entry)
        };

        let (bytes, mime) = extract_zip_page_bytes(Path::new(&archive_path), &entry_name)?;
        if let Ok(mut cache) = self.cache.lock() {
            cache.insert(session_id, page_index, bytes.clone(), mime.clone());
        }
        Ok((bytes, mime))
    }

    pub fn close_session(&self, session_id: &str) {
        if let Ok(mut guard) = self.sessions.lock() {
            guard.remove(session_id);
        }
        if let Ok(mut cache) = self.cache.lock() {
            cache.evict_session(session_id);
        }
    }

    pub fn spawn_preload(reader: Arc<ReaderState>, session_id: String, page_index: usize) {
        std::thread::spawn(move || {
            let (archive_path, targets) = {
                let Ok(guard) = reader.sessions.lock() else {
                    return;
                };
                let Some(session) = guard.get(&session_id) else {
                    return;
                };
                let len = session.page_entries.len();
                if len == 0 {
                    return;
                }
                let mut indices = vec![page_index, page_index + 1, page_index + 2, page_index + 3];
                if page_index > 0 {
                    indices.push(page_index - 1);
                }
                let mut dedup = Vec::new();
                for idx in indices {
                    if idx < len && !dedup.contains(&idx) {
                        dedup.push(idx);
                    }
                }
                let list: Vec<(usize, String)> = dedup
                    .into_iter()
                    .map(|idx| (idx, session.page_entries[idx].clone()))
                    .collect();
                (session.path.clone(), list)
            };

            for (idx, entry_name) in targets {
                let already = reader
                    .cache
                    .lock()
                    .map(|c| c.contains(&session_id, idx))
                    .unwrap_or(false);
                if already {
                    continue;
                }
                if let Ok((bytes, mime)) =
                    extract_zip_page_bytes(Path::new(&archive_path), &entry_name)
                {
                    if let Ok(mut cache) = reader.cache.lock() {
                        cache.insert(&session_id, idx, bytes, mime);
                    }
                }
            }
        });
    }
}

pub fn list_zip_page_entries(path: &Path) -> Result<Vec<String>, String> {
    let file = File::open(path).map_err(|e| format!("Failed to open comic archive: {e}"))?;
    let mut archive = ZipArchive::new(file).map_err(|e| format!("Invalid CBZ/ZIP archive: {e}"))?;

    let mut entries = Vec::new();
    for i in 0..archive.len() {
        let Ok(entry) = archive.by_index(i) else {
            continue;
        };
        if entry.is_dir() {
            continue;
        }
        let name = entry.name().to_string();
        if is_image_entry(&name) {
            entries.push(name);
        }
    }
    entries.sort_by(|a, b| natural_cmp(a, b));
    Ok(entries)
}

pub fn detect_image_mime(entry_name: &str, bytes: &[u8]) -> String {
    if bytes.starts_with(&[0xFF, 0xD8, 0xFF]) {
        return "image/jpeg".to_string();
    }
    if bytes.starts_with(&[0x89, 0x50, 0x4E, 0x47]) {
        return "image/png".to_string();
    }
    if bytes.len() >= 12 && &bytes[0..4] == b"RIFF" && &bytes[8..12] == b"WEBP" {
        return "image/webp".to_string();
    }
    if bytes.starts_with(b"GIF87a") || bytes.starts_with(b"GIF89a") {
        return "image/gif".to_string();
    }

    match Path::new(entry_name)
        .extension()
        .and_then(|e| e.to_str())
        .map(|s| s.to_ascii_lowercase())
        .as_deref()
    {
        Some("png") => "image/png",
        Some("webp") => "image/webp",
        Some("gif") => "image/gif",
        Some("bmp") => "image/bmp",
        _ => "image/jpeg",
    }
    .to_string()
}

pub fn extract_zip_page_bytes(path: &Path, entry_name: &str) -> Result<(Vec<u8>, String), String> {
    let file = File::open(path).map_err(|e| format!("Failed to open comic archive: {e}"))?;
    let mut archive = ZipArchive::new(file).map_err(|e| format!("Invalid CBZ/ZIP archive: {e}"))?;
    let mut entry = archive
        .by_name(entry_name)
        .map_err(|e| format!("Missing page '{entry_name}': {e}"))?;
    let mut bytes = Vec::with_capacity(entry.size().min(32 * 1024 * 1024) as usize);
    entry
        .read_to_end(&mut bytes)
        .map_err(|e| format!("Failed to read page '{entry_name}': {e}"))?;
    let mime = detect_image_mime(entry_name, &bytes);
    Ok((bytes, mime))
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::db::ScannedComicInput;
    use std::io::Write;
    use std::path::PathBuf;
    use std::time::{SystemTime, UNIX_EPOCH};
    use zip::write::SimpleFileOptions;
    use zip::ZipWriter;

    fn make_temp_dir(name: &str) -> PathBuf {
        let nanos = SystemTime::now()
            .duration_since(UNIX_EPOCH)
            .unwrap()
            .as_nanos();
        let dir = std::env::temp_dir().join(format!("panel_reader_{name}_{nanos}"));
        std::fs::create_dir_all(&dir).unwrap();
        dir
    }

    #[test]
    fn zip_page_listing_and_extraction_natural_order() {
        let dir = make_temp_dir("zip_pages");
        let cbz_path = dir.join("Daredevil #1.cbz");
        {
            let file = File::create(&cbz_path).unwrap();
            let mut zip = ZipWriter::new(file);
            let opts = SimpleFileOptions::default();

            zip.start_file("10.png", opts).unwrap();
            zip.write_all(&[0x89, 0x50, 0x4E, 0x47, 0x01]).unwrap();
            zip.start_file("2.jpg", opts).unwrap();
            zip.write_all(&[0xFF, 0xD8, 0xFF, 0x02]).unwrap();
            zip.start_file("1.jpg", opts).unwrap();
            zip.write_all(&[0xFF, 0xD8, 0xFF, 0x01]).unwrap();
            zip.start_file("ComicInfo.xml", opts).unwrap();
            zip.write_all(b"<ComicInfo/>").unwrap();
            zip.finish().unwrap();
        }

        let db = Database::open_in_memory().unwrap();
        let state = ReaderState::new();
        let info = state
            .open_comic_session(&db, None, Some(cbz_path.to_str().unwrap()))
            .unwrap();
        assert_eq!(info.page_count, 3);
        assert_eq!(info.format, "CBZ");

        let (p0, m0) = state.get_or_extract_page(&info.session_id, 0).unwrap();
        assert_eq!(p0, vec![0xFF, 0xD8, 0xFF, 0x01]);
        assert_eq!(m0, "image/jpeg");

        let (p2, m2) = state.get_or_extract_page(&info.session_id, 2).unwrap();
        assert_eq!(p2, vec![0x89, 0x50, 0x4E, 0x47, 0x01]);
        assert_eq!(m2, "image/png");

        state.close_session(&info.session_id);
        assert!(state.get_or_extract_page(&info.session_id, 0).is_err());

        let _ = std::fs::remove_dir_all(dir);
    }

    #[test]
    fn lru_cache_enforces_byte_budget_and_evicts_oldest() {
        let mut cache = PageLruCache::with_capacity(10);
        cache.insert("s1", 0, vec![1, 2, 3, 4], "image/jpeg".to_string());
        cache.insert("s1", 1, vec![5, 6, 7, 8], "image/jpeg".to_string());
        // Touch page 0 so page 1 becomes least recently used
        assert!(cache.get("s1", 0).is_some());
        cache.insert("s1", 2, vec![9, 10, 11, 12], "image/jpeg".to_string());

        assert!(cache.total_bytes() <= 10);
        assert!(cache.contains("s1", 0));
        assert!(!cache.contains("s1", 1));
        assert!(cache.contains("s1", 2));
    }

    #[test]
    fn cbr_returns_clear_error() {
        let dir = make_temp_dir("cbr_err");
        let cbr = dir.join("old.cbr");
        std::fs::write(&cbr, b"Rar!\x1a\x07").unwrap();

        let db = Database::open_in_memory().unwrap();
        let state = ReaderState::new();
        let err = state
            .open_comic_session(&db, None, Some(cbr.to_str().unwrap()))
            .unwrap_err();
        assert!(err.contains("CBR (RAR) native decoding is not bundled"));

        let _ = std::fs::remove_dir_all(dir);
    }

    #[test]
    fn bookmarks_series_prefs_and_adjacent_issues_work() {
        let db = Database::open_in_memory().unwrap();
        let folder = db.add_folder("C:/Comics", Some("Comics")).unwrap();

        let make_comic = |name: &str, issue: &str| ScannedComicInput {
            folder_id: folder.id,
            path: format!("C:/Comics/{name}"),
            rel_dir: String::new(),
            filename: name.to_string(),
            format: "cbz".to_string(),
            title: format!("Invincible #{issue}"),
            series: "Invincible".to_string(),
            issue_num: issue.to_string(),
            volume: "1".to_string(),
            year: Some(2003),
            publisher: "Image".to_string(),
            creators: String::new(),
            summary: String::new(),
            page_count: 22,
            file_size: 100,
            file_hash: name.to_string(),
            mtime: 1,
            cover_status: "ready".to_string(),
            comic_info_json: "{}".to_string(),
        };

        let id1 = db.upsert_scanned_comic(&make_comic("inv1.cbz", "1")).unwrap();
        let id10 = db.upsert_scanned_comic(&make_comic("inv10.cbz", "10")).unwrap();
        let id2 = db.upsert_scanned_comic(&make_comic("inv2.cbz", "2")).unwrap();

        // Bookmarks toggle on/off
        let bms = db.toggle_bookmark(id2, 5, None).unwrap();
        assert_eq!(bms.len(), 1);
        assert_eq!(bms[0].page, 5);
        assert_eq!(bms[0].label, "Page 6");
        let bms2 = db.toggle_bookmark(id2, 5, None).unwrap();
        assert!(bms2.is_empty());

        // Series prefs round-trip
        db.set_series_prefs("invincible", "rtl", "fit-width", "charcoal")
            .unwrap();
        let prefs = db.get_series_prefs("invincible").unwrap().unwrap();
        assert_eq!(prefs.mode, "rtl");
        assert_eq!(prefs.fit, "fit-width");
        assert_eq!(prefs.bg, "charcoal");

        // Adjacent issues ordered numerically (#1 < #2 < #10)
        let adj = db.get_adjacent_issues(id2).unwrap();
        assert_eq!(adj.prev_comic.unwrap().id, id1);
        assert_eq!(adj.next_comic.unwrap().id, id10);
    }
}
