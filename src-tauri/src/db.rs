use rusqlite::types::Value;
use rusqlite::{params, params_from_iter, Connection, OptionalExtension};
use serde::{Deserialize, Serialize};
use std::collections::{BTreeMap, HashMap};
use std::path::Path;
use std::sync::Mutex;
use std::time::{SystemTime, UNIX_EPOCH};

pub struct Database {
    conn: Mutex<Connection>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct FolderRecord {
    pub id: i64,
    pub path: String,
    pub label: String,
    pub added_at: i64,
    pub last_scan_at: Option<i64>,
    pub comic_count: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct ComicRecord {
    pub id: i64,
    pub folder_id: i64,
    pub path: String,
    pub rel_dir: String,
    pub filename: String,
    pub format: String,
    pub title: String,
    pub series: String,
    pub issue_num: String,
    pub volume: String,
    pub year: Option<i64>,
    pub publisher: String,
    pub creators: String,
    pub summary: String,
    pub page_count: i64,
    pub current_page: i64,
    pub saved_zoom: f64,
    pub read_status: String,
    pub is_favorite: bool,
    pub file_size: i64,
    pub file_hash: String,
    pub mtime: i64,
    pub date_added: i64,
    pub last_opened_at: Option<i64>,
    pub cover_status: String,
    pub comic_info_json: String,
    pub tags: Vec<String>,
}

#[derive(Debug, Clone, Default, Deserialize)]
pub struct ComicQuery {
    pub search: Option<String>,
    pub folder_id: Option<i64>,
    pub folder_path: Option<String>,
    pub section: Option<String>,
    pub list_id: Option<i64>,
    pub publisher: Option<String>,
    pub status: Option<String>,
    pub year: Option<i64>,
    pub tag: Option<String>,
    pub series: Option<String>,
    pub sort_by: Option<String>,
    pub sort_dir: Option<String>,
    pub offset: Option<i64>,
    pub limit: Option<i64>,
}

#[derive(Debug, Clone, Serialize)]
pub struct ComicQueryResult {
    pub items: Vec<ComicRecord>,
    pub total: i64,
}

#[derive(Debug, Clone, Serialize)]
pub struct FolderTreeNode {
    pub name: String,
    pub path: String,
    pub folder_id: i64,
    pub count: i64,
    pub children: Vec<FolderTreeNode>,
}

#[derive(Debug, Clone, Serialize)]
pub struct SeriesGroup {
    pub series: String,
    pub total_count: i64,
    pub unread_count: i64,
    pub read_count: i64,
    pub cover_comic_id: i64,
    pub next_unread_comic_id: Option<i64>,
    pub publishers: Vec<String>,
    pub years: Vec<i64>,
}

#[derive(Debug, Clone, Default, Deserialize)]
pub struct ComicPatch {
    pub title: Option<String>,
    pub series: Option<String>,
    pub issue_num: Option<String>,
    pub volume: Option<String>,
    pub year: Option<i64>,
    pub publisher: Option<String>,
    pub creators: Option<String>,
    pub summary: Option<String>,
    pub read_status: Option<String>,
    pub current_page: Option<i64>,
    pub page_count: Option<i64>,
    pub saved_zoom: Option<f64>,
    pub is_favorite: Option<bool>,
    pub last_opened_at: Option<i64>,
    pub tags: Option<Vec<String>>,
}

#[derive(Debug, Clone, Serialize)]
pub struct DuplicateGroup {
    pub group_key: String,
    pub reason: String,
    pub items: Vec<ComicRecord>,
}

#[derive(Debug, Clone, Serialize)]
pub struct ReadingListRecord {
    pub id: i64,
    pub name: String,
    pub description: String,
    pub created_at: i64,
    pub item_count: i64,
}

#[derive(Debug, Clone, Serialize)]
pub struct TagCount {
    pub name: String,
    pub count: i64,
}

#[derive(Debug, Clone, Serialize)]
pub struct SmartFilterRecord {
    pub id: i64,
    pub name: String,
    pub query_json: String,
    pub created_at: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SeriesPrefs {
    pub series_key: String,
    pub mode: String,
    pub fit: String,
    pub bg: String,
    pub updated_at: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct BookmarkRecord {
    pub id: i64,
    pub comic_id: i64,
    pub page: i64,
    pub label: String,
    pub created_at: i64,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct AdjacentIssue {
    pub id: i64,
    pub title: String,
    pub series: String,
    pub issue_num: String,
    pub path: String,
}

#[derive(Debug, Clone, Serialize, Deserialize, Default, PartialEq, Eq)]
pub struct AdjacentIssues {
    pub prev_comic: Option<AdjacentIssue>,
    pub next_comic: Option<AdjacentIssue>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SyncComicProgress {
    pub key: String,
    pub filename: String,
    pub file_size: i64,
    pub title: String,
    pub series: String,
    pub issue_num: String,
    pub current_page: i64,
    pub page_count: i64,
    pub saved_zoom: f64,
    pub read_status: String,
    pub is_favorite: bool,
    pub tags: Vec<String>,
    pub bookmarks: Vec<i64>,
    pub last_opened_at: Option<i64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SyncCustomList {
    pub name: String,
    pub description: String,
    pub items: Vec<String>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct SyncLibraryExport {
    pub comic_progress: Vec<SyncComicProgress>,
    pub favorites: Vec<String>,
    pub tags: HashMap<String, Vec<String>>,
    pub custom_lists: Vec<SyncCustomList>,
    pub series_prefs: Vec<SeriesPrefs>,
}

#[derive(Debug, Clone, Serialize, Deserialize, PartialEq, Eq)]
pub struct SyncImportResult {
    pub updated_comics: usize,
    pub updated_lists: usize,
}

#[derive(Debug, Clone)]
pub struct ScannedComicInput {
    pub folder_id: i64,
    pub path: String,
    pub rel_dir: String,
    pub filename: String,
    pub format: String,
    pub title: String,
    pub series: String,
    pub issue_num: String,
    pub volume: String,
    pub year: Option<i64>,
    pub publisher: String,
    pub creators: String,
    pub summary: String,
    pub page_count: i64,
    pub file_size: i64,
    pub file_hash: String,
    pub mtime: i64,
    pub cover_status: String,
    pub comic_info_json: String,
}

pub fn now_unix_ms() -> i64 {
    SystemTime::now()
        .duration_since(UNIX_EPOCH)
        .map(|d| d.as_millis() as i64)
        .unwrap_or(0)
}

impl Database {
    pub fn open(db_path: &Path) -> Result<Self, String> {
        if let Some(parent) = db_path.parent() {
            std::fs::create_dir_all(parent)
                .map_err(|e| format!("Failed to create database directory: {e}"))?;
        }
        let conn = Connection::open(db_path)
            .map_err(|e| format!("Failed to open SQLite database: {e}"))?;
        let db = Self {
            conn: Mutex::new(conn),
        };
        db.init_schema()?;
        Ok(db)
    }

    pub fn open_in_memory() -> Result<Self, String> {
        let conn = Connection::open_in_memory()
            .map_err(|e| format!("Failed to open in-memory SQLite database: {e}"))?;
        let db = Self {
            conn: Mutex::new(conn),
        };
        db.init_schema()?;
        Ok(db)
    }

    fn init_schema(&self) -> Result<(), String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.execute_batch(
            "
            PRAGMA journal_mode = WAL;
            PRAGMA foreign_keys = ON;
            PRAGMA cache_size = -2000;
            PRAGMA temp_store = FILE;
            PRAGMA mmap_size = 0;

            CREATE TABLE IF NOT EXISTS folders (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                path TEXT NOT NULL UNIQUE,
                label TEXT NOT NULL,
                added_at INTEGER NOT NULL,
                last_scan_at INTEGER
            );

            CREATE TABLE IF NOT EXISTS comics (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                folder_id INTEGER NOT NULL REFERENCES folders(id) ON DELETE CASCADE,
                path TEXT NOT NULL UNIQUE,
                rel_dir TEXT NOT NULL DEFAULT '',
                filename TEXT NOT NULL,
                format TEXT NOT NULL,
                title TEXT NOT NULL,
                series TEXT NOT NULL DEFAULT '',
                issue_num TEXT NOT NULL DEFAULT '',
                volume TEXT NOT NULL DEFAULT '',
                year INTEGER,
                publisher TEXT NOT NULL DEFAULT '',
                creators TEXT NOT NULL DEFAULT '',
                summary TEXT NOT NULL DEFAULT '',
                page_count INTEGER NOT NULL DEFAULT 0,
                current_page INTEGER NOT NULL DEFAULT 0,
                saved_zoom REAL NOT NULL DEFAULT 1.0,
                read_status TEXT NOT NULL DEFAULT 'unread',
                is_favorite INTEGER NOT NULL DEFAULT 0,
                file_size INTEGER NOT NULL DEFAULT 0,
                file_hash TEXT NOT NULL DEFAULT '',
                mtime INTEGER NOT NULL DEFAULT 0,
                date_added INTEGER NOT NULL,
                last_opened_at INTEGER,
                cover_status TEXT NOT NULL DEFAULT 'pending',
                comic_info_json TEXT NOT NULL DEFAULT '{}'
            );

            CREATE TABLE IF NOT EXISTS tags (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE COLLATE NOCASE
            );

            CREATE TABLE IF NOT EXISTS comic_tags (
                comic_id INTEGER NOT NULL REFERENCES comics(id) ON DELETE CASCADE,
                tag_id INTEGER NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
                PRIMARY KEY (comic_id, tag_id)
            );

            CREATE TABLE IF NOT EXISTS reading_lists (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                description TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS reading_list_items (
                list_id INTEGER NOT NULL REFERENCES reading_lists(id) ON DELETE CASCADE,
                comic_id INTEGER NOT NULL REFERENCES comics(id) ON DELETE CASCADE,
                position INTEGER NOT NULL DEFAULT 0,
                PRIMARY KEY (list_id, comic_id)
            );

            CREATE TABLE IF NOT EXISTS smart_filters (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                query_json TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS bookmarks (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                comic_id INTEGER NOT NULL REFERENCES comics(id) ON DELETE CASCADE,
                page INTEGER NOT NULL,
                label TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS series_prefs (
                series_key TEXT PRIMARY KEY,
                mode TEXT NOT NULL DEFAULT 'ltr',
                fit TEXT NOT NULL DEFAULT 'fit-screen',
                bg TEXT NOT NULL DEFAULT 'black',
                updated_at INTEGER NOT NULL
            );

            CREATE INDEX IF NOT EXISTS idx_comics_folder ON comics(folder_id);
            CREATE INDEX IF NOT EXISTS idx_comics_series ON comics(series);
            CREATE INDEX IF NOT EXISTS idx_comics_publisher ON comics(publisher);
            CREATE INDEX IF NOT EXISTS idx_comics_status ON comics(read_status);
            CREATE INDEX IF NOT EXISTS idx_comics_hash ON comics(file_hash);
            CREATE INDEX IF NOT EXISTS idx_comics_last_opened ON comics(last_opened_at);
            CREATE INDEX IF NOT EXISTS idx_comics_date_added ON comics(date_added);
            ",
        )
        .map_err(|e| format!("Failed to initialize SQLite schema: {e}"))?;
        Ok(())
    }

    pub fn list_folders(&self) -> Result<Vec<FolderRecord>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let mut stmt = conn
            .prepare(
                "SELECT f.id, f.path, f.label, f.added_at, f.last_scan_at,
                        (SELECT COUNT(*) FROM comics c WHERE c.folder_id = f.id) AS comic_count
                 FROM folders f
                 ORDER BY f.added_at ASC",
            )
            .map_err(|e| format!("list_folders query failed: {e}"))?;
        let rows = stmt
            .query_map([], |row| {
                Ok(FolderRecord {
                    id: row.get(0)?,
                    path: row.get(1)?,
                    label: row.get(2)?,
                    added_at: row.get(3)?,
                    last_scan_at: row.get(4)?,
                    comic_count: row.get(5)?,
                })
            })
            .map_err(|e| format!("list_folders map failed: {e}"))?;

        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| format!("list_folders row failed: {e}"))?);
        }
        Ok(out)
    }

    pub fn add_folder(&self, path: &str, label: Option<&str>) -> Result<FolderRecord, String> {
        let clean_path = path.trim();
        if clean_path.is_empty() {
            return Err("Folder path cannot be empty".to_string());
        }
        let default_label = Path::new(clean_path)
            .file_name()
            .and_then(|s| s.to_str())
            .filter(|s| !s.is_empty())
            .unwrap_or(clean_path);
        let final_label = label
            .map(|l| l.trim())
            .filter(|l| !l.is_empty())
            .unwrap_or(default_label);

        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let now = now_unix_ms();
        conn.execute(
            "INSERT INTO folders (path, label, added_at)
             VALUES (?1, ?2, ?3)
             ON CONFLICT(path) DO UPDATE SET label = excluded.label",
            params![clean_path, final_label, now],
        )
        .map_err(|e| format!("add_folder failed: {e}"))?;

        conn.query_row(
            "SELECT f.id, f.path, f.label, f.added_at, f.last_scan_at,
                    (SELECT COUNT(*) FROM comics c WHERE c.folder_id = f.id) AS comic_count
             FROM folders f WHERE f.path = ?1",
            params![clean_path],
            |row| {
                Ok(FolderRecord {
                    id: row.get(0)?,
                    path: row.get(1)?,
                    label: row.get(2)?,
                    added_at: row.get(3)?,
                    last_scan_at: row.get(4)?,
                    comic_count: row.get(5)?,
                })
            },
        )
        .map_err(|e| format!("add_folder fetch failed: {e}"))
    }

    pub fn remove_folder(&self, folder_id: i64) -> Result<(), String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.execute("DELETE FROM folders WHERE id = ?1", params![folder_id])
            .map_err(|e| format!("remove_folder failed: {e}"))?;
        Ok(())
    }

    pub fn get_folder(&self, folder_id: i64) -> Result<Option<FolderRecord>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.query_row(
            "SELECT f.id, f.path, f.label, f.added_at, f.last_scan_at,
                    (SELECT COUNT(*) FROM comics c WHERE c.folder_id = f.id) AS comic_count
             FROM folders f WHERE f.id = ?1",
            params![folder_id],
            |row| {
                Ok(FolderRecord {
                    id: row.get(0)?,
                    path: row.get(1)?,
                    label: row.get(2)?,
                    added_at: row.get(3)?,
                    last_scan_at: row.get(4)?,
                    comic_count: row.get(5)?,
                })
            },
        )
        .optional()
        .map_err(|e| format!("get_folder failed: {e}"))
    }

    pub fn mark_folder_scanned(&self, folder_id: i64) -> Result<(), String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.execute(
            "UPDATE folders SET last_scan_at = ?1 WHERE id = ?2",
            params![now_unix_ms(), folder_id],
        )
        .map_err(|e| format!("mark_folder_scanned failed: {e}"))?;
        Ok(())
    }

    /// Returns `path -> (comic_id, mtime, file_size)` for incremental scan checks.
    pub fn get_folder_scan_index(
        &self,
        folder_id: i64,
    ) -> Result<HashMap<String, (i64, i64, i64)>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let mut stmt = conn
            .prepare("SELECT path, id, mtime, file_size FROM comics WHERE folder_id = ?1")
            .map_err(|e| format!("get_folder_scan_index prepare failed: {e}"))?;
        let rows = stmt
            .query_map(params![folder_id], |row| {
                Ok((
                    row.get::<_, String>(0)?,
                    row.get::<_, i64>(1)?,
                    row.get::<_, i64>(2)?,
                    row.get::<_, i64>(3)?,
                ))
            })
            .map_err(|e| format!("get_folder_scan_index query failed: {e}"))?;

        let mut map = HashMap::new();
        for r in rows {
            let (p, id, mtime, size) = r.map_err(|e| format!("row error: {e}"))?;
            map.insert(p, (id, mtime, size));
        }
        Ok(map)
    }

    pub fn upsert_scanned_comic(&self, item: &ScannedComicInput) -> Result<i64, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let now = now_unix_ms();
        conn.execute(
            "INSERT INTO comics (
                folder_id, path, rel_dir, filename, format, title, series, issue_num,
                volume, year, publisher, creators, summary, page_count, file_size,
                file_hash, mtime, date_added, cover_status, comic_info_json
             ) VALUES (
                ?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8,
                ?9, ?10, ?11, ?12, ?13, ?14, ?15,
                ?16, ?17, ?18, ?19, ?20
             )
             ON CONFLICT(path) DO UPDATE SET
                folder_id = excluded.folder_id,
                rel_dir = excluded.rel_dir,
                filename = excluded.filename,
                format = excluded.format,
                title = excluded.title,
                series = excluded.series,
                issue_num = excluded.issue_num,
                volume = excluded.volume,
                year = excluded.year,
                publisher = excluded.publisher,
                creators = excluded.creators,
                summary = excluded.summary,
                page_count = CASE WHEN excluded.page_count > 0 THEN excluded.page_count ELSE comics.page_count END,
                file_size = excluded.file_size,
                file_hash = excluded.file_hash,
                mtime = excluded.mtime,
                cover_status = excluded.cover_status,
                comic_info_json = excluded.comic_info_json",
            params![
                item.folder_id,
                item.path,
                item.rel_dir,
                item.filename,
                item.format,
                item.title,
                item.series,
                item.issue_num,
                item.volume,
                item.year,
                item.publisher,
                item.creators,
                item.summary,
                item.page_count,
                item.file_size,
                item.file_hash,
                item.mtime,
                now,
                item.cover_status,
                item.comic_info_json,
            ],
        )
        .map_err(|e| format!("upsert_scanned_comic failed: {e}"))?;

        conn.query_row(
            "SELECT id FROM comics WHERE path = ?1",
            params![item.path],
            |r| r.get(0),
        )
        .map_err(|e| format!("upsert_scanned_comic id lookup failed: {e}"))
    }

    pub fn prune_missing_comics(
        &self,
        folder_id: i64,
        existing_paths: &std::collections::HashSet<String>,
    ) -> Result<usize, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let mut stmt = conn
            .prepare("SELECT id, path FROM comics WHERE folder_id = ?1")
            .map_err(|e| format!("prune prepare failed: {e}"))?;
        let rows = stmt
            .query_map(params![folder_id], |row| {
                Ok((row.get::<_, i64>(0)?, row.get::<_, String>(1)?))
            })
            .map_err(|e| format!("prune query failed: {e}"))?;

        let mut to_delete = Vec::new();
        for r in rows {
            let (id, p) = r.map_err(|e| format!("prune row error: {e}"))?;
            if !existing_paths.contains(&p) {
                to_delete.push(id);
            }
        }
        drop(stmt);

        let count = to_delete.len();
        for id in to_delete {
            conn.execute("DELETE FROM comics WHERE id = ?1", params![id])
                .map_err(|e| format!("prune delete failed: {e}"))?;
        }
        Ok(count)
    }

    pub fn update_cover_status(&self, comic_id: i64, status: &str) -> Result<(), String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.execute(
            "UPDATE comics SET cover_status = ?1 WHERE id = ?2",
            params![status, comic_id],
        )
        .map_err(|e| format!("update_cover_status failed: {e}"))?;
        Ok(())
    }

    pub fn reset_cover_statuses_pending(&self) -> Result<(), String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.execute(
            "UPDATE comics SET cover_status = 'pending' WHERE format IN ('cbz', 'zip')",
            [],
        )
        .map_err(|e| format!("reset_cover_statuses_pending failed: {e}"))?;
        Ok(())
    }

    pub fn list_pending_cover_comics(&self, limit: usize) -> Result<Vec<(i64, String, String)>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let mut stmt = conn
            .prepare(
                "SELECT id, path, format FROM comics
                 WHERE cover_status = 'pending' AND format IN ('cbz', 'zip')
                 ORDER BY id ASC LIMIT ?1",
            )
            .map_err(|e| format!("list_pending_cover_comics failed: {e}"))?;
        let rows = stmt
            .query_map(params![limit as i64], |r| {
                Ok((r.get(0)?, r.get(1)?, r.get(2)?))
            })
            .map_err(|e| format!("list_pending_cover_comics map failed: {e}"))?;

        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| format!("row error: {e}"))?);
        }
        Ok(out)
    }

    pub fn get_comic_path_and_format(&self, comic_id: i64) -> Result<Option<(String, String, String)>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.query_row(
            "SELECT path, format, title FROM comics WHERE id = ?1",
            params![comic_id],
            |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)),
        )
        .optional()
        .map_err(|e| format!("get_comic_path_and_format failed: {e}"))
    }

    pub fn get_folder_tree(&self, folder_id_opt: Option<i64>) -> Result<Vec<FolderTreeNode>, String> {
        let folders = self.list_folders()?;
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;

        let mut stmt = conn
            .prepare("SELECT folder_id, rel_dir, COUNT(*) FROM comics GROUP BY folder_id, rel_dir")
            .map_err(|e| format!("get_folder_tree prepare failed: {e}"))?;
        let rows = stmt
            .query_map([], |r| {
                Ok((r.get::<_, i64>(0)?, r.get::<_, String>(1)?, r.get::<_, i64>(2)?))
            })
            .map_err(|e| format!("get_folder_tree query failed: {e}"))?;

        let mut counts_by_folder: HashMap<i64, Vec<(String, i64)>> = HashMap::new();
        for r in rows {
            let (fid, rel_dir, cnt) = r.map_err(|e| format!("tree row error: {e}"))?;
            counts_by_folder.entry(fid).or_default().push((rel_dir, cnt));
        }

        if let Some(target_fid) = folder_id_opt {
            if let Some(folder) = folders.into_iter().find(|f| f.id == target_fid) {
                let entries = counts_by_folder.get(&folder.id).cloned().unwrap_or_default();
                let root = build_tree_for_folder(&folder, &entries, true);
                return Ok(root.children);
            }
            return Ok(Vec::new());
        }

        let mut roots = Vec::new();
        for folder in folders {
            let entries = counts_by_folder.get(&folder.id).cloned().unwrap_or_default();
            roots.push(build_tree_for_folder(&folder, &entries, false));
        }
        Ok(roots)
    }

    pub fn query_comics(&self, q: &ComicQuery) -> Result<ComicQueryResult, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;

        let mut joins = String::new();
        let mut clauses: Vec<String> = Vec::new();
        let mut bind_vals: Vec<Value> = Vec::new();

        if let Some(list_id) = q.list_id {
            joins.push_str(" INNER JOIN reading_list_items rli ON rli.comic_id = c.id ");
            clauses.push("rli.list_id = ?".to_string());
            bind_vals.push(Value::Integer(list_id));
        }

        if let Some(tag) = q.tag.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            joins.push_str(
                " INNER JOIN comic_tags ct ON ct.comic_id = c.id INNER JOIN tags t ON t.id = ct.tag_id ",
            );
            clauses.push("t.name = ? COLLATE NOCASE".to_string());
            bind_vals.push(Value::Text(tag.to_string()));
        }

        if let Some(fid) = q.folder_id {
            clauses.push("c.folder_id = ?".to_string());
            bind_vals.push(Value::Integer(fid));
        }

        if let Some(fp) = q.folder_path.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let norm = fp.replace('\\', "/");
            if let Some((fid_str, rel)) = norm.split_once("::") {
                if let Ok(fid) = fid_str.parse::<i64>() {
                    clauses.push("c.folder_id = ?".to_string());
                    bind_vals.push(Value::Integer(fid));
                    let clean_rel = rel.trim_matches('/');
                    if !clean_rel.is_empty() {
                        clauses.push("(c.rel_dir = ? OR c.rel_dir LIKE ?)".to_string());
                        bind_vals.push(Value::Text(clean_rel.to_string()));
                        bind_vals.push(Value::Text(format!("{clean_rel}/%")));
                    }
                }
            } else {
                clauses.push("(c.rel_dir = ? OR c.rel_dir LIKE ? OR c.path LIKE ?)".to_string());
                bind_vals.push(Value::Text(norm.clone()));
                bind_vals.push(Value::Text(format!("{norm}/%")));
                bind_vals.push(Value::Text(format!("{fp}%")));
            }
        }

        if let Some(sec) = q.section.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            match sec {
                "continue" => clauses.push("(c.read_status = 'reading' OR (c.current_page > 0 AND c.read_status NOT IN ('read', 'finished')))".to_string()),
                "recent" => {
                    let cutoff = now_unix_ms() - 30 * 24 * 60 * 60 * 1000;
                    clauses.push("c.date_added >= ?".to_string());
                    bind_vals.push(Value::Integer(cutoff));
                }
                "favorites" => clauses.push("c.is_favorite = 1".to_string()),
                _ => {}
            }
        }

        if let Some(pub_name) = q.publisher.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            clauses.push("c.publisher = ? COLLATE NOCASE".to_string());
            bind_vals.push(Value::Text(pub_name.to_string()));
        }

        if let Some(status) = q.status.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            if status.eq_ignore_ascii_case("finished") || status.eq_ignore_ascii_case("read") {
                clauses.push("c.read_status IN ('read', 'finished')".to_string());
            } else {
                clauses.push("c.read_status = ?".to_string());
                bind_vals.push(Value::Text(status.to_string()));
            }
        }

        if let Some(year) = q.year {
            clauses.push("c.year = ?".to_string());
            bind_vals.push(Value::Integer(year));
        }

        if let Some(series) = q.series.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            clauses.push("c.series = ? COLLATE NOCASE".to_string());
            bind_vals.push(Value::Text(series.to_string()));
        }

        if let Some(search) = q.search.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let pat = format!("%{search}%");
            clauses.push(
                "(c.title LIKE ? OR c.series LIKE ? OR c.creators LIKE ? OR c.publisher LIKE ? OR c.filename LIKE ?)"
                    .to_string(),
            );
            for _ in 0..5 {
                bind_vals.push(Value::Text(pat.clone()));
            }
        }

        let where_sql = if clauses.is_empty() {
            String::new()
        } else {
            format!(" WHERE {} ", clauses.join(" AND "))
        };

        let count_sql = format!("SELECT COUNT(DISTINCT c.id) FROM comics c {joins} {where_sql}");
        let total: i64 = conn
            .query_row(&count_sql, params_from_iter(bind_vals.iter()), |r| r.get(0))
            .map_err(|e| format!("query_comics count failed: {e}"))?;

        let dir = if q.sort_dir.as_deref().map(|d| d.eq_ignore_ascii_case("desc")).unwrap_or(false) {
            "DESC"
        } else {
            "ASC"
        };

        let order_expr = if q.list_id.is_some() && q.sort_by.is_none() {
            "rli.position ASC, c.id ASC".to_string()
        } else {
            match q.sort_by.as_deref().unwrap_or("title") {
                "series" => format!("c.series COLLATE NOCASE {dir}, CAST(c.issue_num AS REAL) ASC, c.title COLLATE NOCASE ASC"),
                "issue_num" => format!("CAST(c.issue_num AS REAL) {dir}, c.issue_num COLLATE NOCASE {dir}"),
                "publisher" => format!("c.publisher COLLATE NOCASE {dir}, c.title COLLATE NOCASE ASC"),
                "year" => format!("COALESCE(c.year, 0) {dir}, c.title COLLATE NOCASE ASC"),
                "page_count" => format!("c.page_count {dir}, c.title COLLATE NOCASE ASC"),
                "progress" => format!("(CASE WHEN c.page_count > 0 THEN CAST(c.current_page AS REAL) / c.page_count ELSE 0 END) {dir}"),
                "date_added" => format!("c.date_added {dir}, c.id {dir}"),
                "last_opened_at" => format!("COALESCE(c.last_opened_at, 0) {dir}, c.date_added DESC"),
                _ => format!("c.title COLLATE NOCASE {dir}, c.id ASC"),
            }
        };

        let limit = q.limit.unwrap_or(500).clamp(1, 20000);
        let offset = q.offset.unwrap_or(0).max(0);

        let select_sql = format!(
            "SELECT DISTINCT c.id, c.folder_id, c.path, c.rel_dir, c.filename, c.format,
                    c.title, c.series, c.issue_num, c.volume, c.year, c.publisher,
                    c.creators, c.summary, c.page_count, c.current_page, c.saved_zoom,
                    c.read_status, c.is_favorite, c.file_size, c.file_hash, c.mtime,
                    c.date_added, c.last_opened_at, c.cover_status, c.comic_info_json
             FROM comics c
             {joins}
             {where_sql}
             ORDER BY {order_expr}
             LIMIT ? OFFSET ?"
        );

        let mut query_vals = bind_vals;
        query_vals.push(Value::Integer(limit));
        query_vals.push(Value::Integer(offset));

        let mut stmt = conn
            .prepare(&select_sql)
            .map_err(|e| format!("query_comics select prepare failed: {e}"))?;
        let rows = stmt
            .query_map(params_from_iter(query_vals.iter()), map_comic_row)
            .map_err(|e| format!("query_comics select map failed: {e}"))?;

        let mut items = Vec::new();
        for r in rows {
            items.push(r.map_err(|e| format!("query_comics row failed: {e}"))?);
        }
        drop(stmt);

        attach_tags_to_comics(&conn, &mut items)?;
        Ok(ComicQueryResult { items, total })
    }

    pub fn get_series_groups(
        &self,
        search: Option<&str>,
        folder_id: Option<i64>,
        status: Option<&str>,
        publisher: Option<&str>,
    ) -> Result<Vec<SeriesGroup>, String> {
        let res = self.query_comics(&ComicQuery {
            search: search.map(str::to_string),
            folder_id,
            status: status.map(str::to_string),
            publisher: publisher.map(str::to_string),
            sort_by: Some("series".to_string()),
            sort_dir: Some("asc".to_string()),
            limit: Some(20000),
            offset: Some(0),
            ..Default::default()
        })?;

        let mut groups: BTreeMap<String, Vec<ComicRecord>> = BTreeMap::new();
        for comic in res.items {
            let key = if comic.series.trim().is_empty() {
                comic.title.clone()
            } else {
                comic.series.clone()
            };
            groups.entry(key).or_default().push(comic);
        }

        let mut out = Vec::with_capacity(groups.len());
        for (series, comics) in groups {
            let total_count = comics.len() as i64;
            let read_count = comics
                .iter()
                .filter(|c| c.read_status == "read" || c.read_status == "finished")
                .count() as i64;
            let unread_count = total_count - read_count;
            let cover_comic_id = comics.first().map(|c| c.id).unwrap_or(0);
            let next_unread_comic_id = comics
                .iter()
                .find(|c| c.read_status != "read" && c.read_status != "finished")
                .map(|c| c.id);

            let mut publishers = Vec::new();
            let mut years = Vec::new();
            for c in &comics {
                if !c.publisher.is_empty() && !publishers.contains(&c.publisher) {
                    publishers.push(c.publisher.clone());
                }
                if let Some(y) = c.year {
                    if !years.contains(&y) {
                        years.push(y);
                    }
                }
            }
            years.sort_unstable();

            out.push(SeriesGroup {
                series,
                total_count,
                unread_count,
                read_count,
                cover_comic_id,
                next_unread_comic_id,
                publishers,
                years,
            });
        }
        Ok(out)
    }

    pub fn update_comics(&self, comic_ids: &[i64], patch: &ComicPatch) -> Result<usize, String> {
        if comic_ids.is_empty() {
            return Ok(0);
        }
        let mut conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let tx = conn
            .transaction()
            .map_err(|e| format!("update_comics transaction failed: {e}"))?;

        let mut updated = 0usize;
        for &cid in comic_ids {
            let mut sets: Vec<&str> = Vec::new();
            let mut vals: Vec<Value> = Vec::new();

            if let Some(v) = &patch.title {
                sets.push("title = ?");
                vals.push(Value::Text(v.clone()));
            }
            if let Some(v) = &patch.series {
                sets.push("series = ?");
                vals.push(Value::Text(v.clone()));
            }
            if let Some(v) = &patch.issue_num {
                sets.push("issue_num = ?");
                vals.push(Value::Text(v.clone()));
            }
            if let Some(v) = &patch.volume {
                sets.push("volume = ?");
                vals.push(Value::Text(v.clone()));
            }
            if let Some(v) = patch.year {
                sets.push("year = ?");
                vals.push(Value::Integer(v));
            }
            if let Some(v) = &patch.publisher {
                sets.push("publisher = ?");
                vals.push(Value::Text(v.clone()));
            }
            if let Some(v) = &patch.creators {
                sets.push("creators = ?");
                vals.push(Value::Text(v.clone()));
            }
            if let Some(v) = &patch.summary {
                sets.push("summary = ?");
                vals.push(Value::Text(v.clone()));
            }
            if let Some(v) = &patch.read_status {
                sets.push("read_status = ?");
                vals.push(Value::Text(v.clone()));
            }
            if let Some(v) = patch.current_page {
                sets.push("current_page = ?");
                vals.push(Value::Integer(v));
            }
            if let Some(v) = patch.page_count {
                sets.push("page_count = ?");
                vals.push(Value::Integer(v));
            }
            if let Some(v) = patch.saved_zoom {
                sets.push("saved_zoom = ?");
                vals.push(Value::Real(v));
            }
            if let Some(v) = patch.is_favorite {
                sets.push("is_favorite = ?");
                vals.push(Value::Integer(if v { 1 } else { 0 }));
            }
            if let Some(v) = patch.last_opened_at {
                sets.push("last_opened_at = ?");
                vals.push(Value::Integer(v));
            }

            if !sets.is_empty() {
                let sql = format!("UPDATE comics SET {} WHERE id = ?", sets.join(", "));
                vals.push(Value::Integer(cid));
                let changed = tx
                    .execute(&sql, params_from_iter(vals.iter()))
                    .map_err(|e| format!("update_comics failed: {e}"))?;
                updated += changed;
            }

            if let Some(tags) = &patch.tags {
                tx.execute("DELETE FROM comic_tags WHERE comic_id = ?1", params![cid])
                    .map_err(|e| format!("clear tags failed: {e}"))?;
                for raw_tag in tags {
                    let tag = raw_tag.trim();
                    if tag.is_empty() {
                        continue;
                    }
                    tx.execute(
                        "INSERT INTO tags (name) VALUES (?1) ON CONFLICT(name) DO NOTHING",
                        params![tag],
                    )
                    .map_err(|e| format!("insert tag failed: {e}"))?;
                    let tag_id: i64 = tx
                        .query_row(
                            "SELECT id FROM tags WHERE name = ?1 COLLATE NOCASE",
                            params![tag],
                            |r| r.get(0),
                        )
                        .map_err(|e| format!("lookup tag failed: {e}"))?;
                    tx.execute(
                        "INSERT OR IGNORE INTO comic_tags (comic_id, tag_id) VALUES (?1, ?2)",
                        params![cid, tag_id],
                    )
                    .map_err(|e| format!("link tag failed: {e}"))?;
                }
                if sets.is_empty() {
                    updated += 1;
                }
            }
        }

        tx.commit().map_err(|e| format!("commit failed: {e}"))?;
        Ok(updated)
    }

    pub fn remove_comics(&self, comic_ids: &[i64]) -> Result<usize, String> {
        if comic_ids.is_empty() {
            return Ok(0);
        }
        let mut conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let tx = conn
            .transaction()
            .map_err(|e| format!("remove_comics tx failed: {e}"))?;
        let mut removed = 0;
        for &cid in comic_ids {
            removed += tx
                .execute("DELETE FROM comics WHERE id = ?1", params![cid])
                .map_err(|e| format!("remove_comics delete failed: {e}"))?;
        }
        tx.commit().map_err(|e| format!("remove_comics commit failed: {e}"))?;
        Ok(removed)
    }

    pub fn find_duplicates(&self, mode: Option<&str>) -> Result<Vec<DuplicateGroup>, String> {
        let all = self.query_comics(&ComicQuery {
            sort_by: Some("date_added".to_string()),
            sort_dir: Some("asc".to_string()),
            limit: Some(20000),
            offset: Some(0),
            ..Default::default()
        })?;

        let check_mode = mode.unwrap_or("all");
        let mut groups = Vec::new();

        if check_mode == "hash" || check_mode == "all" {
            let mut by_hash: BTreeMap<String, Vec<ComicRecord>> = BTreeMap::new();
            for c in &all.items {
                if !c.file_hash.is_empty() {
                    by_hash.entry(c.file_hash.clone()).or_default().push(c.clone());
                }
            }
            for (hash, items) in by_hash {
                if items.len() > 1 {
                    groups.push(DuplicateGroup {
                        group_key: format!("hash:{hash}"),
                        reason: "Identical file fingerprint (SHA-256)".to_string(),
                        items,
                    });
                }
            }
        }

        if check_mode == "series_issue" || check_mode == "all" {
            let mut by_si: BTreeMap<String, Vec<ComicRecord>> = BTreeMap::new();
            for c in &all.items {
                let s = c.series.trim().to_ascii_lowercase();
                let n = c.issue_num.trim().to_ascii_lowercase();
                if !s.is_empty() && !n.is_empty() {
                    by_si
                        .entry(format!("{s}::{n}"))
                        .or_default()
                        .push(c.clone());
                }
            }
            for (key, items) in by_si {
                if items.len() > 1 {
                    groups.push(DuplicateGroup {
                        group_key: format!("series_issue:{key}"),
                        reason: "Matching Series + Issue Number".to_string(),
                        items,
                    });
                }
            }
        }

        Ok(groups)
    }

    pub fn get_lists(&self) -> Result<Vec<ReadingListRecord>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let mut stmt = conn
            .prepare(
                "SELECT rl.id, rl.name, rl.description, rl.created_at,
                        (SELECT COUNT(*) FROM reading_list_items rli WHERE rli.list_id = rl.id)
                 FROM reading_lists rl
                 ORDER BY rl.created_at ASC",
            )
            .map_err(|e| format!("get_lists prepare failed: {e}"))?;
        let rows = stmt
            .query_map([], |r| {
                Ok(ReadingListRecord {
                    id: r.get(0)?,
                    name: r.get(1)?,
                    description: r.get(2)?,
                    created_at: r.get(3)?,
                    item_count: r.get(4)?,
                })
            })
            .map_err(|e| format!("get_lists map failed: {e}"))?;
        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| format!("row error: {e}"))?);
        }
        Ok(out)
    }

    pub fn create_list(&self, name: &str, description: Option<&str>) -> Result<ReadingListRecord, String> {
        let clean = name.trim();
        if clean.is_empty() {
            return Err("Reading list name cannot be empty".to_string());
        }
        let desc = description.unwrap_or("").trim();
        let now = now_unix_ms();
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.execute(
            "INSERT INTO reading_lists (name, description, created_at) VALUES (?1, ?2, ?3)",
            params![clean, desc, now],
        )
        .map_err(|e| format!("create_list failed: {e}"))?;
        let id = conn.last_insert_rowid();
        Ok(ReadingListRecord {
            id,
            name: clean.to_string(),
            description: desc.to_string(),
            created_at: now,
            item_count: 0,
        })
    }

    pub fn delete_list(&self, list_id: i64) -> Result<(), String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.execute("DELETE FROM reading_lists WHERE id = ?1", params![list_id])
            .map_err(|e| format!("delete_list failed: {e}"))?;
        Ok(())
    }

    pub fn add_to_list(&self, list_id: i64, comic_ids: &[i64]) -> Result<(), String> {
        let mut conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let tx = conn.transaction().map_err(|e| format!("tx failed: {e}"))?;
        let mut max_pos: i64 = tx
            .query_row(
                "SELECT COALESCE(MAX(position), -1) FROM reading_list_items WHERE list_id = ?1",
                params![list_id],
                |r| r.get(0),
            )
            .unwrap_or(-1);

        for &cid in comic_ids {
            max_pos += 1;
            tx.execute(
                "INSERT OR IGNORE INTO reading_list_items (list_id, comic_id, position) VALUES (?1, ?2, ?3)",
                params![list_id, cid, max_pos],
            )
            .map_err(|e| format!("add_to_list failed: {e}"))?;
        }
        tx.commit().map_err(|e| format!("commit failed: {e}"))?;
        Ok(())
    }

    pub fn remove_from_list(&self, list_id: i64, comic_ids: &[i64]) -> Result<(), String> {
        let mut conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let tx = conn.transaction().map_err(|e| format!("tx failed: {e}"))?;
        for &cid in comic_ids {
            tx.execute(
                "DELETE FROM reading_list_items WHERE list_id = ?1 AND comic_id = ?2",
                params![list_id, cid],
            )
            .map_err(|e| format!("remove_from_list failed: {e}"))?;
        }
        tx.commit().map_err(|e| format!("commit failed: {e}"))?;
        Ok(())
    }

    pub fn reorder_list(&self, list_id: i64, comic_ids: &[i64]) -> Result<(), String> {
        let mut conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let tx = conn.transaction().map_err(|e| format!("tx failed: {e}"))?;
        for (idx, &cid) in comic_ids.iter().enumerate() {
            tx.execute(
                "UPDATE reading_list_items SET position = ?1 WHERE list_id = ?2 AND comic_id = ?3",
                params![idx as i64, list_id, cid],
            )
            .map_err(|e| format!("reorder_list failed: {e}"))?;
        }
        tx.commit().map_err(|e| format!("commit failed: {e}"))?;
        Ok(())
    }

    pub fn tags_list(&self) -> Result<Vec<TagCount>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let mut stmt = conn
            .prepare(
                "SELECT t.name, COUNT(ct.comic_id) AS cnt
                 FROM tags t
                 INNER JOIN comic_tags ct ON ct.tag_id = t.id
                 GROUP BY t.id
                 ORDER BY cnt DESC, t.name COLLATE NOCASE ASC",
            )
            .map_err(|e| format!("tags_list prepare failed: {e}"))?;
        let rows = stmt
            .query_map([], |r| {
                Ok(TagCount {
                    name: r.get(0)?,
                    count: r.get(1)?,
                })
            })
            .map_err(|e| format!("tags_list map failed: {e}"))?;
        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| format!("row error: {e}"))?);
        }
        Ok(out)
    }

    pub fn list_smart_filters(&self) -> Result<Vec<SmartFilterRecord>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let mut stmt = conn
            .prepare(
                "SELECT id, name, query_json, created_at FROM smart_filters ORDER BY created_at ASC",
            )
            .map_err(|e| format!("list_smart_filters prepare failed: {e}"))?;
        let rows = stmt
            .query_map([], |r| {
                Ok(SmartFilterRecord {
                    id: r.get(0)?,
                    name: r.get(1)?,
                    query_json: r.get(2)?,
                    created_at: r.get(3)?,
                })
            })
            .map_err(|e| format!("list_smart_filters map failed: {e}"))?;
        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| format!("row error: {e}"))?);
        }
        Ok(out)
    }

    pub fn save_smart_filter(
        &self,
        id: Option<i64>,
        name: &str,
        query_json: &str,
    ) -> Result<SmartFilterRecord, String> {
        let clean = name.trim();
        if clean.is_empty() {
            return Err("Smart filter name cannot be empty".to_string());
        }
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let now = now_unix_ms();
        let fid = if let Some(existing_id) = id {
            conn.execute(
                "UPDATE smart_filters SET name = ?1, query_json = ?2 WHERE id = ?3",
                params![clean, query_json, existing_id],
            )
            .map_err(|e| format!("update smart_filter failed: {e}"))?;
            existing_id
        } else {
            conn.execute(
                "INSERT INTO smart_filters (name, query_json, created_at) VALUES (?1, ?2, ?3)",
                params![clean, query_json, now],
            )
            .map_err(|e| format!("insert smart_filter failed: {e}"))?;
            conn.last_insert_rowid()
        };
        conn.query_row(
            "SELECT id, name, query_json, created_at FROM smart_filters WHERE id = ?1",
            params![fid],
            |r| {
                Ok(SmartFilterRecord {
                    id: r.get(0)?,
                    name: r.get(1)?,
                    query_json: r.get(2)?,
                    created_at: r.get(3)?,
                })
            },
        )
        .map_err(|e| format!("fetch smart_filter failed: {e}"))
    }

    pub fn delete_smart_filter(&self, filter_id: i64) -> Result<(), String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.execute("DELETE FROM smart_filters WHERE id = ?1", params![filter_id])
            .map_err(|e| format!("delete_smart_filter failed: {e}"))?;
        Ok(())
    }

    pub fn get_comic_by_id(&self, comic_id: i64) -> Result<Option<ComicRecord>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let mut comic = conn
            .query_row(
                "SELECT c.id, c.folder_id, c.path, c.rel_dir, c.filename, c.format,
                        c.title, c.series, c.issue_num, c.volume, c.year, c.publisher,
                        c.creators, c.summary, c.page_count, c.current_page, c.saved_zoom,
                        c.read_status, c.is_favorite, c.file_size, c.file_hash, c.mtime,
                        c.date_added, c.last_opened_at, c.cover_status, c.comic_info_json
                 FROM comics c WHERE c.id = ?1",
                params![comic_id],
                map_comic_row,
            )
            .optional()
            .map_err(|e| format!("get_comic_by_id failed: {e}"))?;

        if let Some(ref mut c) = comic {
            let mut slice = std::slice::from_mut(c);
            attach_tags_to_comics(&conn, &mut slice)?;
        }
        Ok(comic)
    }

    pub fn get_comic_by_path(&self, path: &str) -> Result<Option<ComicRecord>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let mut comic = conn
            .query_row(
                "SELECT c.id, c.folder_id, c.path, c.rel_dir, c.filename, c.format,
                        c.title, c.series, c.issue_num, c.volume, c.year, c.publisher,
                        c.creators, c.summary, c.page_count, c.current_page, c.saved_zoom,
                        c.read_status, c.is_favorite, c.file_size, c.file_hash, c.mtime,
                        c.date_added, c.last_opened_at, c.cover_status, c.comic_info_json
                 FROM comics c WHERE c.path = ?1 COLLATE NOCASE",
                params![path],
                map_comic_row,
            )
            .optional()
            .map_err(|e| format!("get_comic_by_path failed: {e}"))?;

        if let Some(ref mut c) = comic {
            let mut slice = std::slice::from_mut(c);
            attach_tags_to_comics(&conn, &mut slice)?;
        }
        Ok(comic)
    }

    pub fn update_comic_progress(
        &self,
        comic_id: i64,
        current_page: i64,
        page_count: Option<i64>,
        saved_zoom: Option<f64>,
        read_status: Option<&str>,
    ) -> Result<(), String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let now = now_unix_ms();

        let existing_status: String = conn
            .query_row(
                "SELECT read_status FROM comics WHERE id = ?1",
                params![comic_id],
                |r| r.get(0),
            )
            .optional()
            .map_err(|e| format!("update_comic_progress lookup failed: {e}"))?
            .ok_or_else(|| "Comic not found".to_string())?;

        let next_status = if let Some(s) = read_status.map(str::trim).filter(|s| !s.is_empty()) {
            s.to_string()
        } else if let Some(pc) = page_count {
            if pc > 0 && current_page >= pc - 1 {
                "finished".to_string()
            } else if current_page > 0 && existing_status == "unread" {
                "reading".to_string()
            } else {
                existing_status
            }
        } else if current_page > 0 && existing_status == "unread" {
            "reading".to_string()
        } else {
            existing_status
        };

        conn.execute(
            "UPDATE comics
             SET current_page = ?1,
                 page_count = CASE WHEN ?2 IS NOT NULL AND ?2 > 0 THEN ?2 ELSE page_count END,
                 saved_zoom = COALESCE(?3, saved_zoom),
                 read_status = ?4,
                 last_opened_at = ?5
             WHERE id = ?6",
            params![current_page.max(0), page_count, saved_zoom, next_status, now, comic_id],
        )
        .map_err(|e| format!("update_comic_progress update failed: {e}"))?;
        Ok(())
    }

    pub fn get_series_prefs(&self, series_key: &str) -> Result<Option<SeriesPrefs>, String> {
        let key = series_key.trim();
        if key.is_empty() {
            return Ok(None);
        }
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.query_row(
            "SELECT series_key, mode, fit, bg, updated_at FROM series_prefs WHERE series_key = ?1",
            params![key],
            |r| {
                Ok(SeriesPrefs {
                    series_key: r.get(0)?,
                    mode: r.get(1)?,
                    fit: r.get(2)?,
                    bg: r.get(3)?,
                    updated_at: r.get(4)?,
                })
            },
        )
        .optional()
        .map_err(|e| format!("get_series_prefs failed: {e}"))
    }

    pub fn set_series_prefs(
        &self,
        series_key: &str,
        mode: &str,
        fit: &str,
        bg: &str,
    ) -> Result<SeriesPrefs, String> {
        let key = series_key.trim();
        if key.is_empty() {
            return Err("series_key cannot be empty".to_string());
        }
        let now = now_unix_ms();
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        conn.execute(
            "INSERT INTO series_prefs (series_key, mode, fit, bg, updated_at)
             VALUES (?1, ?2, ?3, ?4, ?5)
             ON CONFLICT(series_key) DO UPDATE SET
               mode = excluded.mode,
               fit = excluded.fit,
               bg = excluded.bg,
               updated_at = excluded.updated_at",
            params![key, mode.trim(), fit.trim(), bg.trim(), now],
        )
        .map_err(|e| format!("set_series_prefs failed: {e}"))?;

        Ok(SeriesPrefs {
            series_key: key.to_string(),
            mode: mode.trim().to_string(),
            fit: fit.trim().to_string(),
            bg: bg.trim().to_string(),
            updated_at: now,
        })
    }

    pub fn list_bookmarks(&self, comic_id: i64) -> Result<Vec<BookmarkRecord>, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let mut stmt = conn
            .prepare(
                "SELECT id, comic_id, page, label, created_at
                 FROM bookmarks
                 WHERE comic_id = ?1
                 ORDER BY page ASC, id ASC",
            )
            .map_err(|e| format!("list_bookmarks prepare failed: {e}"))?;
        let rows = stmt
            .query_map(params![comic_id], |r| {
                Ok(BookmarkRecord {
                    id: r.get(0)?,
                    comic_id: r.get(1)?,
                    page: r.get(2)?,
                    label: r.get(3)?,
                    created_at: r.get(4)?,
                })
            })
            .map_err(|e| format!("list_bookmarks map failed: {e}"))?;
        let mut out = Vec::new();
        for r in rows {
            out.push(r.map_err(|e| format!("bookmark row error: {e}"))?);
        }
        Ok(out)
    }

    pub fn toggle_bookmark(
        &self,
        comic_id: i64,
        page: i64,
        label: Option<&str>,
    ) -> Result<Vec<BookmarkRecord>, String> {
        {
            let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
            let existing: Option<i64> = conn
                .query_row(
                    "SELECT id FROM bookmarks WHERE comic_id = ?1 AND page = ?2",
                    params![comic_id, page],
                    |r| r.get(0),
                )
                .optional()
                .map_err(|e| format!("toggle_bookmark lookup failed: {e}"))?;

            if let Some(bm_id) = existing {
                conn.execute("DELETE FROM bookmarks WHERE id = ?1", params![bm_id])
                    .map_err(|e| format!("toggle_bookmark delete failed: {e}"))?;
            } else {
                let lbl = label
                    .map(str::trim)
                    .filter(|s| !s.is_empty())
                    .map(str::to_string)
                    .unwrap_or_else(|| format!("Page {}", page + 1));
                conn.execute(
                    "INSERT INTO bookmarks (comic_id, page, label, created_at) VALUES (?1, ?2, ?3, ?4)",
                    params![comic_id, page, lbl, now_unix_ms()],
                )
                .map_err(|e| format!("toggle_bookmark insert failed: {e}"))?;
            }
        }
        self.list_bookmarks(comic_id)
    }

    pub fn get_adjacent_issues(&self, comic_id: i64) -> Result<AdjacentIssues, String> {
        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;
        let series: Option<String> = conn
            .query_row(
                "SELECT series FROM comics WHERE id = ?1",
                params![comic_id],
                |r| r.get(0),
            )
            .optional()
            .map_err(|e| format!("get_adjacent_issues lookup failed: {e}"))?;

        let Some(series_name) = series.map(|s| s.trim().to_string()).filter(|s| !s.is_empty()) else {
            return Ok(AdjacentIssues::default());
        };

        let mut stmt = conn
            .prepare(
                "SELECT id, title, series, issue_num, path, filename
                 FROM comics
                 WHERE series = ?1 COLLATE NOCASE",
            )
            .map_err(|e| format!("get_adjacent_issues prepare failed: {e}"))?;
        let rows = stmt
            .query_map(params![series_name], |r| {
                Ok((
                    AdjacentIssue {
                        id: r.get(0)?,
                        title: r.get(1)?,
                        series: r.get(2)?,
                        issue_num: r.get(3)?,
                        path: r.get(4)?,
                    },
                    r.get::<_, String>(5)?,
                ))
            })
            .map_err(|e| format!("get_adjacent_issues map failed: {e}"))?;

        let mut items = Vec::new();
        for r in rows {
            items.push(r.map_err(|e| format!("adjacent row error: {e}"))?);
        }

        items.sort_by(|a, b| {
            let na = a.0.issue_num.trim().parse::<f64>().ok();
            let nb = b.0.issue_num.trim().parse::<f64>().ok();
            match (na, nb) {
                (Some(fa), Some(fb)) => fa
                    .partial_cmp(&fb)
                    .unwrap_or(std::cmp::Ordering::Equal)
                    .then_with(|| crate::metadata::natural_cmp(&a.1, &b.1)),
                (Some(_), None) => std::cmp::Ordering::Less,
                (None, Some(_)) => std::cmp::Ordering::Greater,
                (None, None) => crate::metadata::natural_cmp(&a.0.issue_num, &b.0.issue_num)
                    .then_with(|| crate::metadata::natural_cmp(&a.1, &b.1)),
            }
        });

        let Some(pos) = items.iter().position(|(item, _)| item.id == comic_id) else {
            return Ok(AdjacentIssues::default());
        };

        let prev_comic = if pos > 0 {
            Some(items[pos - 1].0.clone())
        } else {
            None
        };
        let next_comic = if pos + 1 < items.len() {
            Some(items[pos + 1].0.clone())
        } else {
            None
        };

        Ok(AdjacentIssues {
            prev_comic,
            next_comic,
        })
    }

    pub fn sync_export_library_state(&self) -> Result<SyncLibraryExport, String> {
        let all = self.query_comics(&ComicQuery {
            sort_by: Some("id".to_string()),
            sort_dir: Some("asc".to_string()),
            limit: Some(50000),
            offset: Some(0),
            ..Default::default()
        })?;

        let conn = self.conn.lock().map_err(|_| "DB lock poisoned".to_string())?;

        // Load all bookmarks grouped by comic_id
        let mut bm_map: HashMap<i64, Vec<i64>> = HashMap::new();
        {
            let mut stmt = conn
                .prepare("SELECT comic_id, page FROM bookmarks ORDER BY page ASC")
                .map_err(|e| format!("sync export bookmarks failed: {e}"))?;
            let rows = stmt
                .query_map([], |r| Ok((r.get::<_, i64>(0)?, r.get::<_, i64>(1)?)))
                .map_err(|e| format!("sync export bookmarks map failed: {e}"))?;
            for r in rows {
                let (cid, page) = r.map_err(|e| format!("bm row error: {e}"))?;
                bm_map.entry(cid).or_default().push(page);
            }
        }

        // Load all series_prefs
        let mut series_prefs = Vec::new();
        {
            let mut stmt = conn
                .prepare("SELECT series_key, mode, fit, bg, updated_at FROM series_prefs ORDER BY series_key ASC")
                .map_err(|e| format!("sync export series_prefs failed: {e}"))?;
            let rows = stmt
                .query_map([], |r| {
                    Ok(SeriesPrefs {
                        series_key: r.get(0)?,
                        mode: r.get(1)?,
                        fit: r.get(2)?,
                        bg: r.get(3)?,
                        updated_at: r.get(4)?,
                    })
                })
                .map_err(|e| format!("sync export series_prefs map failed: {e}"))?;
            for r in rows {
                series_prefs.push(r.map_err(|e| format!("sp row error: {e}"))?);
            }
        }

        let mut key_by_id: HashMap<i64, String> = HashMap::with_capacity(all.items.len());
        let mut comic_progress = Vec::new();
        let mut favorites = Vec::new();
        let mut tags_map: HashMap<String, Vec<String>> = HashMap::new();

        for c in all.items {
            let key = format!("{}::{}", c.filename, c.file_size);
            key_by_id.insert(c.id, key.clone());
            let bookmarks = bm_map.remove(&c.id).unwrap_or_default();

            if c.is_favorite {
                favorites.push(key.clone());
            }
            if !c.tags.is_empty() {
                tags_map.insert(key.clone(), c.tags.clone());
            }

            let has_state = c.current_page > 0
                || c.read_status != "unread"
                || c.is_favorite
                || !c.tags.is_empty()
                || !bookmarks.is_empty()
                || c.last_opened_at.is_some();

            if has_state {
                comic_progress.push(SyncComicProgress {
                    key,
                    filename: c.filename,
                    file_size: c.file_size,
                    title: c.title,
                    series: c.series,
                    issue_num: c.issue_num,
                    current_page: c.current_page,
                    page_count: c.page_count,
                    saved_zoom: c.saved_zoom,
                    read_status: c.read_status,
                    is_favorite: c.is_favorite,
                    tags: c.tags,
                    bookmarks,
                    last_opened_at: c.last_opened_at,
                });
            }
        }

        // Load custom lists with comic keys
        let mut custom_lists = Vec::new();
        {
            let mut stmt = conn
                .prepare("SELECT id, name, description FROM reading_lists ORDER BY created_at ASC")
                .map_err(|e| format!("sync export lists failed: {e}"))?;
            let lists_raw: Vec<(i64, String, String)> = stmt
                .query_map([], |r| Ok((r.get(0)?, r.get(1)?, r.get(2)?)))
                .map_err(|e| format!("sync export lists map failed: {e}"))?
                .filter_map(Result::ok)
                .collect();

            for (lid, name, description) in lists_raw {
                let mut istmt = conn
                    .prepare(
                        "SELECT comic_id FROM reading_list_items WHERE list_id = ?1 ORDER BY position ASC",
                    )
                    .map_err(|e| format!("sync export list items failed: {e}"))?;
                let items: Vec<String> = istmt
                    .query_map(params![lid], |r| r.get::<_, i64>(0))
                    .map_err(|e| format!("sync export list items map failed: {e}"))?
                    .filter_map(Result::ok)
                    .filter_map(|cid| key_by_id.get(&cid).cloned())
                    .collect();
                custom_lists.push(SyncCustomList {
                    name,
                    description,
                    items,
                });
            }
        }

        Ok(SyncLibraryExport {
            comic_progress,
            favorites,
            tags: tags_map,
            custom_lists,
            series_prefs,
        })
    }

    pub fn sync_import_library_state(
        &self,
        payload: &serde_json::Value,
    ) -> Result<SyncImportResult, String> {
        let all = self.query_comics(&ComicQuery {
            sort_by: Some("id".to_string()),
            sort_dir: Some("asc".to_string()),
            limit: Some(50000),
            offset: Some(0),
            ..Default::default()
        })?;

        let mut by_key: HashMap<String, i64> = HashMap::new();
        let mut by_filename: HashMap<String, i64> = HashMap::new();
        let mut by_series_issue: HashMap<String, i64> = HashMap::new();
        let mut existing_by_id: HashMap<i64, ComicRecord> = HashMap::new();

        for c in all.items {
            let key = format!("{}::{}", c.filename.to_ascii_lowercase(), c.file_size);
            by_key.entry(key).or_insert(c.id);
            by_filename
                .entry(c.filename.to_ascii_lowercase())
                .or_insert(c.id);
            let s = c.series.trim().to_ascii_lowercase();
            let n = c.issue_num.trim().to_ascii_lowercase();
            if !s.is_empty() && !n.is_empty() {
                by_series_issue.entry(format!("{s}::{n}")).or_insert(c.id);
            }
            existing_by_id.insert(c.id, c);
        }

        let resolve_comic = |key: Option<&str>,
                             filename: Option<&str>,
                             series: Option<&str>,
                             issue_num: Option<&str>|
         -> Option<i64> {
            if let Some(k) = key.map(str::trim).filter(|s| !s.is_empty()) {
                if let Some(&id) = by_key.get(&k.to_ascii_lowercase()) {
                    return Some(id);
                }
                if let Some((fname, _)) = k.split_once("::") {
                    if let Some(&id) = by_filename.get(&fname.to_ascii_lowercase()) {
                        return Some(id);
                    }
                }
                if let Some(&id) = by_filename.get(&k.to_ascii_lowercase()) {
                    return Some(id);
                }
            }
            if let Some(f) = filename.map(str::trim).filter(|s| !s.is_empty()) {
                if let Some(&id) = by_filename.get(&f.to_ascii_lowercase()) {
                    return Some(id);
                }
            }
            if let (Some(s), Some(n)) = (
                series.map(str::trim).filter(|s| !s.is_empty()),
                issue_num.map(str::trim).filter(|s| !s.is_empty()),
            ) {
                if let Some(&id) =
                    by_series_issue.get(&format!("{}::{}", s.to_ascii_lowercase(), n.to_ascii_lowercase()))
                {
                    return Some(id);
                }
            }
            None
        };

        let mut updated_ids: std::collections::HashSet<i64> = std::collections::HashSet::new();

        // 1. Merge comicProgress / comic_progress (array OR map)
        let progress_val = payload
            .get("comicProgress")
            .or_else(|| payload.get("comic_progress"));

        let mut progress_entries: Vec<(Option<String>, serde_json::Value)> = Vec::new();
        if let Some(arr) = progress_val.and_then(|v| v.as_array()) {
            for item in arr {
                let k = item
                    .get("key")
                    .or_else(|| item.get("id"))
                    .and_then(|v| v.as_str())
                    .map(str::to_string);
                progress_entries.push((k, item.clone()));
            }
        } else if let Some(obj) = progress_val.and_then(|v| v.as_object()) {
            for (k, item) in obj {
                progress_entries.push((Some(k.clone()), item.clone()));
            }
        }

        for (entry_key, item) in progress_entries {
            let fname = item.get("filename").and_then(|v| v.as_str());
            let series = item.get("series").and_then(|v| v.as_str());
            let issue_num = item.get("issue_num").or_else(|| item.get("issueNum")).and_then(|v| v.as_str());
            let Some(cid) = resolve_comic(entry_key.as_deref(), fname, series, issue_num) else {
                continue;
            };
            let Some(cur_rec) = existing_by_id.get(&cid) else {
                continue;
            };

            let imp_page = item
                .get("current_page")
                .or_else(|| item.get("currentPage"))
                .or_else(|| item.get("page"))
                .and_then(|v| v.as_i64())
                .unwrap_or(0);
            let imp_total = item
                .get("page_count")
                .or_else(|| item.get("totalPages"))
                .and_then(|v| v.as_i64())
                .filter(|&n| n > 0);
            let imp_zoom = item
                .get("saved_zoom")
                .or_else(|| item.get("savedZoom"))
                .or_else(|| item.get("zoom"))
                .and_then(|v| v.as_f64());
            let imp_status = item
                .get("read_status")
                .or_else(|| item.get("readStatus"))
                .and_then(|v| v.as_str());
            let imp_fav = item
                .get("is_favorite")
                .or_else(|| item.get("isFavorite"))
                .and_then(|v| v.as_bool())
                .unwrap_or(false);

            let merged_status = match (cur_rec.read_status.as_str(), imp_status) {
                ("read" | "finished", _) => Some(cur_rec.read_status.clone()),
                (_, Some("read" | "finished")) => Some("finished".to_string()),
                ("reading", _) => Some("reading".to_string()),
                (_, Some(s)) if !s.is_empty() => Some(s.to_string()),
                _ => None,
            };

            let merged_page = cur_rec.current_page.max(imp_page);
            let mut merged_tags = cur_rec.tags.clone();
            if let Some(tag_arr) = item.get("tags").and_then(|v| v.as_array()) {
                for tv in tag_arr {
                    if let Some(ts) = tv.as_str().map(str::trim).filter(|s| !s.is_empty()) {
                        if !merged_tags.iter().any(|x| x.eq_ignore_ascii_case(ts)) {
                            merged_tags.push(ts.to_string());
                        }
                    }
                }
            }

            let patch = ComicPatch {
                current_page: Some(merged_page),
                page_count: imp_total,
                saved_zoom: imp_zoom,
                read_status: merged_status,
                is_favorite: if cur_rec.is_favorite || imp_fav {
                    Some(true)
                } else {
                    None
                },
                tags: if merged_tags != cur_rec.tags {
                    Some(merged_tags)
                } else {
                    None
                },
                ..Default::default()
            };
            self.update_comics(&[cid], &patch)?;

            if let Some(bm_arr) = item.get("bookmarks").and_then(|v| v.as_array()) {
                let existing_bms: std::collections::HashSet<i64> = self
                    .list_bookmarks(cid)?
                    .into_iter()
                    .map(|b| b.page)
                    .collect();
                for bv in bm_arr {
                    if let Some(page) = bv.as_i64() {
                        if page >= 0 && !existing_bms.contains(&page) {
                            let _ = self.toggle_bookmark(cid, page, None);
                        }
                    }
                }
            }
            updated_ids.insert(cid);
        }

        // 2. Merge top-level favorites array
        if let Some(fav_arr) = payload.get("favorites").and_then(|v| v.as_array()) {
            for fv in fav_arr {
                if let Some(fk) = fv.as_str() {
                    if let Some(cid) = resolve_comic(Some(fk), Some(fk), None, None) {
                        self.update_comics(
                            &[cid],
                            &ComicPatch {
                                is_favorite: Some(true),
                                ..Default::default()
                            },
                        )?;
                        updated_ids.insert(cid);
                    }
                }
            }
        }

        // 3. Merge top-level tags map
        if let Some(tags_obj) = payload.get("tags").and_then(|v| v.as_object()) {
            for (k, v) in tags_obj {
                let Some(cid) = resolve_comic(Some(k), Some(k), None, None) else {
                    continue;
                };
                let Some(arr) = v.as_array() else {
                    continue;
                };
                let mut merged = self
                    .get_comic_by_id(cid)?
                    .map(|c| c.tags)
                    .unwrap_or_default();
                let before_len = merged.len();
                for tv in arr {
                    if let Some(ts) = tv.as_str().map(str::trim).filter(|s| !s.is_empty()) {
                        if !merged.iter().any(|x| x.eq_ignore_ascii_case(ts)) {
                            merged.push(ts.to_string());
                        }
                    }
                }
                if merged.len() != before_len {
                    self.update_comics(
                        &[cid],
                        &ComicPatch {
                            tags: Some(merged),
                            ..Default::default()
                        },
                    )?;
                    updated_ids.insert(cid);
                }
            }
        }

        // 4. Merge customLists / custom_lists
        let mut updated_lists = 0usize;
        let lists_val = payload
            .get("customLists")
            .or_else(|| payload.get("custom_lists"));
        if let Some(list_arr) = lists_val.and_then(|v| v.as_array()) {
            let existing_lists = self.get_lists()?;
            for lv in list_arr {
                let Some(name) = lv.get("name").and_then(|v| v.as_str()).map(str::trim).filter(|s| !s.is_empty()) else {
                    continue;
                };
                let desc = lv.get("description").and_then(|v| v.as_str());
                let list_id = if let Some(found) = existing_lists
                    .iter()
                    .find(|el| el.name.eq_ignore_ascii_case(name))
                {
                    found.id
                } else {
                    self.create_list(name, desc)?.id
                };

                let mut matched_ids = Vec::new();
                if let Some(items) = lv.get("items").and_then(|v| v.as_array()) {
                    for iv in items {
                        if let Some(s) = iv.as_str() {
                            if let Some(cid) = resolve_comic(Some(s), Some(s), None, None) {
                                matched_ids.push(cid);
                            }
                        } else if let Some(obj) = iv.as_object() {
                            let k = obj.get("key").or_else(|| obj.get("id")).and_then(|v| v.as_str());
                            let f = obj.get("filename").and_then(|v| v.as_str());
                            if let Some(cid) = resolve_comic(k, f, None, None) {
                                matched_ids.push(cid);
                            }
                        }
                    }
                }
                if !matched_ids.is_empty() {
                    self.add_to_list(list_id, &matched_ids)?;
                }
                updated_lists += 1;
            }
        }

        // 5. Merge seriesPrefs / series_prefs
        let sp_val = payload
            .get("seriesPrefs")
            .or_else(|| payload.get("series_prefs"));
        if let Some(sp_arr) = sp_val.and_then(|v| v.as_array()) {
            for sp in sp_arr {
                let key = sp
                    .get("series_key")
                    .or_else(|| sp.get("seriesKey"))
                    .and_then(|v| v.as_str())
                    .unwrap_or("");
                if key.trim().is_empty() {
                    continue;
                }
                let mode = sp.get("mode").and_then(|v| v.as_str()).unwrap_or("ltr");
                let fit = sp.get("fit").and_then(|v| v.as_str()).unwrap_or("fit-screen");
                let bg = sp.get("bg").and_then(|v| v.as_str()).unwrap_or("black");
                let _ = self.set_series_prefs(key, mode, fit, bg);
            }
        }

        Ok(SyncImportResult {
            updated_comics: updated_ids.len(),
            updated_lists,
        })
    }
}

fn map_comic_row(row: &rusqlite::Row<'_>) -> rusqlite::Result<ComicRecord> {
    Ok(ComicRecord {
        id: row.get(0)?,
        folder_id: row.get(1)?,
        path: row.get(2)?,
        rel_dir: row.get(3)?,
        filename: row.get(4)?,
        format: row.get(5)?,
        title: row.get(6)?,
        series: row.get(7)?,
        issue_num: row.get(8)?,
        volume: row.get(9)?,
        year: row.get(10)?,
        publisher: row.get(11)?,
        creators: row.get(12)?,
        summary: row.get(13)?,
        page_count: row.get(14)?,
        current_page: row.get(15)?,
        saved_zoom: row.get(16)?,
        read_status: row.get(17)?,
        is_favorite: row.get::<_, i64>(18)? != 0,
        file_size: row.get(19)?,
        file_hash: row.get(20)?,
        mtime: row.get(21)?,
        date_added: row.get(22)?,
        last_opened_at: row.get(23)?,
        cover_status: row.get(24)?,
        comic_info_json: row.get(25)?,
        tags: Vec::new(),
    })
}

fn attach_tags_to_comics(conn: &Connection, comics: &mut [ComicRecord]) -> Result<(), String> {
    if comics.is_empty() {
        return Ok(());
    }
    let mut map: HashMap<i64, Vec<String>> = HashMap::new();
    let mut stmt = conn
        .prepare(
            "SELECT ct.comic_id, t.name
             FROM comic_tags ct
             INNER JOIN tags t ON t.id = ct.tag_id
             ORDER BY t.name COLLATE NOCASE ASC",
        )
        .map_err(|e| format!("attach_tags prepare failed: {e}"))?;
    let rows = stmt
        .query_map([], |r| Ok((r.get::<_, i64>(0)?, r.get::<_, String>(1)?)))
        .map_err(|e| format!("attach_tags map failed: {e}"))?;
    for r in rows {
        let (cid, name) = r.map_err(|e| format!("attach_tags row error: {e}"))?;
        map.entry(cid).or_default().push(name);
    }
    for c in comics.iter_mut() {
        if let Some(tags) = map.get(&c.id) {
            c.tags = tags.clone();
        }
    }
    Ok(())
}

fn build_tree_for_folder(
    folder: &FolderRecord,
    entries: &[(String, i64)],
    relative_paths: bool,
) -> FolderTreeNode {
    #[derive(Default)]
    struct TempNode {
        direct_count: i64,
        children: BTreeMap<String, TempNode>,
    }

    fn insert_path(node: &mut TempNode, parts: &[&str], count: i64) {
        if parts.is_empty() {
            node.direct_count += count;
            return;
        }
        let child = node.children.entry(parts[0].to_string()).or_default();
        insert_path(child, &parts[1..], count);
    }

    fn freeze(
        name: String,
        path: String,
        folder_id: i64,
        node: TempNode,
    ) -> FolderTreeNode {
        let mut children = Vec::new();
        let mut total = node.direct_count;
        for (cname, cnode) in node.children {
            let cpath = if path.is_empty() {
                cname.clone()
            } else if path.ends_with("::") {
                format!("{path}{cname}")
            } else {
                format!("{path}/{cname}")
            };
            let built = freeze(cname, cpath, folder_id, cnode);
            total += built.count;
            children.push(built);
        }
        FolderTreeNode {
            name,
            path,
            folder_id,
            count: total,
            children,
        }
    }

    let mut root_temp = TempNode::default();
    for (rel_dir, cnt) in entries {
        let clean = rel_dir.trim().replace('\\', "/");
        let parts: Vec<&str> = clean.split('/').filter(|s| !s.is_empty()).collect();
        insert_path(&mut root_temp, &parts, *cnt);
    }

    let root_prefix = if relative_paths {
        String::new()
    } else {
        format!("{}::", folder.id)
    };
    freeze(folder.label.clone(), root_prefix, folder.id, root_temp)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn sample_input(folder_id: i64, name: &str, series: &str, issue: &str, hash: &str) -> ScannedComicInput {
        ScannedComicInput {
            folder_id,
            path: format!("C:/Comics/{name}"),
            rel_dir: "Marvel".to_string(),
            filename: name.to_string(),
            format: "cbz".to_string(),
            title: format!("{series} #{issue}"),
            series: series.to_string(),
            issue_num: issue.to_string(),
            volume: "1".to_string(),
            year: Some(2015),
            publisher: "Marvel".to_string(),
            creators: "Jonathan Hickman".to_string(),
            summary: "Test summary".to_string(),
            page_count: 24,
            file_size: 1024,
            file_hash: hash.to_string(),
            mtime: 1000,
            cover_status: "pending".to_string(),
            comic_info_json: "{}".to_string(),
        }
    }

    #[test]
    fn schema_crud_query_lists_and_duplicates_work() {
        let db = Database::open_in_memory().unwrap();
        let folder = db.add_folder("C:/Comics", Some("Comics")).unwrap();

        let id1 = db
            .upsert_scanned_comic(&sample_input(folder.id, "sw1.cbz", "Secret Wars", "1", "hash_a"))
            .unwrap();
        let id2 = db
            .upsert_scanned_comic(&sample_input(folder.id, "sw1_dup.cbz", "Secret Wars", "1", "hash_a"))
            .unwrap();
        let id3 = db
            .upsert_scanned_comic(&sample_input(folder.id, "sw2.cbz", "Secret Wars", "2", "hash_b"))
            .unwrap();

        // Update tags, favorite, read status
        db.update_comics(
            &[id1],
            &ComicPatch {
                read_status: Some("read".to_string()),
                is_favorite: Some(true),
                tags: Some(vec!["Event".to_string(), "Hickman".to_string()]),
                ..Default::default()
            },
        )
        .unwrap();

        let q = db
            .query_comics(&ComicQuery {
                tag: Some("event".to_string()),
                ..Default::default()
            })
            .unwrap();
        assert_eq!(q.total, 1);
        assert_eq!(q.items[0].id, id1);
        assert!(q.items[0].is_favorite);
        assert_eq!(q.items[0].tags, vec!["Event", "Hickman"]);

        // Series grouping
        let groups = db.get_series_groups(None, None, None, None).unwrap();
        assert_eq!(groups.len(), 1);
        assert_eq!(groups[0].total_count, 3);
        assert_eq!(groups[0].read_count, 1);
        assert_eq!(groups[0].unread_count, 2);
        assert_eq!(groups[0].next_unread_comic_id, Some(id2));

        // Reading list + reorder
        let list = db.create_list("Re-read", None).unwrap();
        db.add_to_list(list.id, &[id1, id3]).unwrap();
        db.reorder_list(list.id, &[id3, id1]).unwrap();
        let list_res = db
            .query_comics(&ComicQuery {
                list_id: Some(list.id),
                ..Default::default()
            })
            .unwrap();
        assert_eq!(list_res.items.iter().map(|c| c.id).collect::<Vec<_>>(), vec![id3, id1]);

        // Duplicates by hash and series+issue
        let dupes = db.find_duplicates(Some("all")).unwrap();
        assert_eq!(dupes.len(), 2);

        // Smart filter CRUD
        let sf = db
            .save_smart_filter(None, "Unread Marvel", r#"{"status":"unread","publisher":"Marvel"}"#)
            .unwrap();
        assert_eq!(db.list_smart_filters().unwrap().len(), 1);
        db.delete_smart_filter(sf.id).unwrap();
        assert_eq!(db.list_smart_filters().unwrap().len(), 0);
    }

    #[test]
    fn sync_export_and_import_round_trip_merges_non_destructively() {
        let db1 = Database::open_in_memory().unwrap();
        let f1 = db1.add_folder("C:/Comics", Some("Comics")).unwrap();
        let id1 = db1
            .upsert_scanned_comic(&sample_input(f1.id, "sw1.cbz", "Secret Wars", "1", "h1"))
            .unwrap();
        db1.update_comics(
            &[id1],
            &ComicPatch {
                current_page: Some(12),
                saved_zoom: Some(1.5),
                read_status: Some("reading".to_string()),
                is_favorite: Some(true),
                tags: Some(vec!["Event".to_string()]),
                ..Default::default()
            },
        )
        .unwrap();
        db1.toggle_bookmark(id1, 7, None).unwrap();
        db1.set_series_prefs("secret wars", "ltr", "fit-width", "charcoal")
            .unwrap();
        let l1 = db1.create_list("Favorites List", None).unwrap();
        db1.add_to_list(l1.id, &[id1]).unwrap();

        let exported = db1.sync_export_library_state().unwrap();
        assert_eq!(exported.comic_progress.len(), 1);
        assert_eq!(exported.favorites, vec!["sw1.cbz::1024"]);
        assert_eq!(exported.custom_lists.len(), 1);
        assert_eq!(exported.series_prefs.len(), 1);

        // Import into a second DB that already has sw1.cbz + an extra sw2.cbz
        let db2 = Database::open_in_memory().unwrap();
        let f2 = db2.add_folder("D:/Comics", Some("Comics")).unwrap();
        let id2 = db2
            .upsert_scanned_comic(&sample_input(f2.id, "sw1.cbz", "Secret Wars", "1", "h1"))
            .unwrap();
        let id_extra = db2
            .upsert_scanned_comic(&sample_input(f2.id, "sw2.cbz", "Secret Wars", "2", "h2"))
            .unwrap();

        let payload = serde_json::to_value(&exported).unwrap();
        let res = db2.sync_import_library_state(&payload).unwrap();
        assert_eq!(res.updated_comics, 1);
        assert_eq!(res.updated_lists, 1);

        let rec = db2.get_comic_by_id(id2).unwrap().unwrap();
        assert_eq!(rec.current_page, 12);
        assert_eq!(rec.read_status, "reading");
        assert!(rec.is_favorite);
        assert_eq!(rec.tags, vec!["Event"]);
        assert_eq!(db2.list_bookmarks(id2).unwrap()[0].page, 7);
        assert!(db2.get_series_prefs("secret wars").unwrap().is_some());
        // Existing extra comic untouched
        assert!(db2.get_comic_by_id(id_extra).unwrap().is_some());
    }
}
