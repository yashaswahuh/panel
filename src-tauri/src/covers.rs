use crate::db::Database;
use crate::metadata::extract_first_zip_image;
use crate::reader::ReaderState;
use image::codecs::jpeg::JpegEncoder;
use image::imageops::FilterType;
use image::DynamicImage;
use serde::Serialize;
use std::fs;
use std::io::BufWriter;
use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use tauri::http::{header, Response, StatusCode};
use tauri::{AppHandle, Emitter, Manager};

const SM_WIDTH: u32 = 240;
const MD_WIDTH: u32 = 480;
const JPEG_QUALITY: u8 = 84;

#[derive(Debug, Clone, Serialize)]
pub struct CacheStats {
    pub cover_count: u64,
    pub total_bytes: u64,
}

pub struct CoverWorkerState {
    pub cache_dir: PathBuf,
    pub running: Arc<AtomicBool>,
}

pub fn get_asset_origin() -> String {
    #[cfg(target_os = "windows")]
    {
        "http://panel-asset.localhost".to_string()
    }
    #[cfg(not(target_os = "windows"))]
    {
        "panel-asset://localhost".to_string()
    }
}

pub fn cover_file_path(cache_dir: &Path, comic_id: i64, size: &str) -> PathBuf {
    let suffix = if size == "md" { "md" } else { "sm" };
    cache_dir.join(format!("{comic_id}_{suffix}.jpg"))
}

fn encode_resized_jpeg(img: &DynamicImage, target_width: u32, dest: &Path) -> Result<(), String> {
    let (w, h) = (img.width().max(1), img.height().max(1));
    let out_w = w.min(target_width);
    let out_h = ((h as f64) * (out_w as f64 / w as f64)).round().max(1.0) as u32;

    let resized = if out_w == w {
        img.to_rgb8()
    } else {
        img.resize_exact(out_w, out_h, FilterType::Triangle).to_rgb8()
    };

    if let Some(parent) = dest.parent() {
        fs::create_dir_all(parent).map_err(|e| format!("Failed to create cover dir: {e}"))?;
    }

    let tmp_path = dest.with_extension("jpg.tmp");
    {
        let file = fs::File::create(&tmp_path)
            .map_err(|e| format!("Failed to create temp cover file: {e}"))?;
        let mut writer = BufWriter::new(file);
        let encoder = JpegEncoder::new_with_quality(&mut writer, JPEG_QUALITY);
        resized
            .write_with_encoder(encoder)
            .map_err(|e| format!("Failed to encode cover JPEG: {e}"))?;
    }
    fs::rename(&tmp_path, dest).map_err(|e| format!("Failed to finalize cover JPEG: {e}"))?;
    Ok(())
}

pub fn extract_and_cache_cover(
    db: &Database,
    cache_dir: &Path,
    comic_id: i64,
    comic_path: &str,
    format: &str,
) -> Result<(), String> {
    let fmt = format.to_ascii_lowercase();
    if fmt == "cbr" {
        let _ = db.update_cover_status(comic_id, "unsupported_cbr");
        return Err("CBR cover extraction requires native RAR decoder".to_string());
    }
    if fmt != "cbz" && fmt != "zip" {
        let _ = db.update_cover_status(comic_id, "placeholder");
        return Err("Format uses placeholder cover".to_string());
    }

    let raw = match extract_first_zip_image(Path::new(comic_path)) {
        Ok(bytes) => bytes,
        Err(err) => {
            let _ = db.update_cover_status(comic_id, "placeholder");
            return Err(err);
        }
    };

    let decoded = match image::load_from_memory(&raw) {
        Ok(img) => img,
        Err(err) => {
            let _ = db.update_cover_status(comic_id, "placeholder");
            return Err(format!("Failed to decode cover image: {err}"));
        }
    };

    let sm_path = cover_file_path(cache_dir, comic_id, "sm");
    let md_path = cover_file_path(cache_dir, comic_id, "md");
    encode_resized_jpeg(&decoded, SM_WIDTH, &sm_path)?;
    encode_resized_jpeg(&decoded, MD_WIDTH, &md_path)?;
    let _ = db.update_cover_status(comic_id, "ready");
    Ok(())
}

pub fn spawn_cover_extraction(app: &AppHandle) {
    let Some(cover_state) = app.try_state::<CoverWorkerState>() else {
        return;
    };
    if cover_state
        .running
        .compare_exchange(false, true, Ordering::SeqCst, Ordering::SeqCst)
        .is_err()
    {
        return;
    }

    let running = Arc::clone(&cover_state.running);
    let cache_dir = cover_state.cache_dir.clone();
    let app_handle = app.clone();

    std::thread::spawn(move || {
        let db = app_handle.state::<Arc<Database>>().inner().clone();
        let mut extracted_any = false;

        loop {
            let Ok(pending) = db.list_pending_cover_comics(12) else {
                break;
            };
            if pending.is_empty() {
                break;
            }

            let mut chunk_ok = false;
            for (id, path, format) in pending {
                if extract_and_cache_cover(&db, &cache_dir, id, &path, &format).is_ok() {
                    chunk_ok = true;
                    extracted_any = true;
                }
            }
            if chunk_ok {
                let _ = app_handle.emit("panel://library-updated", serde_json::json!({ "covers": true }));
            }
        }

        if extracted_any {
            let _ = app_handle.emit("panel://library-updated", serde_json::json!({ "covers": true }));
        }
        running.store(false, Ordering::SeqCst);
    });
}

pub fn serve_panel_asset(
    app: &AppHandle,
    uri: &tauri::http::Uri,
) -> Response<Vec<u8>> {
    let path = uri.path().trim_start_matches('/');
    let size = uri
        .query()
        .and_then(|q| {
            q.split('&').find_map(|pair| {
                let (k, v) = pair.split_once('=')?;
                if k == "size" {
                    Some(v)
                } else {
                    None
                }
            })
        })
        .unwrap_or("sm");

    let parts: Vec<&str> = path.split('/').filter(|s| !s.is_empty()).collect();
    if parts.len() == 3 && parts[0] == "page" {
        let session_id = parts[1];
        let Ok(page_index) = parts[2].parse::<usize>() else {
            return Response::builder()
                .status(StatusCode::BAD_REQUEST)
                .header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*")
                .body(b"Invalid page index".to_vec())
                .unwrap();
        };
        let reader_state = app.state::<Arc<ReaderState>>();
        return match reader_state.get_or_extract_page(session_id, page_index) {
            Ok((bytes, mime)) => Response::builder()
                .status(StatusCode::OK)
                .header(header::CONTENT_TYPE, mime)
                .header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*")
                .header(header::CACHE_CONTROL, "private, max-age=300")
                .body(bytes)
                .unwrap(),
            Err(err) => Response::builder()
                .status(StatusCode::NOT_FOUND)
                .header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*")
                .body(err.into_bytes())
                .unwrap(),
        };
    }

    if parts.len() != 2 || parts[0] != "cover" {
        return Response::builder()
            .status(StatusCode::NOT_FOUND)
            .header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*")
            .body(b"Not found".to_vec())
            .unwrap();
    }

    let Ok(comic_id) = parts[1].parse::<i64>() else {
        return Response::builder()
            .status(StatusCode::BAD_REQUEST)
            .header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*")
            .body(b"Invalid comic id".to_vec())
            .unwrap();
    };

    let cover_state = app.state::<CoverWorkerState>();
    let db = app.state::<Arc<Database>>();
    let target_file = cover_file_path(&cover_state.cache_dir, comic_id, size);

    if let Ok(bytes) = fs::read(&target_file) {
        return jpeg_response(bytes);
    }

    if let Ok(Some((comic_path, format, title))) = db.get_comic_path_and_format(comic_id) {
        if format == "cbz" || format == "zip" {
            if extract_and_cache_cover(&db, &cover_state.cache_dir, comic_id, &comic_path, &format)
                .is_ok()
            {
                if let Ok(bytes) = fs::read(&target_file) {
                    return jpeg_response(bytes);
                }
            }
        }
        return svg_placeholder_response(&format, &title);
    }

    svg_placeholder_response("CBZ", "Panel")
}

fn jpeg_response(bytes: Vec<u8>) -> Response<Vec<u8>> {
    Response::builder()
        .status(StatusCode::OK)
        .header(header::CONTENT_TYPE, "image/jpeg")
        .header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*")
        .header(header::CACHE_CONTROL, "public, max-age=86400")
        .body(bytes)
        .unwrap()
}

fn escape_xml(s: &str) -> String {
    s.replace('&', "&amp;")
        .replace('<', "&lt;")
        .replace('>', "&gt;")
        .replace('"', "&quot;")
}

fn svg_placeholder_response(format: &str, title: &str) -> Response<Vec<u8>> {
    let badge = escape_xml(&format.to_ascii_uppercase());
    let initials: String = title
        .split_whitespace()
        .filter_map(|w| w.chars().next())
        .take(2)
        .collect::<String>()
        .to_ascii_uppercase();
    let label = if initials.is_empty() {
        badge.clone()
    } else {
        escape_xml(&initials)
    };

    let svg = format!(
        r##"<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 240 360" width="240" height="360">
  <defs>
    <linearGradient id="bg" x1="0" y1="0" x2="1" y2="1">
      <stop offset="0%" stop-color="#17171C"/>
      <stop offset="100%" stop-color="#222229"/>
    </linearGradient>
  </defs>
  <rect width="240" height="360" rx="12" fill="url(#bg)"/>
  <rect x="0" y="0" width="240" height="4" fill="#E53935"/>
  <rect x="16" y="18" width="54" height="24" rx="6" fill="#E53935" fill-opacity="0.18"/>
  <text x="43" y="34" font-family="sans-serif" font-size="11" font-weight="700" fill="#E53935" text-anchor="middle">{badge}</text>
  <text x="120" y="195" font-family="sans-serif" font-size="54" font-weight="700" fill="#A0A0AC" text-anchor="middle">{label}</text>
</svg>"##
    );

    Response::builder()
        .status(StatusCode::OK)
        .header(header::CONTENT_TYPE, "image/svg+xml")
        .header(header::ACCESS_CONTROL_ALLOW_ORIGIN, "*")
        .header(header::CACHE_CONTROL, "public, max-age=3600")
        .body(svg.into_bytes())
        .unwrap()
}

pub fn get_cache_stats(cache_dir: &Path) -> CacheStats {
    let mut cover_count = 0u64;
    let mut total_bytes = 0u64;
    if let Ok(entries) = fs::read_dir(cache_dir) {
        for entry in entries.flatten() {
            if let Ok(meta) = entry.metadata() {
                if meta.is_file() {
                    cover_count += 1;
                    total_bytes += meta.len();
                }
            }
        }
    }
    CacheStats {
        cover_count,
        total_bytes,
    }
}

pub fn clear_cover_cache(db: &Database, cache_dir: &Path) -> Result<(), String> {
    if cache_dir.exists() {
        for entry in fs::read_dir(cache_dir).map_err(|e| format!("Failed to read cache dir: {e}"))? {
            if let Ok(entry) = entry {
                let path = entry.path();
                if path.is_file() {
                    let _ = fs::remove_file(path);
                }
            }
        }
    }
    db.reset_cover_statuses_pending()?;
    Ok(())
}
