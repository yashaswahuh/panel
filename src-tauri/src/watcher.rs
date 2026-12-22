use crate::db::Database;
use crate::library::trigger_background_scan;
use crate::metadata::is_allowed_comic_extension;
use notify::{Config, Event, EventKind, RecommendedWatcher, RecursiveMode, Watcher};
use std::collections::HashSet;
use std::path::PathBuf;
use std::sync::mpsc::{self, Sender};
use std::sync::{Arc, Mutex};
use std::time::Duration;
use tauri::{AppHandle, Manager};

pub struct WatcherState {
    watcher: Mutex<Option<RecommendedWatcher>>,
    watched_paths: Mutex<HashSet<PathBuf>>,
    notify_tx: Sender<()>,
}

impl WatcherState {
    pub fn start(app: &AppHandle) -> Self {
        let (tx, rx) = mpsc::channel::<()>();
        let app_clone = app.clone();

        // Debounce burst filesystem events (800ms quiet window) before incremental rescan
        std::thread::spawn(move || {
            while rx.recv().is_ok() {
                loop {
                    match rx.recv_timeout(Duration::from_millis(800)) {
                        Ok(()) => continue,
                        Err(mpsc::RecvTimeoutError::Timeout) => {
                            trigger_background_scan(&app_clone, None);
                            break;
                        }
                        Err(mpsc::RecvTimeoutError::Disconnected) => return,
                    }
                }
            }
        });

        let event_tx = tx.clone();
        let watcher = RecommendedWatcher::new(
            move |res: Result<Event, notify::Error>| {
                if let Ok(event) = res {
                    let relevant = matches!(
                        event.kind,
                        EventKind::Create(_) | EventKind::Modify(_) | EventKind::Remove(_)
                    );
                    if !relevant {
                        return;
                    }
                    let touches_comic = event
                        .paths
                        .iter()
                        .any(|p| p.is_dir() || is_allowed_comic_extension(p));
                    if touches_comic {
                        let _ = event_tx.send(());
                    }
                }
            },
            Config::default(),
        )
        .ok();

        Self {
            watcher: Mutex::new(watcher),
            watched_paths: Mutex::new(HashSet::new()),
            notify_tx: tx,
        }
    }

    pub fn sync_folders(&self, db: &Database) {
        let Ok(folders) = db.list_folders() else {
            return;
        };
        let desired: HashSet<PathBuf> = folders
            .into_iter()
            .map(|f| PathBuf::from(f.path))
            .filter(|p| p.is_dir())
            .collect();

        let Ok(mut watcher_guard) = self.watcher.lock() else {
            return;
        };
        let Some(watcher) = watcher_guard.as_mut() else {
            return;
        };
        let Ok(mut watched) = self.watched_paths.lock() else {
            return;
        };

        let to_unwatch: Vec<PathBuf> = watched.difference(&desired).cloned().collect();
        for p in to_unwatch {
            let _ = watcher.unwatch(&p);
            watched.remove(&p);
        }

        let to_watch: Vec<PathBuf> = desired.difference(&watched).cloned().collect();
        for p in to_watch {
            if watcher.watch(&p, RecursiveMode::Recursive).is_ok() {
                watched.insert(p);
            }
        }
    }

    pub fn nudge(&self) {
        let _ = self.notify_tx.send(());
    }
}

pub fn sync_watcher_with_db(app: &AppHandle) {
    if let (Some(w), Some(db)) = (
        app.try_state::<WatcherState>(),
        app.try_state::<Arc<Database>>(),
    ) {
        w.sync_folders(&db);
    }
}
