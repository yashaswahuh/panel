import * as PanelCore from './core/index.js';

const {
  PanelEmptyState,
  escapeHtml,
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
  const startedToastIds = new Set();
  const openWhenDoneIds = new Set();
  const SAVED_DL_DIR_KEY = 'panel_desktop_dl_dir_v1';
  const UPDATE_PREFS_KEY = 'panel_desktop_update_prefs_v1';
  const BLOCKED_EXT_RE = /\.(apk|exe|msi|sh|bat|cmd|js|vbs|ps1|jar|html|htm|php|py|dmg|bin|scr|pkg)([?#].*)?$/i;

  let desktopPrefs = { tray_enabled: false, scan_on_startup: true, auto_crop_default: false };
  let updatePrefs = (() => {
    try {
      const raw = JSON.parse(localStorage.getItem(UPDATE_PREFS_KEY) || '{}') || {};
      return {
        autoCheck: raw.autoCheck !== false,
        includePrerelease: raw.includePrerelease !== false,
      };
    } catch {
      return { autoCheck: true, includePrerelease: true };
    }
  })();
  let latestUpdateInfo = null;
  let updateDownloading = false;
  let defaultDlDir = '';
  let customDlDir = (() => {
    try { return localStorage.getItem(SAVED_DL_DIR_KEY) || ''; } catch { return ''; }
  })();

  function toast(msg, tone = 'default') {
    if (PanelApp && typeof PanelApp.showToast === 'function') PanelApp.showToast(msg, tone);
  }

  function getActiveDownloadDir() {
    return customDlDir || defaultDlDir || 'Downloads/PanelComics';
  }

  function syncDownloadFolderDisplay() {
    const pathEl = document.getElementById('dl-mgr-folder-path');
    const resetBtn = document.getElementById('btn-dl-mgr-reset-dir');
    if (pathEl) pathEl.textContent = getActiveDownloadDir();
    if (resetBtn) resetBtn.classList.toggle('hidden', !customDlDir);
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
          <p class="panel-section-subtitle">Saves comic archives directly &amp; validates file headers</p>
        </div>
        <div style="display:flex;align-items:center;gap:6px;">
          <button type="button" id="btn-dl-mgr-clear" class="panel-section-action">Clear Done</button>
          <button type="button" id="btn-dl-mgr-close" class="panel-section-action" aria-label="Close downloads panel">✕</button>
        </div>
      </div>

      <div class="dl-mgr-folder-bar" style="padding:10px 16px;border-bottom:1px solid var(--panel-outline-subtle);display:flex;align-items:center;justify-content:space-between;gap:8px;">
        <div style="min-width:0;flex:1;">
          <div style="font-size:11px;color:var(--panel-text-secondary);text-transform:uppercase;letter-spacing:0.04em;">Download Folder</div>
          <div id="dl-mgr-folder-path" class="source-item-url" style="margin-top:2px;"></div>
        </div>
        <div style="display:flex;align-items:center;gap:6px;flex-shrink:0;">
          <button type="button" id="btn-dl-mgr-change-dir" class="tool-btn">Change Folder</button>
          <button type="button" id="btn-dl-mgr-reset-dir" class="tool-btn hidden">Reset Default</button>
        </div>
      </div>

      <form id="dl-mgr-form" class="dl-mgr-form">
        <input id="dl-mgr-url" type="url" class="search-input" style="padding-left:14px;" placeholder="https://example.com/issue.cbz" required />
        <div style="display:flex;gap:8px;align-items:center;justify-content:space-between;flex-wrap:wrap;">
          <label class="inline-check-label">
            <input id="dl-mgr-add-lib" type="checkbox" class="a11y-check" checked />
            <span>Add to library when done</span>
          </label>
          <button type="submit" class="panel-btn panel-btn--primary" style="min-height:38px;">Download</button>
        </div>
      </form>

      <div id="dl-mgr-list" class="dl-mgr-list"></div>
    `;
    document.body.appendChild(panel);
    syncDownloadFolderDisplay();

    document.getElementById('btn-dl-mgr-close')?.addEventListener('click', closeDownloadsPanel);
    document.addEventListener('pointerdown', (e) => {
      const p = document.getElementById('desktop-downloads-panel');
      if (!p || !p.classList.contains('is-open')) return;
      if (e.target.closest('#desktop-downloads-panel, #btn-desktop-downloads, [data-open-dl-mgr]')) return;
      closeDownloadsPanel();
    });
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && panel.classList.contains('is-open')) {
        closeDownloadsPanel();
      }
    });

    document.getElementById('btn-dl-mgr-clear')?.addEventListener('click', async () => {
      await invoke('downloads_clear_completed').catch(() => {});
      await refreshDownloadsList();
    });

    document.getElementById('btn-dl-mgr-change-dir')?.addEventListener('click', async () => {
      const picked = await invoke('pick_library_folder').catch(() => null);
      if (!picked) return;
      customDlDir = picked;
      try { localStorage.setItem(SAVED_DL_DIR_KEY, picked); } catch {}
      syncDownloadFolderDisplay();
      toast('Download folder updated');
    });

    document.getElementById('btn-dl-mgr-reset-dir')?.addEventListener('click', () => {
      customDlDir = '';
      try { localStorage.removeItem(SAVED_DL_DIR_KEY); } catch {}
      syncDownloadFolderDisplay();
      toast('Using default Downloads/PanelComics folder');
    });

    document.getElementById('dl-mgr-form')?.addEventListener('submit', async (e) => {
      e.preventDefault();
      const urlInput = document.getElementById('dl-mgr-url');
      const url = urlInput?.value.trim() || '';
      const addToLib = !!document.getElementById('dl-mgr-add-lib')?.checked;
      await enqueueDownload(url, { addToLibrary: addToLib, clearInput: true });
    });
  }

  async function enqueueDownload(
    url,
    {
      title = null,
      allowExtensionless = false,
      addToLibrary = true,
      openWhenDone = false,
      clearInput = false,
    } = {},
  ) {
    const trimmed = String(url || '').trim();
    if (!/^https?:\/\//i.test(trimmed)) {
      toast('Download URL must start with http:// or https://', 'warning');
      return false;
    }
    if (!allowExtensionless && BLOCKED_EXT_RE.test(trimmed)) {
      toast('Blocked unsafe file type. Only comic archives (.cbz, .cbr, .zip, .pdf, etc.) are allowed.', 'warning');
      return false;
    }

    try {
      const task = await invoke('downloads_enqueue', {
        url: trimmed,
        title: title ? String(title).trim() : null,
        allow_extensionless: !!allowExtensionless,
        folder_id: null,
        dest_dir: customDlDir || null,
        add_to_library: !!addToLibrary,
      });
      if (task?.id) {
        const idStr = String(task.id);
        tasksMap.set(idStr, task);
        if (openWhenDone) openWhenDoneIds.add(idStr);
      }
      if (clearInput) {
        const urlEl = document.getElementById('dl-mgr-url');
        if (urlEl) urlEl.value = '';
      }
      renderDownloadsList();
      return true;
    } catch (err) {
      toast(String(err) || 'Failed to enqueue download.', 'warning');
      return false;
    }
  }

  function updateDownloadsBadge() {
    const badge = document.getElementById('desktop-downloads-badge');
    const activeTasks = [];
    for (const t of tasksMap.values()) {
      if (t.status === 'queued' || t.status === 'downloading') activeTasks.push(t);
    }
    if (badge) {
      badge.textContent = String(activeTasks.length);
      badge.classList.toggle('hidden', activeTasks.length === 0);
    }
    let banner = document.getElementById('desktop-dl-banner');
    if (!activeTasks.length) {
      banner?.classList.add('hidden');
      return;
    }
    if (!banner) {
      banner = document.createElement('button');
      banner.id = 'desktop-dl-banner';
      banner.type = 'button';
      banner.className = 'desktop-dl-banner';
      banner.setAttribute('aria-live', 'polite');
      banner.addEventListener('click', () => openDownloadsPanel());
      document.body.appendChild(banner);
    }
    const lead = activeTasks[activeTasks.length - 1];
    const total = Number(lead.total_bytes) || 0;
    const done = Number(lead.bytes_downloaded) || 0;
    const pct = typeof lead.progress === 'number' && total > 0
      ? lead.progress
      : (total > 0 ? Math.min(100, Math.round((done / total) * 100)) : 0);
    const displayName = lead.title || lead.filename || 'Comic';
    const label = lead.status === 'queued'
      ? `Starting download: ${displayName}…`
      : `Downloading ${displayName}${total > 0 ? ` · ${pct}%` : ` · ${formatBytes(done)}`}`;
    const extra = activeTasks.length > 1 ? ` (+${activeTasks.length - 1})` : '';
    banner.innerHTML = `
      <div class="desktop-dl-banner-row">
        <span class="desktop-dl-dot" aria-hidden="true"></span>
        <span class="desktop-dl-banner-text">${escapeHtml(label + extra)}</span>
      </div>
      <div class="desktop-dl-banner-bar"><div class="desktop-dl-banner-fill" style="width:${total > 0 ? pct : 35}%;"></div></div>
    `;
    banner.classList.remove('hidden');
  }

  function renderDownloadsList() {
    updateDownloadsBadge();
    const listEl = document.getElementById('dl-mgr-list');
    if (!listEl) return;
    const tasks = Array.from(tasksMap.values());
    if (!tasks.length) {
      listEl.innerHTML = PanelEmptyState({
        title: 'No downloads yet',
        message: 'Click a comic source or paste a direct comic archive URL above to download.',
      });
      return;
    }

    listEl.innerHTML = tasks.map((t) => {
      const total = Number(t.total_bytes) || 0;
      const done = Number(t.bytes_downloaded) || 0;
      const pct = t.status === 'completed'
        ? 100
        : (typeof t.progress === 'number' && total > 0
          ? t.progress
          : (total > 0 ? Math.min(100, Math.round((done / total) * 100)) : 0));
      const statusCls = `is-${t.status || 'queued'}`;
      const tid = escapeHtml(t.id);
      const heading = t.title || t.filename || t.url;
      const isFinished = t.status === 'completed' || t.status === 'failed' || t.status === 'cancelled';

      return `
        <article class="download-task-card">
          <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
            <strong style="font-size:13px;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(heading)}</strong>
            <span class="download-status-badge ${statusCls}">${escapeHtml(t.status || 'queued')}</span>
          </div>
          ${t.filename && t.filename !== heading ? `<div style="font-size:11px;color:var(--panel-text-secondary);">${escapeHtml(t.filename)}</div>` : ''}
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
            ${(t.status === 'queued' || t.status === 'downloading' || t.status === 'paused') ? `<button type="button" class="tool-btn ${openWhenDoneIds.has(String(t.id)) ? 'is-active' : ''}" data-dl-autoopen="${tid}">${openWhenDoneIds.has(String(t.id)) ? '✓ Open when done' : 'Open when done'}</button>` : ''}
            ${t.status === 'completed' ? `<button type="button" class="panel-btn panel-btn--primary" style="min-height:32px;padding:4px 12px;font-size:12px;" data-dl-open="${tid}">Open in Reader</button>` : ''}
            ${t.status === 'completed' ? `<button type="button" class="tool-btn" data-dl-folder="${tid}">Show in Folder</button>` : ''}
            ${isFinished ? `<button type="button" class="tool-btn" data-dl-act="remove" data-dl-id="${tid}">Remove</button>` : ''}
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

    listEl.querySelectorAll('[data-dl-autoopen]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const id = String(btn.getAttribute('data-dl-autoopen'));
        if (openWhenDoneIds.has(id)) openWhenDoneIds.delete(id);
        else openWhenDoneIds.add(id);
        renderDownloadsList();
      });
    });

    listEl.querySelectorAll('[data-dl-folder]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const id = String(btn.getAttribute('data-dl-folder'));
        await invoke('downloads_show_in_folder', { id }).catch((e) => toast(String(e), 'warning'));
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
    syncDownloadFolderDisplay();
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

  function saveUpdatePrefs() {
    try { localStorage.setItem(UPDATE_PREFS_KEY, JSON.stringify(updatePrefs)); } catch {}
  }

  function renderUpdateUI(info, errorMsg = null) {
    const statusEl = document.getElementById('desktop-update-status');
    const hubSub = document.getElementById('settings-hub-updates-sub');
    const card = document.getElementById('desktop-update-card');
    const cardTitle = document.getElementById('desktop-update-card-title');
    const cardSub = document.getElementById('desktop-update-card-sub');
    const cardBadge = document.getElementById('desktop-update-badge');
    const cardLog = document.getElementById('desktop-update-changelog');

    if (errorMsg) {
      if (statusEl) statusEl.textContent = `Update check failed: ${errorMsg}`;
      return;
    }
    if (!info) return;

    if (info.available) {
      if (statusEl) statusEl.textContent = `Update available: ${info.tag_name} (current: v${info.current_version})`;
      if (hubSub) hubSub.textContent = `Update available: ${info.tag_name}`;
      if (card) card.classList.remove('hidden');
      if (cardTitle) cardTitle.textContent = info.title || info.tag_name;
      if (cardSub) cardSub.textContent = `v${info.current_version} -> v${info.latest_version}${info.asset_name ? ` · ${info.asset_name}` : ''}`;
      if (cardBadge) cardBadge.classList.toggle('hidden', !info.is_prerelease);
      if (cardLog) cardLog.textContent = info.changelog || 'No changelog provided.';
    } else {
      if (statusEl) statusEl.textContent = `Up to date · Panel v${info.current_version}`;
      if (hubSub) hubSub.textContent = `Up to date · v${info.current_version}`;
      if (card) card.classList.add('hidden');
    }
  }

  function openUpdateModal(info) {
    if (!info || !info.available) return;
    const modal = document.getElementById('desktop-update-modal');
    if (!modal) return;
    const titleEl = document.getElementById('desktop-update-modal-title');
    const subEl = document.getElementById('desktop-update-modal-sub');
    const badgeEl = document.getElementById('desktop-update-modal-badge');
    const logEl = document.getElementById('desktop-update-modal-changelog');
    if (titleEl) titleEl.textContent = info.title || `Panel ${info.tag_name}`;
    if (subEl) subEl.textContent = `v${info.current_version} -> v${info.latest_version}${info.asset_size ? ` · ${formatBytes(info.asset_size)}` : ''}`;
    if (badgeEl) badgeEl.classList.toggle('hidden', !info.is_prerelease);
    if (logEl) logEl.textContent = info.changelog || 'No changelog provided.';
    modal.classList.remove('hidden');
  }

  function closeUpdateModal() {
    document.getElementById('desktop-update-modal')?.classList.add('hidden');
  }

  function setUpdateDownloadProgress({ status, progress = 0, bytes_downloaded = 0, total_bytes = null, error = null }) {
    const wraps = [
      document.getElementById('desktop-update-progress-wrap'),
      document.getElementById('desktop-update-modal-progress-wrap'),
    ];
    const fills = [
      document.getElementById('desktop-update-progress-fill'),
      document.getElementById('desktop-update-modal-progress-fill'),
    ];
    const texts = [
      document.getElementById('desktop-update-progress-text'),
      document.getElementById('desktop-update-modal-progress-text'),
    ];
    const btns = [
      document.getElementById('btn-desktop-install-update'),
      document.getElementById('btn-update-modal-download'),
    ];

    wraps.forEach((w) => w?.classList.remove('hidden'));
    fills.forEach((f) => { if (f) f.style.width = `${progress}%`; });

    let msg = `Downloading update... ${progress}%`;
    if (total_bytes) msg = `Downloading... ${formatBytes(bytes_downloaded)} / ${formatBytes(total_bytes)} (${progress}%)`;
    if (status === 'completed') msg = 'Download complete. Launching installer...';
    if (status === 'failed') msg = `Download failed: ${error || 'Unknown error'}`;
    texts.forEach((t) => { if (t) t.textContent = msg; });

    const busy = status === 'downloading';
    updateDownloading = busy;
    btns.forEach((b) => {
      if (!b) return;
      b.disabled = busy;
      b.textContent = busy ? `Downloading (${progress}%)...` : (b.id === 'btn-update-modal-download' ? 'Download' : 'Download & Install');
    });
  }

  async function startUpdateDownload() {
    if (!latestUpdateInfo || !latestUpdateInfo.asset_url || updateDownloading) return;
    setUpdateDownloadProgress({ status: 'downloading', progress: 0 });
    try {
      await invoke('updates_download_and_install', {
        url: latestUpdateInfo.asset_url,
        filename: latestUpdateInfo.asset_name || 'Panel-update-installer.exe',
      });
      toast('Installer launched. Follow prompts to finish updating.', 'success');
    } catch (err) {
      setUpdateDownloadProgress({ status: 'failed', error: String(err) });
      toast(String(err) || 'Update download failed.', 'warning');
    }
  }

  async function checkForDesktopUpdates({ showModal = false, notifyUpToDate = false } = {}) {
    const checkBtn = document.getElementById('btn-desktop-check-updates');
    if (checkBtn) {
      checkBtn.disabled = true;
      checkBtn.textContent = 'Checking...';
    }
    try {
      const info = await invoke('updates_check', { include_prerelease: !!updatePrefs.includePrerelease });
      latestUpdateInfo = info;
      renderUpdateUI(info);
      if (info?.available) {
        if (showModal) openUpdateModal(info);
      } else if (notifyUpToDate) {
        toast(`Panel v${info?.current_version || '0.3.2'} is up to date.`, 'success');
      }
      return info;
    } catch (err) {
      renderUpdateUI(null, String(err));
      if (notifyUpToDate) toast(`Could not check for updates: ${String(err)}`, 'warning');
      return null;
    } finally {
      if (checkBtn) {
        checkBtn.disabled = false;
        checkBtn.textContent = 'Check for Updates';
      }
    }
  }

  function bindUpdateControls() {
    const autoChk = document.getElementById('desktop-update-auto-check');
    const preChk = document.getElementById('desktop-update-pre-check');
    if (autoChk) {
      autoChk.checked = !!updatePrefs.autoCheck;
      autoChk.addEventListener('change', (e) => {
        updatePrefs.autoCheck = !!e.target.checked;
        saveUpdatePrefs();
        toast(updatePrefs.autoCheck ? 'Auto update check enabled' : 'Auto update check disabled');
      });
    }
    if (preChk) {
      preChk.checked = !!updatePrefs.includePrerelease;
      preChk.addEventListener('change', (e) => {
        updatePrefs.includePrerelease = !!e.target.checked;
        saveUpdatePrefs();
        checkForDesktopUpdates({ showModal: false, notifyUpToDate: false });
      });
    }
    document.getElementById('btn-desktop-check-updates')?.addEventListener('click', () => {
      checkForDesktopUpdates({ showModal: false, notifyUpToDate: true });
    });
    document.getElementById('btn-desktop-install-update')?.addEventListener('click', () => startUpdateDownload());
    document.getElementById('btn-update-modal-download')?.addEventListener('click', () => startUpdateDownload());
    document.getElementById('btn-update-modal-later')?.addEventListener('click', () => closeUpdateModal());
  }

  if (listen) {
    listen('panel://download-progress', (ev) => {
      const task = ev?.payload;
      if (!task || !task.id) return;
      const idStr = String(task.id);
      tasksMap.set(idStr, task);
      renderDownloadsList();
      if (task.status === 'downloading' && !startedToastIds.has(idStr)) {
        startedToastIds.add(idStr);
        toast(`Download started: ${task.title || task.filename || 'Comic'}`);
      } else if (task.status === 'completed') {
        startedToastIds.delete(idStr);
        toast(`Downloaded: ${task.filename || task.title || 'Comic'}`, 'success');
        if (openWhenDoneIds.has(idStr)) {
          openWhenDoneIds.delete(idStr);
          closeDownloadsPanel();
          if (task.comic_id && window.PanelReader?.openDesktopComic) {
            window.PanelReader.openDesktopComic(task.comic_id).catch(() => {});
          } else if (task.dest_path && window.PanelReader?.openDesktopPath) {
            window.PanelReader.openDesktopPath(task.dest_path).catch(() => {});
          }
        }
      } else if (task.status === 'failed' && task.error) {
        startedToastIds.delete(idStr);
        toast(`Download failed: ${task.error}`, 'warning');
      }
    }).catch(() => {});

    listen('panel://download-removed', (ev) => {
      const idStr = String(ev?.payload || '');
      if (idStr) {
        tasksMap.delete(idStr);
        openWhenDoneIds.delete(idStr);
        renderDownloadsList();
      }
    }).catch(() => {});

    listen('panel://update-progress', (ev) => {
      if (ev?.payload) setUpdateDownloadProgress(ev.payload);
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

  function ensureDesktopTitlebar() {
    if (document.getElementById('desktop-titlebar')) return;
    document.documentElement.classList.add('is-desktop-frameless');

    const bar = document.createElement('header');
    bar.id = 'desktop-titlebar';
    bar.className = 'desktop-titlebar';
    bar.innerHTML = `
      <div class="desktop-titlebar-drag" data-tauri-drag-region>
        <div class="desktop-titlebar-brand" data-tauri-drag-region>
          <img src="favicon.png" alt="" width="16" height="16" class="desktop-titlebar-logo" aria-hidden="true" data-tauri-drag-region />
          <span class="desktop-titlebar-title" data-tauri-drag-region>Panel</span>
        </div>
      </div>
      <div class="desktop-window-controls" role="group" aria-label="Window controls">
        <button type="button" id="btn-win-min" class="win-ctrl-btn" aria-label="Minimize window" title="Minimize">
          <svg width="12" height="12" viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="1.35" stroke-linecap="round" aria-hidden="true"><line x1="2" y1="6.5" x2="10" y2="6.5"/></svg>
        </button>
        <button type="button" id="btn-win-max" class="win-ctrl-btn" aria-label="Maximize window" title="Maximize">
          <svg class="win-icon-max" width="12" height="12" viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="1.3" stroke-linejoin="round" aria-hidden="true"><rect x="2" y="2" width="8" height="8" rx="1.5"/></svg>
          <svg class="win-icon-restore hidden" width="12" height="12" viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="1.25" stroke-linejoin="round" aria-hidden="true"><rect x="2" y="3.5" width="6.5" height="6.5" rx="1.2"/><path d="M4 3.5V2.7c0-.7.5-1.2 1.2-1.2h4.1c.7 0 1.2.5 1.2 1.2v4.1c0 .7-.5 1.2-1.2 1.2H8.5"/></svg>
        </button>
        <button type="button" id="btn-win-close" class="win-ctrl-btn win-ctrl-close" aria-label="Close window" title="Close">
          <svg width="12" height="12" viewBox="0 0 12 12" fill="none" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" aria-hidden="true"><line x1="2.5" y1="2.5" x2="9.5" y2="9.5"/><line x1="9.5" y1="2.5" x2="2.5" y2="9.5"/></svg>
        </button>
      </div>
    `;
    document.body.prepend(bar);

    const maxBtn = bar.querySelector('#btn-win-max');
    const iconMax = bar.querySelector('.win-icon-max');
    const iconRestore = bar.querySelector('.win-icon-restore');
    function syncMaxState(isMax) {
      const maximized = Boolean(isMax);
      iconMax?.classList.toggle('hidden', maximized);
      iconRestore?.classList.toggle('hidden', !maximized);
      if (maxBtn) {
        maxBtn.setAttribute('aria-label', maximized ? 'Restore window' : 'Maximize window');
        maxBtn.setAttribute('title', maximized ? 'Restore' : 'Maximize');
      }
    }

    bar.querySelector('#btn-win-min')?.addEventListener('click', () => {
      invoke('window_minimize').catch(() => {});
    });
    maxBtn?.addEventListener('click', () => {
      invoke('window_toggle_maximize').then(syncMaxState).catch(() => {});
    });
    bar.querySelector('#btn-win-close')?.addEventListener('click', () => {
      invoke('window_close').catch(() => {});
    });
    bar.querySelector('.desktop-titlebar-drag')?.addEventListener('dblclick', () => {
      invoke('window_toggle_maximize').then(syncMaxState).catch(() => {});
    });

    invoke('window_is_maximized').then(syncMaxState).catch(() => {});
    if (listen) {
      listen('panel://window-maximized', (ev) => syncMaxState(ev?.payload)).catch(() => {});
    }
  }

  ensureDesktopTitlebar();
  ensureSidebarDownloadsButton();
  ensureDownloadsPanel();
  bindDesktopPrefsControls();
  bindUpdateControls();
  refreshDownloadsList();

  if (updatePrefs.autoCheck) {
    setTimeout(() => {
      checkForDesktopUpdates({ showModal: true, notifyUpToDate: false });
    }, 1500);
  }

  invoke('downloads_get_default_dir')
    .then((dir) => {
      if (dir && typeof dir === 'string') {
        defaultDlDir = dir;
        syncDownloadFolderDisplay();
      }
    })
    .catch(() => {});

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
