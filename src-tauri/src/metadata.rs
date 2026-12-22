use quick_xml::events::Event;
use quick_xml::Reader;
use serde::{Deserialize, Serialize};
use sha2::{Digest, Sha256};
use std::cmp::Ordering;
use std::fs::File;
use std::io::Read;
use std::path::Path;
use zip::ZipArchive;

pub const ALLOWED_COMIC_EXTENSIONS: [&str; 4] = ["cbz", "cbr", "zip", "pdf"];
const IMAGE_EXTENSIONS: [&str; 6] = ["jpg", "jpeg", "png", "webp", "gif", "bmp"];
const PARTIAL_HASH_BYTES: usize = 65_536;

#[derive(Debug, Clone, Default, Serialize, Deserialize, PartialEq, Eq)]
pub struct ComicInfo {
    pub series: String,
    pub title: String,
    pub number: String,
    pub volume: String,
    pub year: Option<i64>,
    pub publisher: String,
    pub writer: String,
    pub penciller: String,
    pub inker: String,
    pub colorist: String,
    pub summary: String,
    pub page_count: Option<i64>,
    pub creators: String,
}

#[derive(Debug, Clone, Default, PartialEq, Eq)]
pub struct ParsedFilename {
    pub title: String,
    pub series: String,
    pub issue_num: String,
    pub volume: String,
    pub year: Option<i64>,
}

#[derive(Debug, Clone, Default)]
pub struct ArchiveInspectResult {
    pub page_count: i64,
    pub comic_info: Option<ComicInfo>,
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

/// Returns normalized lowercase format string (`cbz`, `cbr`, `zip`, `pdf`).
pub fn comic_format_from_path(path: &Path) -> String {
    path.extension()
        .and_then(|ext| ext.to_str())
        .map(|ext| ext.to_ascii_lowercase())
        .unwrap_or_default()
}

/// Returns true if an archive entry name is a visible comic page image.
pub fn is_image_entry(name: &str) -> bool {
    let norm = name.replace('\\', "/");
    if norm.ends_with('/') || norm.starts_with("__MACOSX/") || norm.contains("/__MACOSX/") {
        return false;
    }
    let base = norm.rsplit('/').next().unwrap_or("");
    if base.is_empty() || base.starts_with('.') {
        return false;
    }
    Path::new(base)
        .extension()
        .and_then(|e| e.to_str())
        .map(|e| IMAGE_EXTENSIONS.contains(&e.to_ascii_lowercase().as_str()))
        .unwrap_or(false)
}

/// Natural comic page ordering (e.g. `page_2.jpg` before `page_10.jpg`).
pub fn natural_cmp(a: &str, b: &str) -> Ordering {
    let ab = a.as_bytes();
    let bb = b.as_bytes();
    let mut i = 0;
    let mut j = 0;

    while i < ab.len() && j < bb.len() {
        let ca = ab[i];
        let cb = bb[j];
        if ca.is_ascii_digit() && cb.is_ascii_digit() {
            let mut ea = i;
            while ea < ab.len() && ab[ea].is_ascii_digit() {
                ea += 1;
            }
            let mut eb = j;
            while eb < bb.len() && bb[eb].is_ascii_digit() {
                eb += 1;
            }

            let sa = std::str::from_utf8(&ab[i..ea]).unwrap_or("0");
            let sb = std::str::from_utf8(&bb[j..eb]).unwrap_or("0");
            let na = sa.trim_start_matches('0');
            let nb = sb.trim_start_matches('0');

            match na.len().cmp(&nb.len()).then_with(|| na.cmp(nb)) {
                Ordering::Equal => {
                    // Shorter zero-padding first when numeric value ties
                    match (ea - i).cmp(&(eb - j)) {
                        Ordering::Equal => {
                            i = ea;
                            j = eb;
                        }
                        other => return other,
                    }
                }
                other => return other,
            }
        } else {
            let la = ca.to_ascii_lowercase();
            let lb = cb.to_ascii_lowercase();
            match la.cmp(&lb) {
                Ordering::Equal => {
                    i += 1;
                    j += 1;
                }
                other => return other,
            }
        }
    }

    ab.len().cmp(&bb.len())
}

/// Parses a `ComicInfo.xml` document using `quick_xml`.
pub fn parse_comic_info_xml(xml: &str) -> ComicInfo {
    let mut info = ComicInfo::default();
    let mut reader = Reader::from_str(xml);
    reader.config_mut().trim_text(true);

    let mut current_tag = String::new();
    let mut buf = Vec::new();

    loop {
        match reader.read_event_into(&mut buf) {
            Ok(Event::Start(e)) => {
                current_tag = String::from_utf8_lossy(e.name().as_ref()).to_string();
            }
            Ok(Event::End(_)) => {
                current_tag.clear();
            }
            Ok(Event::Text(e)) => {
                if current_tag.is_empty() {
                    continue;
                }
                let val = e.unescape().map(|s| s.trim().to_string()).unwrap_or_default();
                if val.is_empty() {
                    continue;
                }
                match current_tag.as_str() {
                    "Series" => info.series = val,
                    "Title" => info.title = val,
                    "Number" => info.number = val,
                    "Volume" => info.volume = val,
                    "Year" => info.year = val.parse::<i64>().ok(),
                    "Publisher" => info.publisher = val,
                    "Writer" => info.writer = val,
                    "Penciller" => info.penciller = val,
                    "Inker" => info.inker = val,
                    "Colorist" => info.colorist = val,
                    "Summary" => info.summary = val,
                    "PageCount" => info.page_count = val.parse::<i64>().ok(),
                    _ => {}
                }
            }
            Ok(Event::Eof) | Err(_) => break,
            _ => {}
        }
        buf.clear();
    }

    let mut creators: Vec<String> = Vec::new();
    for c in [&info.writer, &info.penciller, &info.inker, &info.colorist] {
        for part in c.split(',') {
            let trimmed = part.trim();
            if !trimmed.is_empty() && !creators.iter().any(|x| x.eq_ignore_ascii_case(trimmed)) {
                creators.push(trimmed.to_string());
            }
        }
    }
    info.creators = creators.join(", ");
    info
}

/// Parses series, issue number, volume, year, and display title from a comic filename.
pub fn parse_comic_filename(filename: &str) -> ParsedFilename {
    let stem = Path::new(filename)
        .file_stem()
        .and_then(|s| s.to_str())
        .unwrap_or(filename);

    let normalized = stem.replace('_', " ").replace('.', " ");
    let mut working = normalized.trim().to_string();

    // Extract 4-digit year in parentheses/brackets e.g. (2015) or [2015]
    let mut year: Option<i64> = None;
    let mut stripped_parens = String::with_capacity(working.len());
    let chars: Vec<char> = working.chars().collect();
    let mut idx = 0;
    while idx < chars.len() {
        let ch = chars[idx];
        if ch == '(' || ch == '[' {
            let close = if ch == '(' { ')' } else { ']' };
            if let Some(rel_end) = chars[idx + 1..].iter().position(|&c| c == close) {
                let inner: String = chars[idx + 1..idx + 1 + rel_end].iter().collect();
                let inner_trim = inner.trim();
                if year.is_none()
                    && inner_trim.len() == 4
                    && inner_trim.chars().all(|c| c.is_ascii_digit())
                {
                    if let Ok(y) = inner_trim.parse::<i64>() {
                        if (1930..=2100).contains(&y) {
                            year = Some(y);
                        }
                    }
                }
                idx += rel_end + 2;
                continue;
            }
        }
        stripped_parens.push(ch);
        idx += 1;
    }
    working = stripped_parens.split_whitespace().collect::<Vec<_>>().join(" ");

    let tokens: Vec<String> = working.split_whitespace().map(|s| s.to_string()).collect();
    let mut volume = String::new();
    let mut issue_num = String::new();
    let mut series_tokens: Vec<String> = Vec::new();

    for (ti, tok) in tokens.iter().enumerate() {
        let lower = tok.to_ascii_lowercase();
        if volume.is_empty() && (lower.starts_with("v") || lower.starts_with("vol")) {
            let digits: String = lower
                .trim_start_matches("vol.")
                .trim_start_matches("vol")
                .trim_start_matches('v')
                .chars()
                .collect();
            if !digits.is_empty() && digits.chars().all(|c| c.is_ascii_digit()) {
                volume = digits.trim_start_matches('0').to_string();
                if volume.is_empty() {
                    volume = "0".to_string();
                }
                continue;
            }
        }

        if let Some(stripped) = tok.strip_prefix('#') {
            if !stripped.is_empty() && stripped.chars().any(|c| c.is_ascii_digit()) {
                issue_num = normalize_issue_token(stripped);
                continue;
            }
        }

        // Trailing numeric token (or numeric token followed only by non-series suffix like "of 6")
        let is_pure_num = tok.chars().all(|c| c.is_ascii_digit()) && tok.len() <= 4;
        if issue_num.is_empty() && is_pure_num && ti > 0 && ti >= tokens.len().saturating_sub(3) {
            issue_num = normalize_issue_token(tok);
            continue;
        }

        if (lower == "of" || lower == "annual") && !issue_num.is_empty() {
            if lower == "annual" {
                series_tokens.push(tok.clone());
            }
            continue;
        }

        series_tokens.push(tok.clone());
    }

    let series = series_tokens.join(" ").trim_matches('-').trim().to_string();
    let clean_series = if series.is_empty() {
        working.clone()
    } else {
        series
    };

    let title = if !issue_num.is_empty() {
        format!("{clean_series} #{issue_num}")
    } else {
        clean_series.clone()
    };

    ParsedFilename {
        title,
        series: clean_series,
        issue_num,
        volume,
        year,
    }
}

fn normalize_issue_token(tok: &str) -> String {
    let trimmed = tok.trim_start_matches('0');
    if trimmed.is_empty() && tok.contains('0') {
        "0".to_string()
    } else {
        trimmed.to_string()
    }
}

/// Computes partial SHA-256 over the first 64 KiB + file size bytes (fast duplicate fingerprint).
pub fn compute_partial_sha256(path: &Path, file_size: u64) -> Result<String, String> {
    let mut file = File::open(path).map_err(|e| format!("Failed to open {}: {e}", path.display()))?;
    let mut buf = vec![0u8; PARTIAL_HASH_BYTES];
    let n = file
        .read(&mut buf)
        .map_err(|e| format!("Failed to read {}: {e}", path.display()))?;

    let mut hasher = Sha256::new();
    hasher.update(&buf[..n]);
    hasher.update(file_size.to_le_bytes());
    Ok(hex::encode(hasher.finalize()))
}

/// Inspects a `.cbz`/`.zip` archive for image page count and `ComicInfo.xml`.
pub fn inspect_zip_comic(path: &Path) -> Result<ArchiveInspectResult, String> {
    let file = File::open(path).map_err(|e| format!("Failed to open archive: {e}"))?;
    let mut archive = ZipArchive::new(file).map_err(|e| format!("Invalid ZIP/CBZ archive: {e}"))?;

    let mut page_count: i64 = 0;
    let mut comic_info_idx: Option<usize> = None;

    for i in 0..archive.len() {
        let Ok(entry) = archive.by_index(i) else {
            continue;
        };
        let name = entry.name().to_string();
        if entry.is_dir() {
            continue;
        }
        let base = name.replace('\\', "/");
        let file_part = base.rsplit('/').next().unwrap_or("");
        if comic_info_idx.is_none() && file_part.eq_ignore_ascii_case("ComicInfo.xml") {
            comic_info_idx = Some(i);
        } else if is_image_entry(&name) {
            page_count += 1;
        }
    }

    let comic_info = if let Some(idx) = comic_info_idx {
        if let Ok(mut entry) = archive.by_index(idx) {
            let mut xml = String::new();
            if entry.read_to_string(&mut xml).is_ok() {
                Some(parse_comic_info_xml(&xml))
            } else {
                None
            }
        } else {
            None
        }
    } else {
        None
    };

    Ok(ArchiveInspectResult {
        page_count,
        comic_info,
    })
}

/// Extracts the first naturally-sorted image bytes from a `.cbz`/`.zip` archive.
pub fn extract_first_zip_image(path: &Path) -> Result<Vec<u8>, String> {
    let file = File::open(path).map_err(|e| format!("Failed to open archive: {e}"))?;
    let mut archive = ZipArchive::new(file).map_err(|e| format!("Invalid ZIP/CBZ archive: {e}"))?;

    let mut image_entries: Vec<(String, usize)> = Vec::new();
    for i in 0..archive.len() {
        let Ok(entry) = archive.by_index(i) else {
            continue;
        };
        if entry.is_dir() {
            continue;
        }
        let name = entry.name().to_string();
        if is_image_entry(&name) {
            image_entries.push((name, i));
        }
    }

    image_entries.sort_by(|a, b| natural_cmp(&a.0, &b.0));
    let Some(&(_, first_idx)) = image_entries.first() else {
        return Err("Archive contains no comic page images".to_string());
    };

    let mut entry = archive
        .by_index(first_idx)
        .map_err(|e| format!("Failed to read cover entry: {e}"))?;
    let mut bytes = Vec::with_capacity(entry.size().min(16 * 1024 * 1024) as usize);
    entry
        .read_to_end(&mut bytes)
        .map_err(|e| format!("Failed to extract cover bytes: {e}"))?;
    Ok(bytes)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn parses_comic_info_xml_fields() {
        let xml = r#"
        <ComicInfo>
          <Series>Ultimate Spider-Man</Series>
          <Title>Power and Responsibility</Title>
          <Number>001</Number>
          <Volume>1</Volume>
          <Year>2000</Year>
          <Publisher>Marvel</Publisher>
          <Writer>Brian Michael Bendis</Writer>
          <Penciller>Mark Bagley</Penciller>
          <Summary>Peter Parker gets bitten.</Summary>
          <PageCount>36</PageCount>
        </ComicInfo>"#;

        let info = parse_comic_info_xml(xml);
        assert_eq!(info.series, "Ultimate Spider-Man");
        assert_eq!(info.title, "Power and Responsibility");
        assert_eq!(info.number, "001");
        assert_eq!(info.volume, "1");
        assert_eq!(info.year, Some(2000));
        assert_eq!(info.publisher, "Marvel");
        assert_eq!(info.creators, "Brian Michael Bendis, Mark Bagley");
        assert_eq!(info.page_count, Some(36));
    }

    #[test]
    fn parses_filename_metadata() {
        let p = parse_comic_filename("Daredevil v3 #014 (2012) [Digital].cbz");
        assert_eq!(p.series, "Daredevil");
        assert_eq!(p.volume, "3");
        assert_eq!(p.issue_num, "14");
        assert_eq!(p.year, Some(2012));
        assert_eq!(p.title, "Daredevil #14");

        let p2 = parse_comic_filename("Batman_005_(2011).cbz");
        assert_eq!(p2.series, "Batman");
        assert_eq!(p2.issue_num, "5");
        assert_eq!(p2.year, Some(2011));
    }

    #[test]
    fn natural_sort_orders_pages_numerically() {
        let mut pages = vec!["page_10.jpg", "page_2.jpg", "page_1.jpg", "page_003.jpg"];
        pages.sort_by(|a, b| natural_cmp(a, b));
        assert_eq!(pages, vec!["page_1.jpg", "page_2.jpg", "page_003.jpg", "page_10.jpg"]);
    }
}
