import * as PanelCore from './core/index.js';

const {
  PanelEmptyState,
  escapeHtml,
  isAllowedComicFile,
} = PanelCore;

function formatBytes(bytes) {
  const n = Number(bytes) || 0;
  if (n < 1024) return `${n} B`;
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1)} KB`;
  if (n < 1024 * 1024 * 1024) return `${(n / (1024 * 1024)).toFixed(1)} MB`;
  return `${(n / (1024 * 1024 * 1024)).toFixed(2)} GB`;
}

export function initDesktopExtras({ PanelApp, store } = {}) {
  if (typeof window === 'undefined' || !window.__TAURI_INTERNALS__) return null;

  const invoke = window.__TAURI__?.core?.invoke;
  const listen = window.__TAURI__?.event?.listen;
  if (!invoke) return null;

  const tasksMap = new Map();
  let desktopPrefs = { tray_enabled: false, scan_on_startup: true, auto_crop_default: false };
  let folders = [];

  function toast(msg, tone = 'default') {
    if (PanelApp && typeof PanelApp.showToast === 'function') PanelApp.showToast(msg, tone);
  }

  function ensureSidebarDownloadsButton() {
    const footer = document.querySelector('.sidebar-footer');
    if (!footer || document.getElementById('btn-desktop-downloads')) return;
    const btn = document.createElement('button');
    btn.id = 'btn-desktop-downloads';
    btn.type = 'button';
    btn.className = 'tab-btn sidebar-downloads-btn';
    btn.setAttribute('aria-label', 'Downloads Manager');
    btn.innerHTML = `
      <svg class="nav-icon" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg>
      <span class="nav-label">Downloads</span>
      <span id="desktop-downloads-badge" class="count-badge hidden">0</span>
    `;
    footer.prepend(btn);
    btn.addEventListener('click', () => openDownloadsPanel());
  }

  function ensureDownloadsPanel() {
    if (document.getElementById('desktop-downloads-panel')) return;
    const panel = document.createElement('aside');
    panel.id = 'desktop-downloads-panel';
    panel.className = 'panel-side-panel';
    panel.setAttribute('role', 'dialog');
    panel.setAttribute('aria-modal', 'true');
    panel.setAttribute('aria-label', 'Downloads Manager');
    panel.setAttribute('aria-hidden', 'true');
    panel.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;gap:12px;padding:16px;border-bottom:1px solid var(--panel-outline-subtle);">
        <div>
          <h2 class="panel-section-title">Downloads Manager</h2>
          <p class="panel-section-subtitle">Validates .cbz, .cbr, .zip &amp; .pdf magic bytes</p>
        </div>
        <div style="display:flex;align-items:center;gap:6px;">
          <button type="button" id="btn-dl-mgr-clear" class="panel-section-action">Clear Done</button>
          <button type="button" id="btn-dl-mgr-close" class="panel-section-action" aria-label="Close downloads panel">✕</button>
        </div>
      </div>

      <form id="dl-mgr-form" class="dl-mgr-form">
        <input id="dl-mgr-url" type="url" class="search-input" style="padding-left:14px;" placeholder="https://example.com/issue.cbz" required />
        <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
          <select id="dl-mgr-folder" class="select-pill" style="flex:1;max-width:none;" aria-label="Destination folder"></select>
          <button type="submit" class="panel-btn panel-btn--primary" style="min-height:38px;">Download</button>
        </div>
        <label class="inline-check-label">
          <input id="dl-mgr-add-lib" type="checkbox" class="a11y-check" checked />
          <span>Add to library when done</span>
        </label>
      </form>

      <div id="dl-mgr-list" class="dl-mgr-list"></div>
    `;
    document.body.appendChild(panel);

    document.getElementById('btn-dl-mgr-close')?.addEventListener('click', closeDownloadsPanel);
    document.getElementById('btn-dl-mgr-clear')?.addEventListener('click', async () => {
      await invoke('downloads_clear_completed').catch(() => {});
      await refreshDownloadsList();
    });

    const folderSel = document.getElementById('dl-mgr-folder');
    folderSel?.addEventListener('change', async (e) => {
      if (e.target.value === '__pick__') {
        const picked = await invoke('pick_library_folder').catch(() => null);
        if (picked) {
          const opt = document.createElement('option');
          opt.value = `dir:${picked}`;
          opt.textContent = picked;
          folderSel.insertBefore(opt, folderSel.lastElementChild);
          folderSel.value = opt.value;
        } else {
          folderSel.selectedIndex = 0;
        }
      }
    });

    document.getElementById('dl-mgr-form')?.addEventListener('submit', async (e) => {
      e.preventDefault();
      const urlInput = document.getElementById('dl-mgr-url');
      const url = urlInput?.value.trim() || '';
      const addToLib = !!document.getElementById('dl-mgr-add-lib')?.checked;
      await enqueueDownload(url, { addToLibrary: addToLib, clearInput: true });
    });

    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && panel.classList.contains('is-open')) {
        closeDownloadsPanel();
      }
    });
  }

  async function populateFolderSelector() {
    folders = await invoke('library_list_folders').catch(() => []);
    if (!Array.isArray(folders)) folders = [];
    const sel = document.getElementById('dl-mgr-folder');
    if (!sel) return;
    const prev = sel.value;
    sel.innerHTML = folders.map((f) => `<option value="fid:${escapeHtml(f.id)}">${escapeHtml(f.label || f.path)}</option>`).join('') +
      '<option value="__pick__">Choose custom folder...</option>';
    if (prev && Array.from(sel.options).some((o) => o.value === prev)) {
      sel.value = prev;
    } else if (folders.length) {
      sel.selectedIndex = 0;
    }
  }

  async function resolveDestination() {
    await populateFolderSelector();
    const sel = document.getElementById('dl-mgr-folder');
    const val = sel?.value || '';
    if (val.startsWith('fid:')) {
      const fid = val.slice(4);
      const folder = folders.find((f) => String(f.id) === fid);
      return { folder_id: fid, dest_dir: folder?.path || null };
    }
    if (val.startsWith('dir:')) {
      return { folder_id: null, dest_dir: val.slice(4) };
    }
    const picked = await invoke('pick_library_folder').catch(() => null);
    if (!picked) return null;
    return { folder_id: null, dest_dir: picked };
  }

  async function enqueueDownload(url, { filename = null, addToLibrary = true, clearInput = false } = {}) {
    const trimmed = String(url || '').trim();
    if (!/^https?:\/\//i.test(trimmed)) {
      toast('Download URL must start with http:// or https://', 'warning');
      return false;
    }
    if (!isAllowedComicFile(trimmed)) {
      openDownloadsPanel();
      const urlEl = document.getElementById('dl-mgr-url');
      if (urlEl) urlEl.value = trimmed;
      toast('Only .cbz, .cbr, .zip, and .pdf downloads are allowed.', 'warning');
      return false;
    }

    const dest = await resolveDestination();
    if (!dest) {
      toast('Choose a destination folder to save the comic.', 'warning');
      return false;
    }

    try {
      const task = await invoke('downloads_enqueue', {
        url: trimmed,
        filename,
        folder_id: dest.folder_id,
        dest_dir: dest.dest_dir,
        add_to_library: addToLibrary,
      });
      if (task?.id) tasksMap.set(String(task.id), task);
      if (clearInput) {
        const urlEl = document.getElementById('dl-mgr-url');
        if (urlEl) urlEl.value = '';
      }
      renderDownloadsList();
      openDownloadsPanel();
      toast('Download queued', 'success');
      return true;
    } catch (err) {
      toast(String(err) || 'Failed to enqueue download.', 'warning');
      return false;
    }
  }

  function updateDownloadsBadge() {
    const badge = document.getElementById('desktop-downloads-badge');
    if (!badge) return;
    let active = 0;
    for (const t of tasksMap.values()) {
      if (t.status === 'queued' || t.status === 'downloading') active += 1;
    }
    badge.textContent = String(active);
    badge.classList.toggle('hidden', active === 0);
  }

  function renderDownloadsList() {
    updateDownloadsBadge();
    const listEl = document.getElementById('dl-mgr-list');
    if (!listEl) return;
    const tasks = Array.from(tasksMap.values()).reverse();
    if (!tasks.length) {
      listEl.innerHTML = PanelEmptyState({
        title: 'No downloads yet',
        message: 'Paste a direct .cbz, .cbr, .zip, or .pdf URL above to download and verify it locally.',
      });
      return;
    }

    listEl.innerHTML = tasks.map((t) => {
      const total = Number(t.total_bytes) || 0;
      const done = Number(t.bytes_downloaded) || 0;
      const pct = total > 0 ? Math.min(100, Math.round((done / total) * 100)) : (t.status === 'completed' ? 100 : 0);
      const statusCls = `is-${t.status || 'queued'}`;
      const tid = escapeHtml(t.id);

      return `
        <article class="download-task-card">
          <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
            <strong style="font-size:13px;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(t.filename || t.url)}</strong>
            <span class="download-status-badge ${statusCls}">${escapeHtml(t.status || 'queued')}</span>
          </div>
          <div class="source-item-url">${escapeHtml(t.dest_path || t.dest_dir || '')}</div>
          <div class="panel-progress-bar"><div class="panel-progress-fill" style="width:${pct}%;"></div></div>
          <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;font-size:11px;color:var(--panel-text-secondary);">
            <span>${formatBytes(done)}${total ? ` / ${formatBytes(total)} (${pct}%)` : ''}</span>
          </div>
          ${t.error ? `<div style="font-size:12px;color:var(--panel-accent);">${escapeHtml(t.error)}</div>` : ''}
          <div class="card-toolbar" style="margin-top:2px;">
            ${(t.status === 'downloading' || t.status === 'queued') ? `<button type="button" class="tool-btn" data-dl-act="pause" data-dl-id="${tid}">Pause</button>` : ''}
            ${t.status === 'paused' ? `<button type="button" class="tool-btn" data-dl-act="resume" data-dl-id="${tid}">Resume</button>` : ''}
            ${t.status === 'failed' ? `<button type="button" class="tool-btn" data-dl-act="retry" data-dl-id="${tid}">Retry</button>` : ''}
            ${(t.status === 'queued' || t.status === 'downloading' || t.status === 'paused') ? `<button type="button" class="tool-btn" data-dl-act="cancel" data-dl-id="${tid}">Cancel</button>` : ''}
            ${t.status === 'completed' ? `<button type="button" class="panel-btn panel-btn--primary" style="min-height:32px;padding:4px 12px;font-size:12px;" data-dl-open="${tid}">Open in Reader</button>` : ''}
          </div>
        </article>
      `;
    }).join('');

    listEl.querySelectorAll('[data-dl-act]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const act = btn.getAttribute('data-dl-act');
        const id = btn.getAttribute('data-dl-id');
        await invoke(`downloads_${act}`, { id }).catch((e) => toast(String(e), 'warning'));
        await refreshDownloadsList();
      });
    });

    listEl.querySelectorAll('[data-dl-open]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const t = tasksMap.get(String(btn.getAttribute('data-dl-open')));
        if (!t) return;
        closeDownloadsPanel();
        if (t.comic_id && window.PanelReader?.openDesktopComic) {
          await window.PanelReader.openDesktopComic(t.comic_id).catch(() => {});
        } else if (t.dest_path && window.PanelReader?.openDesktopPath) {
          await window.PanelReader.openDesktopPath(t.dest_path).catch(() => {});
        }
      });
    });
  }

  async function refreshDownloadsList() {
    const list = await invoke('downloads_list').catch(() => []);
    tasksMap.clear();
    if (Array.isArray(list)) {
      list.forEach((t) => tasksMap.set(String(t.id), t));
    }
    renderDownloadsList();
  }

  function openDownloadsPanel() {
    ensureDownloadsPanel();
    populateFolderSelector();
    refreshDownloadsList();
    const panel = document.getElementById('desktop-downloads-panel');
    if (panel) {
      panel.classList.add('is-open');
      panel.setAttribute('aria-hidden', 'false');
    }
  }

  function closeDownloadsPanel() {
    const panel = document.getElementById('desktop-downloads-panel');
    if (panel) {
      panel.classList.remove('is-open');
      panel.setAttribute('aria-hidden', 'true');
    }
  }

  // Desktop Prefs & System Tray
  function syncDesktopPrefsUI() {
    const trayChk = document.getElementById('desktop-tray-enabled-check');
    const scanChk = document.getElementById('desktop-scan-startup-check');
    const cropChk = document.getElementById('desktop-autocrop-default-check');
    if (trayChk) trayChk.checked = !!desktopPrefs.tray_enabled;
    if (scanChk) scanChk.checked = !!desktopPrefs.scan_on_startup;
    if (cropChk) cropChk.checked = !!desktopPrefs.auto_crop_default;
  }

  function bindDesktopPrefsControls() {
    document.getElementById('desktop-tray-enabled-check')?.addEventListener('change', async (e) => {
      const enabled = !!e.target.checked;
      desktopPrefs = await invoke('set_tray_enabled', { enabled }).catch(() => ({ ...desktopPrefs, tray_enabled: enabled }));
      syncDesktopPrefsUI();
      toast(enabled ? 'System tray icon enabled' : 'System tray icon hidden');
    });

    document.getElementById('desktop-scan-startup-check')?.addEventListener('change', async (e) => {
      const scan_on_startup = !!e.target.checked;
      desktopPrefs = await invoke('set_desktop_prefs', { scan_on_startup }).catch(() => ({ ...desktopPrefs, scan_on_startup }));
      syncDesktopPrefsUI();
      toast('Startup scan preference saved');
    });

    document.getElementById('desktop-autocrop-default-check')?.addEventListener('change', async (e) => {
      const auto_crop_default = !!e.target.checked;
      desktopPrefs = await invoke('set_desktop_prefs', { auto_crop_default }).catch(() => ({ ...desktopPrefs, auto_crop_default }));
      syncDesktopPrefsUI();
      toast('Auto-crop default updated');
    });
  }

  // Listeners
  if (listen) {
    listen('panel://download-progress', (ev) => {
      const task = ev?.payload;
      if (!task || !task.id) return;
      tasksMap.set(String(task.id), task);
      renderDownloadsList();
      if (task.status === 'completed') {
        toast(`Downloaded: ${task.filename || 'Comic'}`, 'success');
      } else if (task.status === 'failed' && task.error) {
        toast(`Download failed: ${task.error}`, 'warning');
      }
    }).catch(() => {});

    listen('panel://tray-action', async (ev) => {
      const action = ev?.payload;
      if (action === 'open-library') {
        if (PanelApp && typeof PanelApp.switchTab === 'function') PanelApp.switchTab('reader');
      } else if (action === 'continue-reading') {
        const res = await invoke('library_query_comics', { section: 'continue', limit: 1, offset: 0 }).catch(() => null);
        const comic = res?.items?.[0];
        if (comic && window.PanelReader?.openDesktopComic) {
          await window.PanelReader.openDesktopComic(comic.id).catch(() => {});
        } else {
          const hist = store?.getReaderHistory?.()?.[0];
          if (hist && window.PanelReader?.openComicById) window.PanelReader.openComicById(hist.id);
          else if (PanelApp && typeof PanelApp.switchTab === 'function') PanelApp.switchTab('reader');
        }
      }
    }).catch(() => {});
  }

  // Init
  ensureSidebarDownloadsButton();
  ensureDownloadsPanel();
  bindDesktopPrefsControls();
  refreshDownloadsList();

  invoke('get_desktop_prefs')
    .then((prefs) => {
      if (prefs && typeof prefs === 'object') {
        desktopPrefs = prefs;
        syncDesktopPrefsUI();
        if (desktopPrefs.scan_on_startup) {
          invoke('library_scan', { folder_id: null }).catch(() => {});
        }
      }
    })
    .catch(() => {});

  async function exportSyncState() {
    return invoke('sync_export_library_state').catch(() => null);
  }

  async function importSyncState(payload) {
    const res = await invoke('sync_import_library_state', { payload }).catch(() => null);
    if (window.PanelDesktopLibrary && typeof window.PanelDesktopLibrary.refresh === 'function') {
      await window.PanelDesktopLibrary.refresh();
    }
    return res;
  }

  const api = {
    openDownloadsPanel,
    closeDownloadsPanel,
    enqueueDownload,
    syncDesktopPrefsUI,
    exportSyncState,
    importSyncState,
  };
  window.PanelDesktop = Object.assign(window.PanelDesktop || {}, api);
  return api;
}
