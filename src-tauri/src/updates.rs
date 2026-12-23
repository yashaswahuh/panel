use futures_util::StreamExt;
use serde::{Deserialize, Serialize};
use std::cmp::Ordering;
use std::fs::{self, File};
use std::io::Write;
use std::path::PathBuf;
use std::time::Duration;
use tauri::{AppHandle, Emitter};

const GITHUB_RELEASES_API: &str =
    "https://api.github.com/repos/yashaswahuh/panel/releases?per_page=20";
pub const CURRENT_VERSION: &str = env!("CARGO_PKG_VERSION");

#[derive(Debug, Clone, Serialize)]
pub struct UpdateInfo {
    pub available: bool,
    pub current_version: String,
    pub latest_version: String,
    pub tag_name: String,
    pub title: String,
    pub changelog: String,
    pub is_prerelease: bool,
    pub published_at: String,
    pub asset_name: String,
    pub asset_url: String,
    pub asset_size: u64,
    pub html_url: String,
}

#[derive(Debug, Clone, Serialize)]
pub struct UpdateProgressEvent {
    pub status: String,
    pub progress: u8,
    pub bytes_downloaded: u64,
    pub total_bytes: Option<u64>,
    pub file_path: Option<String>,
    pub error: Option<String>,
}

#[derive(Debug, Deserialize)]
struct GhAsset {
    name: String,
    browser_download_url: String,
    #[serde(default)]
    size: u64,
}

#[derive(Debug, Deserialize)]
struct GhRelease {
    tag_name: String,
    #[serde(default)]
    name: Option<String>,
    #[serde(default)]
    body: Option<String>,
    #[serde(default)]
    draft: bool,
    #[serde(default)]
    prerelease: bool,
    #[serde(default)]
    published_at: Option<String>,
    #[serde(default)]
    html_url: Option<String>,
    #[serde(default)]
    assets: Vec<GhAsset>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct SemVer {
    pub major: u64,
    pub minor: u64,
    pub patch: u64,
    pub pre: Option<String>,
}

impl SemVer {
    pub fn parse(raw: &str) -> Option<Self> {
        let trimmed = raw.trim().trim_start_matches(['v', 'V']);
        let (core, pre) = match trimmed.split_once('-') {
            Some((c, p)) => (c, Some(p.split('+').next().unwrap_or(p).to_string())),
            None => (trimmed.split('+').next().unwrap_or(trimmed), None),
        };
        let mut parts = core.split('.');
        let major = parts.next()?.parse::<u64>().ok()?;
        let minor = parts.next().unwrap_or("0").parse::<u64>().ok()?;
        let patch = parts.next().unwrap_or("0").parse::<u64>().ok()?;
        Some(Self {
            major,
            minor,
            patch,
            pre: pre.filter(|s| !s.is_empty()),
        })
    }
}

impl Ord for SemVer {
    fn cmp(&self, other: &Self) -> Ordering {
        self.major
            .cmp(&other.major)
            .then_with(|| self.minor.cmp(&other.minor))
            .then_with(|| self.patch.cmp(&other.patch))
            .then_with(|| match (&self.pre, &other.pre) {
                (None, None) => Ordering::Equal,
                (None, Some(_)) => Ordering::Greater,
                (Some(_), None) => Ordering::Less,
                (Some(a), Some(b)) => compare_prerelease(a, b),
            })
    }
}

impl PartialOrd for SemVer {
    fn partial_cmp(&self, other: &Self) -> Option<Ordering> {
        Some(self.cmp(other))
    }
}

fn compare_prerelease(a: &str, b: &str) -> Ordering {
    let a_parts: Vec<&str> = a.split('.').collect();
    let b_parts: Vec<&str> = b.split('.').collect();
    let len = a_parts.len().max(b_parts.len());
    for i in 0..len {
        match (a_parts.get(i), b_parts.get(i)) {
            (None, Some(_)) => return Ordering::Less,
            (Some(_), None) => return Ordering::Greater,
            (Some(x), Some(y)) => {
                let ord = match (x.parse::<u64>(), y.parse::<u64>()) {
                    (Ok(nx), Ok(ny)) => nx.cmp(&ny),
                    _ => x.to_ascii_lowercase().cmp(&y.to_ascii_lowercase()),
                };
                if ord != Ordering::Equal {
                    return ord;
                }
            }
            (None, None) => break,
        }
    }
    Ordering::Equal
}

pub fn is_newer_version(candidate: &str, current: &str) -> bool {
    match (SemVer::parse(candidate), SemVer::parse(current)) {
        (Some(c), Some(cur)) => c > cur,
        _ => false,
    }
}

fn score_windows_asset(name: &str) -> i32 {
    let low = name.to_ascii_lowercase();
    if low.ends_with(".apk") || low.ends_with(".aab") || low.ends_with(".dmg") || low.ends_with(".appimage") {
        return -1;
    }
    if low.ends_with("-installer.exe") || (low.ends_with(".exe") && low.contains("setup")) {
        return 100;
    }
    if low.ends_with("-installer.msi") || low.ends_with(".msi") {
        return 90;
    }
    if low.ends_with("-exe.exe") || low.ends_with(".exe") {
        return 70;
    }
    -1
}

fn pick_windows_asset(assets: &[GhAsset]) -> Option<&GhAsset> {
    assets
        .iter()
        .filter_map(|a| {
            let s = score_windows_asset(&a.name);
            if s > 0 { Some((s, a)) } else { None }
        })
        .max_by_key(|(s, _)| *s)
        .map(|(_, a)| a)
}

pub async fn check_for_updates(include_prerelease: bool) -> Result<UpdateInfo, String> {
    let client = reqwest::Client::builder()
        .user_agent(format!("PanelDesktop/{CURRENT_VERSION}"))
        .timeout(Duration::from_secs(15))
        .build()
        .map_err(|e| format!("HTTP client error: {e}"))?;

    let resp = client
        .get(GITHUB_RELEASES_API)
        .header("Accept", "application/vnd.github+json")
        .send()
        .await
        .map_err(|e| format!("Failed to reach GitHub Releases: {e}"))?;

    if !resp.status().is_success() {
        return Err(format!("GitHub API returned HTTP {}", resp.status()));
    }

    let body = resp
        .text()
        .await
        .map_err(|e| format!("Failed to read releases response: {e}"))?;
    let releases: Vec<GhRelease> = serde_json::from_str(&body)
        .map_err(|e| format!("Failed to parse releases JSON: {e}"))?;

    let mut best: Option<(SemVer, &GhRelease, &GhAsset)> = None;
    for rel in &releases {
        if rel.draft {
            continue;
        }
        if rel.prerelease && !include_prerelease {
            continue;
        }
        let Some(ver) = SemVer::parse(&rel.tag_name) else {
            continue;
        };
        let Some(asset) = pick_windows_asset(&rel.assets) else {
            continue;
        };
        let is_better = match &best {
            None => true,
            Some((best_ver, _, _)) => ver > *best_ver,
        };
        if is_better {
            best = Some((ver, rel, asset));
        }
    }

    if let Some((_, rel, asset)) = best {
        let available = is_newer_version(&rel.tag_name, CURRENT_VERSION);
        let latest_clean = rel.tag_name.trim().trim_start_matches(['v', 'V']).to_string();
        return Ok(UpdateInfo {
            available,
            current_version: CURRENT_VERSION.to_string(),
            latest_version: latest_clean,
            tag_name: rel.tag_name.clone(),
            title: rel
                .name
                .clone()
                .filter(|s| !s.trim().is_empty())
                .unwrap_or_else(|| rel.tag_name.clone()),
            changelog: rel
                .body
                .clone()
                .unwrap_or_else(|| "No release notes provided.".to_string()),
            is_prerelease: rel.prerelease,
            published_at: rel.published_at.clone().unwrap_or_default(),
            asset_name: asset.name.clone(),
            asset_url: asset.browser_download_url.clone(),
            asset_size: asset.size,
            html_url: rel
                .html_url
                .clone()
                .unwrap_or_else(|| "https://github.com/yashaswahuh/panel/releases".to_string()),
        });
    }

    Ok(UpdateInfo {
        available: false,
        current_version: CURRENT_VERSION.to_string(),
        latest_version: CURRENT_VERSION.to_string(),
        tag_name: format!("v{CURRENT_VERSION}"),
        title: format!("Panel v{CURRENT_VERSION}"),
        changelog: String::new(),
        is_prerelease: false,
        published_at: String::new(),
        asset_name: String::new(),
        asset_url: String::new(),
        asset_size: 0,
        html_url: "https://github.com/yashaswahuh/panel/releases".to_string(),
    })
}

fn validate_github_asset_url(raw: &str) -> Result<reqwest::Url, String> {
    let url = reqwest::Url::parse(raw.trim()).map_err(|_| "Invalid update download URL.".to_string())?;
    if url.scheme() != "https" {
        return Err("Update download URL must use HTTPS.".to_string());
    }
    let host = url.host_str().unwrap_or("").to_ascii_lowercase();
    let allowed = host == "github.com"
        || host.ends_with(".github.com")
        || host.ends_with(".githubusercontent.com");
    if !allowed {
        return Err(format!("Blocked non-GitHub update host: {host}"));
    }
    Ok(url)
}

fn sanitize_update_filename(raw: &str) -> String {
    let base = raw.replace('\\', "/");
    let base = base.rsplit('/').next().unwrap_or("panel-update.msi").trim();
    let clean: String = base
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || matches!(c, '.' | '-' | '_') {
                c
            } else {
                '_'
            }
        })
        .collect();
    if clean.is_empty() {
        "panel-update.msi".to_string()
    } else {
        clean
    }
}

fn emit_update_progress(app: &AppHandle, ev: UpdateProgressEvent) {
    let _ = app.emit("panel://update-progress", ev);
}

pub async fn download_and_launch_update(
    app: AppHandle,
    url: String,
    filename: String,
) -> Result<String, String> {
    let parsed = validate_github_asset_url(&url)?;
    let safe_name = sanitize_update_filename(&filename);
    let low = safe_name.to_ascii_lowercase();
    if !low.ends_with(".msi") && !low.ends_with(".exe") {
        return Err("Update file must be a .msi or .exe installer.".to_string());
    }

    let update_dir: PathBuf = std::env::temp_dir().join("PanelUpdates");
    fs::create_dir_all(&update_dir).map_err(|e| format!("Failed to create updates dir: {e}"))?;
    let dest_path = update_dir.join(&safe_name);
    let part_path = update_dir.join(format!("{safe_name}.part"));

    emit_update_progress(
        &app,
        UpdateProgressEvent {
            status: "downloading".to_string(),
            progress: 0,
            bytes_downloaded: 0,
            total_bytes: None,
            file_path: None,
            error: None,
        },
    );

    let client = reqwest::Client::builder()
        .user_agent(format!("PanelDesktop/{CURRENT_VERSION}"))
        .connect_timeout(Duration::from_secs(20))
        .build()
        .map_err(|e| format!("HTTP client error: {e}"))?;

    let resp = client
        .get(parsed)
        .send()
        .await
        .map_err(|e| format!("Failed to download update: {e}"))?;

    if !resp.status().is_success() {
        let msg = format!("Download failed with HTTP {}", resp.status());
        emit_update_progress(
            &app,
            UpdateProgressEvent {
                status: "failed".to_string(),
                progress: 0,
                bytes_downloaded: 0,
                total_bytes: None,
                file_path: None,
                error: Some(msg.clone()),
            },
        );
        return Err(msg);
    }

    let total_bytes = resp.content_length();
    let mut file = File::create(&part_path).map_err(|e| format!("Cannot create update file: {e}"))?;
    let mut downloaded: u64 = 0;
    let mut last_pct: u8 = 0;
    let mut stream = resp.bytes_stream();

    while let Some(chunk_res) = stream.next().await {
        let chunk = match chunk_res {
            Ok(c) => c,
            Err(e) => {
                drop(file);
                let _ = fs::remove_file(&part_path);
                let msg = format!("Stream error while downloading update: {e}");
                emit_update_progress(
                    &app,
                    UpdateProgressEvent {
                        status: "failed".to_string(),
                        progress: last_pct,
                        bytes_downloaded: downloaded,
                        total_bytes,
                        file_path: None,
                        error: Some(msg.clone()),
                    },
                );
                return Err(msg);
            }
        };
        file.write_all(&chunk)
            .map_err(|e| format!("Write error: {e}"))?;
        downloaded += chunk.len() as u64;
        let pct = match total_bytes {
            Some(t) if t > 0 => ((downloaded.saturating_mul(100)) / t).min(100) as u8,
            _ => 0,
        };
        if pct != last_pct {
            last_pct = pct;
            emit_update_progress(
                &app,
                UpdateProgressEvent {
                    status: "downloading".to_string(),
                    progress: pct,
                    bytes_downloaded: downloaded,
                    total_bytes,
                    file_path: None,
                    error: None,
                },
            );
        }
    }

    file.flush().map_err(|e| format!("Flush error: {e}"))?;
    drop(file);

    let _ = fs::remove_file(&dest_path);
    fs::rename(&part_path, &dest_path).map_err(|e| format!("Failed to finalize update file: {e}"))?;
    let dest_str = dest_path.to_string_lossy().to_string();

    emit_update_progress(
        &app,
        UpdateProgressEvent {
            status: "completed".to_string(),
            progress: 100,
            bytes_downloaded: downloaded,
            total_bytes: total_bytes.or(Some(downloaded)),
            file_path: Some(dest_str.clone()),
            error: None,
        },
    );

    #[cfg(target_os = "windows")]
    {
        if low.ends_with(".msi") {
            std::process::Command::new("msiexec.exe")
                .args(["/i", &dest_str])
                .spawn()
                .map_err(|e| format!("Failed to launch MSI installer: {e}"))?;
        } else {
            std::process::Command::new(&dest_str)
                .spawn()
                .map_err(|e| format!("Failed to launch installer: {e}"))?;
        }
    }

    Ok(dest_str)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn semver_comparison_handles_stable_and_prereleases() {
        assert!(is_newer_version("v1.0.10", "1.0.2"));
        assert!(is_newer_version("1.0.0", "0.3.2"));
        assert!(is_newer_version("0.3.2", "0.3.2-beta.1"));
        assert!(!is_newer_version("0.3.2-beta.1", "0.3.2"));
        assert!(is_newer_version("v0.3.2-beta.2", "0.3.2-beta.1"));
        assert!(is_newer_version("v0.3.3-beta.1", "0.3.2"));
        assert!(!is_newer_version("v0.3.2", "0.3.2"));
        assert!(!is_newer_version("0.3.1", "0.3.2"));
    }

    #[test]
    fn picks_best_windows_asset_and_ignores_apk() {
        let assets = vec![
            GhAsset {
                name: "panel-1.0.0.apk".into(),
                browser_download_url: "https://github.com/a/b/panel-1.0.0.apk".into(),
                size: 10,
            },
            GhAsset {
                name: "Panel-0.3.2-prerelease-installer.msi".into(),
                browser_download_url: "https://github.com/a/b/installer.msi".into(),
                size: 20,
            },
            GhAsset {
                name: "Panel-0.3.2-prerelease-installer.exe".into(),
                browser_download_url: "https://github.com/a/b/installer.exe".into(),
                size: 30,
            },
        ];
        assert_eq!(
            pick_windows_asset(&assets).unwrap().name,
            "Panel-0.3.2-prerelease-installer.exe"
        );

        let apk_only = vec![GhAsset {
            name: "panel-1.0.0.apk".into(),
            browser_download_url: "https://github.com/a/b/panel-1.0.0.apk".into(),
            size: 10,
        }];
        assert!(pick_windows_asset(&apk_only).is_none());
    }
}
