(function () {
  const HISTORY_KEY = 'panel_reader_history_v1';
  const CUSTOM_LISTS_KEY = 'panel_custom_lists_v1';
  const READER_PREFS_KEY = 'panel_reader_prefs_v1';
  const SERIES_PREFS_KEY = 'panel_series_prefs_v1';
  const SHORTCUTS_KEY = 'panel_reader_shortcuts_v1';
  const READING_DATES_KEY = 'reading_activity_dates_v1';

  const IDB_NAME = 'panel_idb_v1';
  const IDB_VERSION = 1;
  const IDB_STORES = Object.freeze({
    progress: 'progress',
    archives: 'archives',
    thumbnails: 'thumbnails',
    handles: 'handles',
  });

  const ALLOWED_EXT_FALLBACK_RE = /\.(cbz|cbr|zip|pdf)$/i;
  const READING_MODES = ['ltr', 'rtl', 'double', 'vertical'];
  const FIT_MODES = ['fit-screen', 'fit-width', 'fit-height', 'original'];
  const BG_THEMES = ['black', 'charcoal', 'paper'];
  const HUD_IDLE_MS = 3500;
  const MAX_DIR_DEPTH = 5;

  const DEFAULT_SHORTCUTS = Object.freeze({
    next: 'ArrowRight',
    prev: 'ArrowLeft',
    fullscreen: 'f',
    mode: 'm',
    grid: 'g',
    info: 'i',
    bookmark: 'b',
    magnifier: 'z',
    filters: 'e',
    nextIssue: ']',
    prevIssue: '[',
    zoomIn: '=',
    zoomOut: '-',
    zoomReset: '0',
    help: '?',
  });

  const SHORTCUT_LABELS = Object.freeze({
    next: 'Next Page',
    prev: 'Previous Page',
    fullscreen: 'Toggle Fullscreen',
    mode: 'Cycle Reading Mode',
    grid: 'All Pages Grid',
    info: 'Info & Bookmarks Panel',
    bookmark: 'Bookmark Current Page',
    magnifier: 'Magnifier Loupe',
    filters: 'Image Filters Panel',
    nextIssue: 'Next Issue in Series',
    prevIssue: 'Previous Issue in Series',
    zoomIn: 'Zoom In',
    zoomOut: 'Zoom Out',
    zoomReset: 'Reset Zoom',
    help: 'Shortcuts Cheat Sheet',
  });

  function defaultFilters() {
    return {
      brightness: 100,
      contrast: 100,
      gamma: 1.0,
      sharpen: false,
      autoCrop: false,
      invert: false,
      grayscale: false,
    };
  }

  function core() {
    return (typeof globalThis !== 'undefined' && globalThis.PanelCore) ? globalThis.PanelCore : {};
  }

  function isDesktopRuntime() {
    return typeof window !== 'undefined' && !!window.__TAURI_INTERNALS__;
  }

  function getTauriInvoke() {
    if (!isDesktopRuntime()) return null;
    if (window.__TAURI__?.core?.invoke) return window.__TAURI__.core.invoke;
    if (typeof window.__TAURI_INTERNALS__?.invoke === 'function') return window.__TAURI_INTERNALS__.invoke;
    return null;
  }

  let cachedAssetOrigin = null;
  async function getAssetOrigin() {
    if (cachedAssetOrigin) return cachedAssetOrigin;
    const invoke = getTauriInvoke();
    if (invoke) {
      try {
        const origin = await invoke('get_asset_origin');
        if (typeof origin === 'string' && origin) {
          cachedAssetOrigin = origin;
          return origin;
        }
      } catch {}
    }
    cachedAssetOrigin = 'http://panel-asset.localhost';
    return cachedAssetOrigin;
  }

  function escapeHtml(str) {
    if (typeof core().escapeHtml === 'function') return core().escapeHtml(str);
    return String(str == null ? '' : str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function showToast(msg, tone) {
    if (window.PanelApp && typeof window.PanelApp.showToast === 'function') {
      window.PanelApp.showToast(msg, tone);
    }
  }

  function setStatus(msg) {
    const el = document.getElementById('reader-status');
    if (el) el.textContent = msg || '';
  }

  function refreshLibraryUI() {
    if (window.PanelReader && typeof window.PanelReader.renderLibrary === 'function') {
      window.PanelReader.renderLibrary();
    } else {
      renderLibrary();
    }
  }

  function emitDesktopProgressUpdate(sess) {
    if (typeof window === 'undefined' || typeof window.dispatchEvent !== 'function') return;
    try {
      window.dispatchEvent(new CustomEvent('panel-reader-progress-updated', {
        detail: {
          comicId: sess?.comicId ?? null,
          id: sess?.id ?? null,
          currentPage: sess?.state?.page ?? 0,
          totalPages: sess?.totalPages ?? (sess?.pages?.length || 0),
        },
      }));
    } catch {}
  }

  // --- IndexedDB Persistence (panel_idb_v1) ---
  let idbPromise = null;
  const cachedArchiveIds = new Set();

  function openIdb() {
    if (idbPromise) return idbPromise;
    idbPromise = new Promise((resolve) => {
      if (typeof indexedDB === 'undefined') {
        resolve(null);
        return;
      }
      try {
        const req = indexedDB.open(IDB_NAME, IDB_VERSION);
        req.onupgradeneeded = (event) => {
          const db = event.target.result;
          Object.values(IDB_STORES).forEach((name) => {
            if (!db.objectStoreNames.contains(name)) {
              db.createObjectStore(name, { keyPath: 'id' });
            }
          });
        };
        req.onsuccess = () => resolve(req.result);
        req.onerror = () => resolve(null);
        req.onblocked = () => resolve(null);
      } catch {
        resolve(null);
      }
    });
    return idbPromise;
  }

  async function idbOp(storeName, mode, fn) {
    const db = await openIdb();
    if (!db) return null;
    return new Promise((resolve) => {
      try {
        const tx = db.transaction(storeName, mode);
        const store = tx.objectStore(storeName);
        const req = fn(store);
        req.onsuccess = () => resolve(req.result ?? null);
        req.onerror = () => resolve(null);
      } catch {
        resolve(null);
      }
    });
  }

  const idbGet = (storeName, id) => idbOp(storeName, 'readonly', (s) => s.get(id));
  const idbPut = (storeName, record) => idbOp(storeName, 'readwrite', (s) => s.put(record));
  const idbDelete = (storeName, id) => idbOp(storeName, 'readwrite', (s) => s.delete(id));
  const idbGetAllKeys = (storeName) => idbOp(storeName, 'readonly', (s) => s.getAllKeys());

  async function syncCachedArchiveIndex() {
    const keys = await idbGetAllKeys(IDB_STORES.archives);
    cachedArchiveIds.clear();
    if (Array.isArray(keys)) {
      keys.forEach((k) => cachedArchiveIds.add(String(k)));
    }
  }

  // --- localStorage Helpers ---
  function loadHistory() {
    if (typeof core().createProgressStore === 'function') {
      try {
        return core().createProgressStore().getReaderHistory();
      } catch {}
    }
    try {
      const arr = JSON.parse(localStorage.getItem(HISTORY_KEY) || '[]');
      return Array.isArray(arr) ? arr : [];
    } catch {
      return [];
    }
  }

  function saveHistory(list) {
    try {
      localStorage.setItem(HISTORY_KEY, JSON.stringify((Array.isArray(list) ? list : []).slice(0, 100)));
    } catch {}
  }

  function upsertHistory(entry) {
    const list = loadHistory().filter((h) => h.id !== entry.id);
    list.unshift(entry);
    saveHistory(list);
    refreshLibraryUI();
  }

  function loadReaderPrefs() {
    try {
      const raw = JSON.parse(localStorage.getItem(READER_PREFS_KEY) || '{}');
      return {
        mode: READING_MODES.includes(raw.mode) ? raw.mode : 'ltr',
        fit: FIT_MODES.includes(raw.fit) ? raw.fit : 'fit-screen',
        bg: BG_THEMES.includes(raw.bg) ? raw.bg : 'charcoal',
        dim: Number.isFinite(Number(raw.dim)) ? Math.max(0, Math.min(0.7, Number(raw.dim))) : 0,
        pageTurnAnim: !!raw.pageTurnAnim,
      };
    } catch {
      return { mode: 'ltr', fit: 'fit-screen', bg: 'charcoal', dim: 0, pageTurnAnim: false };
    }
  }

  function saveReaderPrefs(stateObj) {
    try {
      localStorage.setItem(READER_PREFS_KEY, JSON.stringify({
        mode: stateObj.mode,
        fit: stateObj.fit,
        bg: stateObj.bg,
        dim: stateObj.dim,
        pageTurnAnim: !!uiState.pageTurnAnim,
      }));
    } catch {}
  }

  function loadSeriesPrefsMap() {
    try {
      const raw = JSON.parse(localStorage.getItem(SERIES_PREFS_KEY) || '{}');
      return raw && typeof raw === 'object' ? raw : {};
    } catch {
      return {};
    }
  }

  function getSeriesKeyForSession(sess) {
    if (!sess) return '';
    const base = sess.series || sess.comicInfo?.series || '';
    return String(base || '').trim().toLowerCase();
  }

  function getLocalSeriesPrefs(seriesKey) {
    if (!seriesKey) return null;
    const map = loadSeriesPrefsMap();
    return map[seriesKey] || null;
  }

  async function saveSeriesPrefs(sess) {
    const key = getSeriesKeyForSession(sess);
    if (!key) return;
    const st = sess.state;
    const map = loadSeriesPrefsMap();
    map[key] = { mode: st.mode, fit: st.fit, bg: st.bg, updatedAt: Date.now() };
    try {
      localStorage.setItem(SERIES_PREFS_KEY, JSON.stringify(map));
    } catch {}

    const invoke = getTauriInvoke();
    if (invoke && sess.isDesktop) {
      invoke('reader_set_series_prefs', {
        series_key: key,
        mode: st.mode,
        fit: st.fit,
        bg: st.bg,
      }).catch(() => {});
    }
  }

  function getShortcuts() {
    try {
      const raw = JSON.parse(localStorage.getItem(SHORTCUTS_KEY) || '{}');
      if (raw && typeof raw === 'object') {
        const merged = { ...DEFAULT_SHORTCUTS };
        for (const k of Object.keys(DEFAULT_SHORTCUTS)) {
          if (typeof raw[k] === 'string' && raw[k].length > 0) merged[k] = raw[k];
        }
        return merged;
      }
    } catch {}
    return { ...DEFAULT_SHORTCUTS };
  }

  function setShortcuts(map) {
    const merged = { ...DEFAULT_SHORTCUTS };
    if (map && typeof map === 'object') {
      for (const k of Object.keys(DEFAULT_SHORTCUTS)) {
        if (typeof map[k] === 'string' && map[k].length > 0) merged[k] = map[k];
      }
    }
    try {
      localStorage.setItem(SHORTCUTS_KEY, JSON.stringify(merged));
    } catch {}
    if (uiState.shortcutsOpen) renderShortcutsDialog();
    return merged;
  }

  function resetShortcuts() {
    try {
      localStorage.removeItem(SHORTCUTS_KEY);
    } catch {}
    if (uiState.shortcutsOpen) renderShortcutsDialog();
    return { ...DEFAULT_SHORTCUTS };
  }

  function recordReadingActivityDay() {
    try {
      const today = new Date().toISOString().slice(0, 10);
      const arr = JSON.parse(localStorage.getItem(READING_DATES_KEY) || '[]');
      const list = Array.isArray(arr) ? arr : [];
      if (!list.includes(today)) {
        list.push(today);
        localStorage.setItem(READING_DATES_KEY, JSON.stringify(list.slice(-365)));
      }
    } catch {}
  }

  function getCustomLists() {
    try {
      const arr = JSON.parse(localStorage.getItem(CUSTOM_LISTS_KEY) || '[]');
      return Array.isArray(arr) ? arr : [];
    } catch {
      return [];
    }
  }

  function setCustomLists(lists) {
    try {
      localStorage.setItem(CUSTOM_LISTS_KEY, JSON.stringify(Array.isArray(lists) ? lists : []));
    } catch {}
    renderLists();
    if (window.PanelApp && window.PanelApp.refreshSync) window.PanelApp.refreshSync();
  }

  // --- Strict File Validation ---
  async function validateSelectedComicFile(file) {
    if (!file || typeof file.name !== 'string') {
      return { valid: false, reason: 'Invalid file selection.' };
    }
    if (file.size === 0) {
      return { valid: false, reason: `"${file.name}" is empty (0 bytes).` };
    }

    let headBytes = null;
    try {
      const headBuf = await file.slice(0, 16).arrayBuffer();
      headBytes = new Uint8Array(headBuf);
    } catch {
      return { valid: false, reason: `Could not read header bytes from "${file.name}".` };
    }

    if (typeof core().validateComicFile === 'function') {
      return core().validateComicFile({
        name: file.name,
        mimeType: file.type || '',
        bytes: headBytes,
      });
    }

    if (!ALLOWED_EXT_FALLBACK_RE.test(file.name)) {
      return {
        valid: false,
        reason: 'Unsupported file type. Only .cbz, .cbr, .zip, and .pdf comic files are allowed.',
      };
    }
    const ext = file.name.split('.').pop().toLowerCase();
    return {
      valid: true,
      ext,
      format: ext === 'pdf' ? 'pdf' : ext === 'cbr' ? 'rar' : 'zip',
      sanitizedName: file.name,
      reason: null,
    };
  }

  function getExtension(name) {
    if (typeof core().extractFileExtension === 'function') return core().extractFileExtension(name);
    const base = String(name || '').split('/').pop().split('\\').pop() || '';
    const idx = base.lastIndexOf('.');
    return idx > 0 ? base.slice(idx + 1).toLowerCase() : '';
  }

  function deriveTitleFromFile(fileName, comicInfo) {
    if (comicInfo && comicInfo.series) {
      const num = comicInfo.number != null ? ` #${comicInfo.number}` : '';
      return `${comicInfo.series}${num}`;
    }
    if (typeof core().cleanComicFileName === 'function') {
      return core().cleanComicFileName(fileName) || fileName.replace(/\.[^.]+$/, '');
    }
    return String(fileName || 'Comic').replace(/\.[^.]+$/, '');
  }

  function findMatchedMilestoneId(fileName, comicInfo) {
    if (typeof core().matchAgainstCatalog !== 'function' || !window.MARVEL_CATALOG) return null;
    try {
      const match = core().matchAgainstCatalog(
        { filename: fileName, comicInfo },
        window.MARVEL_CATALOG
      );
      return match && match.item ? match.item.id : null;
    } catch {
      return null;
    }
  }

  // --- Archive Extraction via Web Worker + Fallback ---
  let archiveWorker = null;
  let workerReqCounter = 0;
  const pendingWorkerReqs = new Map();

  function failPendingWorkerRequests(reason) {
    for (const [id, pending] of pendingWorkerReqs.entries()) {
      pendingWorkerReqs.delete(id);
      pending.reject(new Error(reason));
    }
  }

  function getArchiveWorker() {
    if (archiveWorker) return archiveWorker;
    if (typeof Worker === 'undefined') return null;
    try {
      const w = new Worker('./core/worker/archive-worker.js', { type: 'module' });
      w.addEventListener('message', (event) => {
        const data = event?.data || {};
        const pending = pendingWorkerReqs.get(data.id);
        if (!pending) return;
        pendingWorkerReqs.delete(data.id);
        if (data.ok) pending.resolve(data);
        else pending.reject(new Error(data.error || 'Could not extract comic archive.'));
      });
      w.addEventListener('error', (err) => {
        archiveWorker = null;
        failPendingWorkerRequests(err?.message || 'Archive worker error.');
      });
      archiveWorker = w;
      return w;
    } catch {
      return null;
    }
  }

  async function extractZipFromBlob(blob, fileName) {
    const worker = getArchiveWorker();
    const buffer = await blob.arrayBuffer();

    if (worker) {
      try {
        const result = await new Promise((resolve, reject) => {
          const id = ++workerReqCounter;
          pendingWorkerReqs.set(id, { resolve, reject });
          try {
            worker.postMessage({ id, buffer, fileName }, [buffer]);
          } catch (postErr) {
            pendingWorkerReqs.delete(id);
            reject(postErr);
          }
        });
        const pages = (result.pages || []).map((p) => ({
          name: p.name,
          url: URL.createObjectURL(new Blob([p.buffer], { type: p.mime || 'image/jpeg' })),
        }));
        return { pages, comicInfo: result.comicInfo || null };
      } catch (workerErr) {
        if (!/worker|import|module|fetch|network/i.test(String(workerErr?.message || ''))) {
          throw workerErr;
        }
        archiveWorker = null;
      }
    }

    if (typeof core().extractZipArchive === 'function') {
      const freshBuf = await blob.arrayBuffer();
      const extracted = await core().extractZipArchive(freshBuf);
      const pages = extracted.pages.map((p) => ({
        name: p.name,
        url: URL.createObjectURL(new Blob([p.bytes], { type: p.mimeType || 'image/jpeg' })),
      }));
      return { pages, comicInfo: extracted.comicInfo || null };
    }

    throw new Error('Archive extraction utilities are unavailable.');
  }

  // --- Thumbnail Generation ---
  async function generateCoverThumbnail(imageUrl) {
    if (!imageUrl || typeof document === 'undefined') return null;
    return new Promise((resolve) => {
      const img = new Image();
      img.onload = () => {
        try {
          const maxW = 160;
          const scale = Math.min(1, maxW / Math.max(1, img.naturalWidth || maxW));
          const w = Math.max(1, Math.round((img.naturalWidth || maxW) * scale));
          const h = Math.max(1, Math.round((img.naturalHeight || 240) * scale));
          const canvas = document.createElement('canvas');
          canvas.width = w;
          canvas.height = h;
          const ctx = canvas.getContext('2d');
          if (!ctx) {
            resolve(null);
            return;
          }
          ctx.drawImage(img, 0, 0, w, h);
          const dataUrl = canvas.toDataURL('image/jpeg', 0.72);
          canvas.toBlob((blob) => {
            resolve({ blob: blob || null, dataUrl });
          }, 'image/jpeg', 0.72);
        } catch {
          resolve(null);
        }
      };
      img.onerror = () => resolve(null);
      img.src = imageUrl;
    });
  }

  async function ensureComicThumbnail(session) {
    if (!session || session.isDesktop || !session.pages || !session.pages.length) return null;
    const existing = await idbGet(IDB_STORES.thumbnails, session.id);
    if (existing && existing.dataUrl) return existing.dataUrl;

    const generated = await generateCoverThumbnail(session.pages[0].url);
    if (!generated) return null;

    await idbPut(IDB_STORES.thumbnails, {
      id: session.id,
      blob: generated.blob,
      dataUrl: generated.dataUrl,
      updatedAt: Date.now(),
    });
    return generated.dataUrl;
  }

  async function hydrateThumbnailsFromIdb() {
    const history = loadHistory();
    let changed = false;
    for (const h of history) {
      if (h.coverUrl) continue;
      const rec = await idbGet(IDB_STORES.thumbnails, h.id);
      if (rec && rec.dataUrl && rec.dataUrl.length < 32768) {
        h.coverUrl = rec.dataUrl;
        changed = true;
      }
    }
    if (changed) {
      saveHistory(history);
      refreshLibraryUI();
    }
  }

  // --- Multi-Tab & Reader Session State ---
  const sessionCache = new Map(); // id -> cached web session
  const openTabs = [];            // array of active TabSession objects
  let activeTabId = null;
  let activeSession = null;

  let folderNameLabel = '';
  let libSubTab = 'comics';
  let libSearch = '';
  let libStatusFilter = 'all';
  const expandedLists = new Set();

  const initialPrefs = loadReaderPrefs();
  const uiState = {
    hudHidden: false,
    gridOpen: false,
    filtersOpen: false,
    infoOpen: false,
    shortcutsOpen: false,
    magnifierOn: false,
    showingCompletion: false,
    pageTurnAnim: !!initialPrefs.pageTurnAnim,
  };

  let hudHideTimer = null;
  let hudToastTimer = null;
  let desktopSaveTimer = null;
  let renderedVerticalKey = '';
  let didDragPan = false;
  let animateNextTurn = false;
  const preloadedImages = new Map();
  const autoCropCache = new Map(); // originalUrl -> croppedObjectUrl

  function getActiveState() {
    if (activeSession && activeSession.state) return activeSession.state;
    return {
      page: 0,
      mode: initialPrefs.mode,
      fit: initialPrefs.fit,
      zoom: 1,
      dim: initialPrefs.dim,
      bg: initialPrefs.bg,
      showThumbs: false,
      filters: defaultFilters(),
    };
  }

  function getSavedPageForId(id) {
    const found = loadHistory().find((h) => h.id === id);
    return found ? (found.currentPage || 0) : 0;
  }

  function revokeSessionUrls(sess) {
    if (!sess) return;
    if (!sess.isDesktop) {
      (sess.pages || []).forEach((p) => {
        if (p && p.url) URL.revokeObjectURL(p.url);
      });
    }
    if (sess.pdfUrl) URL.revokeObjectURL(sess.pdfUrl);
  }

  function normalizeBookmarks(rawList) {
    if (!Array.isArray(rawList)) return [];
    const seen = new Set();
    const out = [];
    for (const item of rawList) {
      if (typeof item === 'number' && Number.isInteger(item) && item >= 0) {
        if (!seen.has(item)) {
          seen.add(item);
          out.push({ page: item, label: `Page ${item + 1}` });
        }
      } else if (item && typeof item === 'object' && Number.isInteger(Number(item.page))) {
        const pg = Number(item.page);
        if (pg >= 0 && !seen.has(pg)) {
          seen.add(pg);
          out.push({ page: pg, label: String(item.label || `Page ${pg + 1}`) });
        }
      }
    }
    out.sort((a, b) => a.page - b.page);
    return out;
  }

  async function persistComicProgress(sess, { immediateDesktop = false, explicitReadStatus = null } = {}) {
    if (!sess || !sess.state) return;
    const st = sess.state;
    const total = sess.totalPages || (sess.pages ? sess.pages.length : 0);
    const p = total ? Math.max(0, Math.min(st.page, total - 1)) : 0;
    const readStatus = explicitReadStatus || (total > 0 && p >= total - 1 ? 'finished' : (p > 0 ? 'reading' : 'unread'));

    saveReaderPrefs(st);
    recordReadingActivityDay();

    if (sess.isDesktop) {
      const invoke = getTauriInvoke();
      if (invoke && sess.comicId != null) {
        const send = () => {
          invoke('reader_save_progress', {
            comic_id: Number(sess.comicId),
            current_page: p,
            page_count: total > 0 ? total : null,
            saved_zoom: st.zoom,
            read_status: readStatus,
          }).then(() => {
            emitDesktopProgressUpdate(sess);
          }).catch(() => {});
        };
        if (immediateDesktop) {
          if (desktopSaveTimer) {
            clearTimeout(desktopSaveTimer);
            desktopSaveTimer = null;
          }
          send();
        } else {
          if (desktopSaveTimer) clearTimeout(desktopSaveTimer);
          desktopSaveTimer = setTimeout(send, 180);
        }
      }
      return;
    }

    const now = Date.now();
    const bmPages = normalizeBookmarks(sess.bookmarks).map((b) => b.page);

    await idbPut(IDB_STORES.progress, {
      id: sess.id,
      page: p,
      totalPages: total,
      zoom: st.zoom,
      mode: st.mode,
      fit: st.fit,
      bg: st.bg,
      dim: st.dim,
      updatedAt: now,
      title: sess.title,
      format: sess.format,
      comicInfo: sess.comicInfo || null,
      bookmarkedPages: bmPages,
    });

    const prevHist = loadHistory().find((h) => h.id === sess.id);
    const coverUrl = sess.coverUrl || (prevHist && prevHist.coverUrl) || null;
    upsertHistory({
      id: sess.id,
      title: sess.title,
      format: sess.format,
      currentPage: p,
      totalPages: total,
      lastOpenedAt: now,
      fromFolder: !!sess.fromFolder,
      originalFileName: sess.originalFileName || (prevHist && prevHist.originalFileName) || null,
      coverUrl: coverUrl && coverUrl.length < 32768 ? coverUrl : null,
      matchedMilestoneId: sess.matchedMilestoneId || (prevHist && prevHist.matchedMilestoneId) || null,
      savedZoom: st.zoom,
      bookmarkedPages: bmPages,
    });
  }

  // --- Inline List Picker ---
  function renderInlineListPicker(container, item, onNotify) {
    const lists = getCustomLists();
    container.innerHTML = `
      <div class="inline-list-picker">
        <div class="sources-action-title">Add to Reading List</div>
        <div style="display:flex;flex-wrap:wrap;gap:6px;">
          ${lists.map((l) => {
            const exists = (l.items || []).some((x) => x.type === item.type && x.refId === item.refId);
            return `<button type="button" class="release-action-chip" data-pick-list="${escapeHtml(l.id)}">${exists ? '✓ ' : '+ '}${escapeHtml(l.name)}</button>`;
          }).join('') || '<span style="font-size:12px;color:var(--muted);">No custom lists yet.</span>'}
        </div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;">
          <input type="text" class="search-input" data-new-list-inline="1" placeholder="New list name..." style="flex:1 1 160px;height:34px;padding-left:12px;" />
          <button type="button" class="btn-cta" data-create-list-inline="1" style="min-height:34px;padding:4px 12px;font-size:12px;">Create &amp; Add</button>
        </div>
      </div>
    `;

    container.querySelectorAll('[data-pick-list]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const listId = btn.getAttribute('data-pick-list');
        const next = getCustomLists().map((l) => {
          if (l.id !== listId) return l;
          const items = Array.isArray(l.items) ? l.items : [];
          const exists = items.some((x) => x.type === item.type && x.refId === item.refId);
          const updatedItems = exists
            ? items.filter((x) => !(x.type === item.type && x.refId === item.refId))
            : items.concat([item]);
          return Object.assign({}, l, { items: updatedItems });
        });
        setCustomLists(next);
        renderInlineListPicker(container, item, onNotify);
        if (onNotify) onNotify('Reading list updated');
      });
    });

    const createBtn = container.querySelector('[data-create-list-inline]');
    const inputEl = container.querySelector('[data-new-list-inline]');
    if (createBtn && inputEl) {
      createBtn.addEventListener('click', () => {
        const name = inputEl.value.trim();
        if (!name) return;
        const created = {
          id: 'list_' + Date.now(),
          name,
          note: '',
          items: [item],
          createdAt: Date.now(),
        };
        setCustomLists([created].concat(getCustomLists()));
        renderInlineListPicker(container, item, onNotify);
        if (onNotify) onNotify(`Added to "${name}"`);
      });
    }
  }

  // --- Library & Lists Renderers ---
  function renderLibrary() {
    const listEl = document.getElementById('reader-history-list');
    if (!listEl) return;

    const folderLabelEl = document.getElementById('reader-folder-label');
    const clearFolderBtn = document.getElementById('btn-clear-folder');
    if (folderLabelEl) {
      folderLabelEl.textContent = folderNameLabel
        ? `Folder: ${folderNameLabel}`
        : 'No folder selected — showing opened files';
    }
    if (clearFolderBtn) {
      clearFolderBtn.classList.toggle('hidden', !folderNameLabel);
    }

    const q = libSearch.trim().toLowerCase();
    const sortBy = document.getElementById('lib-sort-select')?.value || 'recent';

    const history = loadHistory().filter((h) => {
      if (q && !(h.title || '').toLowerCase().includes(q)) return false;
      const total = h.totalPages || 0;
      const cur = h.currentPage || 0;
      const isFinished = total > 0 && cur >= total - 1;
      const isReading = cur > 0 && !isFinished;
      if (libStatusFilter === 'reading' && !isReading) return false;
      if (libStatusFilter === 'unread' && (cur > 0 || isFinished)) return false;
      if (libStatusFilter === 'finished' && !isFinished) return false;
      return true;
    });

    if (sortBy === 'title') {
      history.sort((a, b) => (a.title || '').localeCompare(b.title || '', undefined, { numeric: true, sensitivity: 'base' }));
    } else if (sortBy === 'progress') {
      history.sort((a, b) => {
        const pa = a.totalPages ? (a.currentPage + 1) / a.totalPages : 0;
        const pb = b.totalPages ? (b.currentPage + 1) / b.totalPages : 0;
        return pb - pa;
      });
    } else {
      history.sort((a, b) => (b.lastOpenedAt || 0) - (a.lastOpenedAt || 0));
    }

    if (!history.length) {
      const hasAny = loadHistory().length > 0;
      listEl.innerHTML = `
        <div class="empty-state">
          <h3>${hasAny ? 'No comics match those filters' : 'No comics loaded yet'}</h3>
          <p>${hasAny ? 'Clear search or status filters.' : 'Import or drop a .cbz, .cbr, .zip, or .pdf comic file to read offline right in Panel.'}</p>
        </div>
      `;
      return;
    }

    listEl.innerHTML = history.map((h, idx) => {
      const loaded = sessionCache.has(h.id);
      const cachedOffline = cachedArchiveIds.has(h.id);
      const canOpenDirectly = loaded || cachedOffline;
      const pct = h.totalPages > 0 ? Math.round(((h.currentPage + 1) / h.totalPages) * 100) : 0;
      const sourceStateLabel = loaded
        ? 'Loaded in session'
        : (cachedOffline ? 'Cached offline' : 'Re-select folder/file to resume');

      return `
        <div class="reader-lib-card">
          <div class="reader-lib-badge">
            ${h.coverUrl
              ? `<img src="${escapeHtml(h.coverUrl)}" alt="" style="width:100%;height:100%;object-fit:cover;border-radius:inherit;display:block;" />`
              : escapeHtml(h.format || 'CBZ')}
          </div>
          <div class="reader-lib-info">
            <div class="reader-lib-title">${escapeHtml(h.title)}</div>
            <div class="reader-lib-meta">
              ${h.totalPages ? `Page ${h.currentPage + 1} / ${h.totalPages} (${pct}%)` : 'Ready to open'}
              · ${sourceStateLabel}
            </div>
            ${h.totalPages ? `<div class="progress-track" style="margin-top:6px;"><div class="progress-fill" style="width:${pct}%"></div></div>` : ''}
            <div id="lib-picker-${idx}" class="hidden" style="margin-top:8px;"></div>
          </div>
          <div class="reader-lib-actions">
            <button type="button" class="btn-cta" style="min-height:34px;padding:4px 12px;font-size:12px;" data-reader-open="${escapeHtml(h.id)}">
              ${canOpenDirectly ? (h.currentPage > 0 ? 'Resume' : 'Read') : 'Open File'}
            </button>
            <button type="button" class="tool-btn" data-reader-add-list="${idx}">+ List</button>
            <button type="button" class="btn-danger" style="min-height:34px;padding:4px 10px;" data-reader-del="${escapeHtml(h.id)}">Remove</button>
          </div>
        </div>
      `;
    }).join('');

    listEl.querySelectorAll('[data-reader-open]').forEach((btn) => {
      btn.addEventListener('click', () => {
        openComicById(btn.getAttribute('data-reader-open'));
      });
    });

    listEl.querySelectorAll('[data-reader-add-list]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const idx = parseInt(btn.getAttribute('data-reader-add-list'), 10);
        const h = history[idx];
        const slot = document.getElementById(`lib-picker-${idx}`);
        if (!h || !slot) return;
        slot.classList.toggle('hidden');
        if (!slot.classList.contains('hidden')) {
          renderInlineListPicker(slot, { type: 'comic', refId: h.id, title: h.title }, (msg) => {
            showToast(msg);
          });
        }
      });
    });

    listEl.querySelectorAll('[data-reader-del]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const id = btn.getAttribute('data-reader-del');
        const sess = sessionCache.get(id);
        if (sess) {
          revokeSessionUrls(sess);
          sessionCache.delete(id);
        }
        cachedArchiveIds.delete(id);
        await Promise.all([
          idbDelete(IDB_STORES.archives, id),
          idbDelete(IDB_STORES.progress, id),
          idbDelete(IDB_STORES.thumbnails, id),
        ]);
        saveHistory(loadHistory().filter((h) => h.id !== id));
        refreshLibraryUI();
      });
    });
  }

  function renderLists() {
    const customContainer = document.getElementById('custom-lists-container');
    const curatedContainer = document.getElementById('curated-lists-container');
    if (!customContainer || !curatedContainer) return;

    const catalog = window.MARVEL_CATALOG || { tracks: [], roadmap: [] };
    const milestoneMap = new Map((catalog.roadmap || []).map((m) => [m.id, m]));
    const historyMap = new Map(loadHistory().map((h) => [h.id, h]));
    const isDoneFn = (id) => (window.PanelApp && window.PanelApp.isMilestoneDone) ? window.PanelApp.isMilestoneDone(id) : false;

    const customLists = getCustomLists();
    if (!customLists.length) {
      customContainer.innerHTML = `
        <div class="empty-state">
          <h3>No custom lists yet</h3>
          <p>Create a list above, then tap "+ Add to List" on any Guide milestone or "+ List" on any comic.</p>
        </div>
      `;
    } else {
      customContainer.innerHTML = customLists.map((list) => {
        const items = Array.isArray(list.items) ? list.items : [];
        const isOpen = expandedLists.has(list.id);
        const doneCount = items.filter((it) => {
          if (it.type === 'milestone') return isDoneFn(it.refId);
          const h = historyMap.get(it.refId);
          return h && h.totalPages > 0 && h.currentPage >= h.totalPages - 1;
        }).length;

        return `
          <article class="list-card">
            <div class="list-card-head">
              <div style="min-width:0;flex:1;">
                <h4 class="list-card-title">${escapeHtml(list.name)}</h4>
                ${list.note ? `<p class="list-card-note">${escapeHtml(list.note)}</p>` : ''}
                <div class="reader-lib-meta" style="margin-top:6px;">${items.length} item(s) · ${doneCount} completed</div>
              </div>
              <div style="display:flex;gap:8px;align-items:center;">
                <button type="button" class="tool-btn" data-toggle-custom-list="${escapeHtml(list.id)}">${isOpen ? 'Hide' : 'View'}</button>
                <button type="button" class="btn-danger" style="min-height:34px;padding:4px 10px;" data-del-custom-list="${escapeHtml(list.id)}">Delete</button>
              </div>
            </div>
            ${isOpen ? `
              <div class="list-items-wrap">
                ${items.length ? items.map((it) => {
                  const done = it.type === 'milestone' ? isDoneFn(it.refId) : false;
                  return `
                    <div class="list-item-row">
                      <button type="button" class="list-item-btn" data-open-list-item="${escapeHtml(it.type)}|${escapeHtml(it.refId)}">
                        <span class="source-badge">${it.type === 'milestone' ? 'GUIDE' : 'FILE'}</span>
                        <span style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(it.title)}</span>
                        ${done ? '<span class="source-badge is-dl">Done</span>' : ''}
                      </button>
                      <button type="button" class="tool-btn" data-rm-list-item="${escapeHtml(list.id)}|${escapeHtml(it.type)}|${escapeHtml(it.refId)}">✕</button>
                    </div>
                  `;
                }).join('') : '<span style="font-size:12px;color:var(--muted);">No items in this list yet.</span>'}
              </div>
            ` : ''}
          </article>
        `;
      }).join('');

      customContainer.querySelectorAll('[data-toggle-custom-list]').forEach((btn) => {
        btn.addEventListener('click', () => {
          const id = btn.getAttribute('data-toggle-custom-list');
          if (expandedLists.has(id)) expandedLists.delete(id);
          else expandedLists.add(id);
          renderLists();
        });
      });
      customContainer.querySelectorAll('[data-del-custom-list]').forEach((btn) => {
        btn.addEventListener('click', () => {
          const id = btn.getAttribute('data-del-custom-list');
          setCustomLists(getCustomLists().filter((l) => l.id !== id));
        });
      });
      customContainer.querySelectorAll('[data-open-list-item]').forEach((btn) => {
        btn.addEventListener('click', () => {
          const [type, ...rest] = btn.getAttribute('data-open-list-item').split('|');
          const refId = rest.join('|');
          if (type === 'milestone' && window.PanelApp) {
            window.PanelApp.openMilestoneById(refId);
          } else if (type === 'comic') {
            openComicById(refId);
          }
        });
      });
      customContainer.querySelectorAll('[data-rm-list-item]').forEach((btn) => {
        btn.addEventListener('click', () => {
          const [listId, type, ...rest] = btn.getAttribute('data-rm-list-item').split('|');
          const refId = rest.join('|');
          setCustomLists(getCustomLists().map((l) => {
            if (l.id !== listId) return l;
            return Object.assign({}, l, {
              items: (l.items || []).filter((x) => !(x.type === type && x.refId === refId)),
            });
          }));
        });
      });
    }

    const curated = (catalog.tracks || []).filter((t) => t.id !== 'all');
    curatedContainer.innerHTML = curated.map((t) => {
      const ids = t.ids || [];
      const done = ids.filter((id) => isDoneFn(id)).length;
      const pct = ids.length ? Math.round((done / ids.length) * 100) : 0;
      const isOpen = expandedLists.has('curated_' + t.id);

      return `
        <article class="list-card">
          <div class="list-card-head">
            <div style="min-width:0;flex:1;">
              <h4 class="list-card-title">${escapeHtml(t.label)}</h4>
              <p class="list-card-note">${escapeHtml(t.note)}</p>
              <div class="progress-track" style="margin-top:8px;max-width:340px;"><div class="progress-fill" style="width:${pct}%"></div></div>
              <div class="reader-lib-meta" style="margin-top:4px;">${done} / ${ids.length} completed (${pct}%)</div>
            </div>
            <div style="display:flex;gap:8px;flex-wrap:wrap;">
              <button type="button" class="tool-btn" data-toggle-curated="${escapeHtml(t.id)}">${isOpen ? 'Hide' : 'Issues'}</button>
              <button type="button" class="btn-cta" style="min-height:34px;padding:4px 12px;font-size:12px;" data-go-track="${escapeHtml(t.id)}">Open in Guide</button>
            </div>
          </div>
          ${isOpen ? `
            <div class="list-items-wrap">
              ${ids.map((mid) => {
                const m = milestoneMap.get(mid);
                if (!m) return '';
                const mDone = isDoneFn(mid);
                return `
                  <div class="list-item-row">
                    <button type="button" class="list-item-btn" data-open-curated-m="${escapeHtml(mid)}">
                      <span class="source-badge">${escapeHtml(m.year)}</span>
                      <span style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(m.title)}</span>
                      ${mDone ? '<span class="source-badge is-dl">Done</span>' : ''}
                    </button>
                  </div>
                `;
              }).join('')}
            </div>
          ` : ''}
        </article>
      `;
    }).join('');

    curatedContainer.querySelectorAll('[data-toggle-curated]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const key = 'curated_' + btn.getAttribute('data-toggle-curated');
        if (expandedLists.has(key)) expandedLists.delete(key);
        else expandedLists.add(key);
        renderLists();
      });
    });
    curatedContainer.querySelectorAll('[data-go-track]').forEach((btn) => {
      btn.addEventListener('click', () => {
        if (window.PanelApp) window.PanelApp.selectTrack(btn.getAttribute('data-go-track'));
      });
    });
    curatedContainer.querySelectorAll('[data-open-curated-m]').forEach((btn) => {
      btn.addEventListener('click', () => {
        if (window.PanelApp) window.PanelApp.openMilestoneById(btn.getAttribute('data-open-curated-m'));
      });
    });
  }

  // --- Desktop Native Opening & Streaming ---
  async function openDesktopReaderInternal({ comicId = null, path = null }) {
    const invoke = getTauriInvoke();
    if (!invoke) {
      throw new Error('Desktop runtime is not active.');
    }

    const existingTab = openTabs.find((t) =>
      (comicId != null && t.comicId != null && Number(t.comicId) === Number(comicId)) ||
      (path && t.path && t.path === path)
    );
    if (existingTab) {
      activateTab(existingTab.tabId);
      return existingTab;
    }

    const info = await invoke('reader_open_comic', {
      comic_id: comicId != null ? Number(comicId) : null,
      path: path || null,
    });

    const origin = await getAssetOrigin();
    const isPdf = String(info.format || '').toUpperCase() === 'PDF';
    let pdfUrl = null;
    let pages = [];

    if (isPdf) {
      const bytes = await invoke('read_comic_file_bytes', { path: info.path });
      const uint8 = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
      pdfUrl = URL.createObjectURL(new Blob([uint8], { type: 'application/pdf' }));
    } else {
      const count = Math.max(0, Number(info.page_count) || 0);
      pages = Array.from({ length: count }, (_, idx) => ({
        name: `Page ${idx + 1}`,
        url: `${origin}/page/${encodeURIComponent(info.session_id)}/${idx}`,
      }));
    }

    const globalPrefs = loadReaderPrefs();
    const sp = info.series_prefs || getLocalSeriesPrefs(String(info.series || '').trim().toLowerCase());
    const startPage = pages.length
      ? Math.max(0, Math.min(Number(info.current_page) || 0, pages.length - 1))
      : 0;
    const startZoom = Math.max(0.5, Math.min(3.5, Number(info.saved_zoom) || 1));

    const tabId = `desktop::${info.session_id}`;
    const tabSession = {
      tabId,
      id: info.comic_id != null ? String(info.comic_id) : info.path,
      isDesktop: true,
      desktopSessionId: info.session_id,
      comicId: info.comic_id != null ? Number(info.comic_id) : null,
      path: info.path,
      title: info.title || 'Comic',
      series: info.series || '',
      issueNum: info.issue_num || '',
      publisher: info.publisher || '',
      year: info.year ?? null,
      creators: info.creators || '',
      summary: info.summary || '',
      format: String(info.format || 'CBZ').toUpperCase(),
      pages,
      totalPages: isPdf ? 0 : pages.length,
      pdfUrl,
      bookmarks: normalizeBookmarks(info.bookmarks),
      prevComic: info.prev_comic || null,
      nextComic: info.next_comic || null,
      state: {
        page: startPage,
        mode: (sp && READING_MODES.includes(sp.mode)) ? sp.mode : globalPrefs.mode,
        fit: (sp && FIT_MODES.includes(sp.fit)) ? sp.fit : globalPrefs.fit,
        bg: (sp && BG_THEMES.includes(sp.bg)) ? sp.bg : globalPrefs.bg,
        dim: globalPrefs.dim,
        zoom: startZoom,
        showThumbs: false,
        filters: defaultFilters(),
      },
    };

    openTabs.push(tabSession);
    activateTab(tabId);
    return tabSession;
  }

  async function openDesktopComic(comicId) {
    try {
      return await openDesktopReaderInternal({ comicId });
    } catch (err) {
      const msg = err?.message || String(err) || 'Could not open comic.';
      setStatus(msg);
      showToast(msg, 'warning');
      throw err;
    }
  }

  async function openDesktopPath(filePath) {
    try {
      return await openDesktopReaderInternal({ path: filePath });
    } catch (err) {
      const msg = err?.message || String(err) || 'Could not open comic file.';
      setStatus(msg);
      showToast(msg, 'warning');
      throw err;
    }
  }

  // --- Web Opening & Archive Cache ---
  async function openComicById(id) {
    const sess = sessionCache.get(id);
    if (sess) {
      await openLazyOrLoadedSession(sess);
      return;
    }

    const cached = await idbGet(IDB_STORES.archives, id);
    if (cached && cached.blob) {
      const hist = loadHistory().find((h) => h.id === id);
      const restoredSess = {
        id,
        title: (hist && hist.title) || cached.name?.replace(/\.[^.]+$/, '') || 'Comic',
        format: cached.format || (hist && hist.format) || 'CBZ',
        pages: null,
        pdfUrl: null,
        file: cached.blob,
        originalFileName: cached.name || (hist && hist.originalFileName) || `${id}.cbz`,
        fromFolder: !!(hist && hist.fromFolder),
        coverUrl: (hist && hist.coverUrl) || null,
        matchedMilestoneId: (hist && hist.matchedMilestoneId) || null,
      };
      sessionCache.set(id, restoredSess);
      await openLazyOrLoadedSession(restoredSess);
      return;
    }

    showToast('Re-select the comic file or folder to open.');
    const input = document.getElementById('reader-file-input');
    if (input) input.click();
  }

  async function openLazyOrLoadedSession(sess) {
    if ((sess.pages && sess.pages.length) || sess.pdfUrl) {
      await openWebReaderSession(sess);
      return;
    }
    if (!sess.file && sess.fileHandle && typeof sess.fileHandle.getFile === 'function') {
      try {
        setStatus(`Reading ${sess.originalFileName || sess.title}...`);
        sess.file = await sess.fileHandle.getFile();
      } catch (err) {
        const msg = err?.message || 'Permission denied reading file from folder.';
        setStatus(msg);
        showToast(msg, 'warning');
        return;
      }
    }
    const blobSource = sess.file;
    if (!blobSource) return;

    const fileName = sess.originalFileName || blobSource.name || `${sess.title}.cbz`;
    const check = await validateSelectedComicFile(blobSource);
    if (!check.valid) {
      const msg = check.reason || `Rejected "${fileName}".`;
      setStatus(msg);
      showToast(msg, 'warning');
      return;
    }
    const ext = check.ext || getExtension(fileName);

    if (ext === 'cbr') {
      const cbrMsg = 'CBR (RAR) archives require native desktop decoding or conversion to .cbz, .zip, or .pdf.';
      setStatus(cbrMsg);
      showToast(cbrMsg, 'warning');
      return;
    }

    if (ext === 'pdf' || sess.format === 'PDF') {
      sess.pdfUrl = URL.createObjectURL(blobSource);
      await openWebReaderSession(sess, 0);
      return;
    }

    try {
      setStatus(`Extracting ${fileName}...`);
      const { pages, comicInfo } = await extractZipFromBlob(blobSource, fileName);
      sess.pages = pages;
      if (comicInfo) {
        sess.comicInfo = comicInfo;
        sess.title = deriveTitleFromFile(fileName, comicInfo);
        sess.matchedMilestoneId = findMatchedMilestoneId(fileName, comicInfo);
      }
      const coverUrl = await ensureComicThumbnail(sess);
      if (coverUrl) sess.coverUrl = coverUrl;
      setStatus('');
      await openWebReaderSession(sess);
    } catch (err) {
      const msg = err?.message || 'Could not extract comic archive.';
      setStatus(msg);
      showToast(msg, 'warning');
    }
  }

  async function cacheArchiveInIdb(id, file, format) {
    if (!file) return;
    await idbPut(IDB_STORES.archives, {
      id,
      name: file.name || `${id}.${format.toLowerCase()}`,
      mimeType: file.type || '',
      size: file.size || 0,
      format,
      blob: file,
      updatedAt: Date.now(),
    });
    cachedArchiveIds.add(id);
  }

  async function handleFolderHandles(entries, explicitFolderName) {
    const allowed = Array.from(entries || []).filter((e) => e && e.name && ALLOWED_EXT_FALLBACK_RE.test(e.name));
    if (!allowed.length) {
      const msg = 'No .cbz, .cbr, .zip, or .pdf files found in that folder.';
      setStatus(msg);
      showToast(msg, 'warning');
      return;
    }

    folderNameLabel = explicitFolderName || 'Selected Folder';
    const cmp = core().naturalComicCompare
      ? (a, b) => core().naturalComicCompare(a.name, b.name)
      : (a, b) => a.name.localeCompare(b.name, undefined, { numeric: true, sensitivity: 'base' });
    allowed.sort(cmp);

    const existingList = loadHistory();
    const existingByName = new Map(existingList.filter((h) => h.originalFileName).map((h) => [h.originalFileName, h]));
    const manualHistory = existingList.filter((h) => !h.fromFolder);
    const folderEntries = [];

    for (const [k, v] of sessionCache.entries()) {
      if (v.fromFolder) sessionCache.delete(k);
    }

    allowed.forEach((entry) => {
      const prev = existingByName.get(entry.name);
      const id = (prev && prev.id) || `folder::${entry.name}`;
      const ext = (getExtension(entry.name) || 'cbz').toUpperCase();
      const title = deriveTitleFromFile(entry.name, null);
      const matchedMilestoneId = (prev && prev.matchedMilestoneId) || findMatchedMilestoneId(entry.name, null);

      sessionCache.set(id, {
        id,
        title,
        format: ext,
        pages: null,
        pdfUrl: null,
        file: null,
        fileHandle: entry.handle,
        fromFolder: true,
        originalFileName: entry.name,
        matchedMilestoneId,
        coverUrl: (prev && prev.coverUrl) || null,
      });

      folderEntries.push({
        id,
        title,
        format: ext,
        currentPage: prev ? (prev.currentPage || 0) : 0,
        totalPages: prev ? (prev.totalPages || 0) : 0,
        lastOpenedAt: prev ? (prev.lastOpenedAt || Date.now()) : Date.now(),
        fromFolder: true,
        originalFileName: entry.name,
        coverUrl: (prev && prev.coverUrl) || null,
        matchedMilestoneId,
        savedZoom: prev ? (prev.savedZoom || 1) : 1,
      });
    });

    saveHistory(folderEntries.concat(manualHistory));
    setStatus(`Ready to read ${allowed.length} comic(s) from "${folderNameLabel}" (read-only, nothing uploaded).`);
    refreshLibraryUI();
  }

  async function handleFolderFiles(fileList, explicitFolderName) {
    const rawFiles = Array.from(fileList || []);
    const candidateFiles = [];
    let rejectedCount = 0;

    for (const f of rawFiles) {
      if (ALLOWED_EXT_FALLBACK_RE.test(f.name)) {
        candidateFiles.push({ file: f, ext: getExtension(f.name) });
      } else if (getExtension(f.name)) {
        rejectedCount++;
      }
    }

    if (!candidateFiles.length) {
      const msg = rejectedCount
        ? 'No valid .cbz, .cbr, .zip, or .pdf comics found in that folder.'
        : 'No .cbz, .cbr, .zip, or .pdf files found in that folder.';
      setStatus(msg);
      showToast(msg, 'warning');
      return;
    }

    const firstPath = candidateFiles[0].file.webkitRelativePath || '';
    folderNameLabel = explicitFolderName || (firstPath.includes('/') ? firstPath.split('/')[0] : 'Selected Folder');

    const cmp = core().naturalComicCompare
      ? (a, b) => core().naturalComicCompare(a.file.name, b.file.name)
      : (a, b) => a.file.name.localeCompare(b.file.name, undefined, { numeric: true, sensitivity: 'base' });
    candidateFiles.sort(cmp);

    const existingMap = new Map(loadHistory().map((h) => [h.id, h]));
    const manualHistory = loadHistory().filter((h) => !h.fromFolder);
    const folderEntries = [];

    for (const [k, v] of sessionCache.entries()) {
      if (v.fromFolder) sessionCache.delete(k);
    }

    candidateFiles.forEach(({ file: f, ext: rawExt }) => {
      const id = `${f.name}::${f.size}`;
      const ext = (rawExt || getExtension(f.name) || 'cbz').toUpperCase();
      const title = deriveTitleFromFile(f.name, null);
      const prev = existingMap.get(id);
      const matchedMilestoneId = (prev && prev.matchedMilestoneId) || findMatchedMilestoneId(f.name, null);

      sessionCache.set(id, {
        id,
        title,
        format: ext,
        pages: null,
        pdfUrl: null,
        file: f,
        fromFolder: true,
        originalFileName: f.name,
        matchedMilestoneId,
        coverUrl: (prev && prev.coverUrl) || null,
      });

      folderEntries.push({
        id,
        title,
        format: ext,
        currentPage: prev ? (prev.currentPage || 0) : 0,
        totalPages: prev ? (prev.totalPages || 0) : 0,
        lastOpenedAt: prev ? (prev.lastOpenedAt || Date.now()) : (f.lastModified || Date.now()),
        fromFolder: true,
        originalFileName: f.name,
        coverUrl: (prev && prev.coverUrl) || null,
        matchedMilestoneId,
        savedZoom: prev ? (prev.savedZoom || 1) : 1,
      });
    });

    saveHistory(folderEntries.concat(manualHistory));
    setStatus(`Ready to read ${candidateFiles.length} comic(s) in "${folderNameLabel}".`);
    refreshLibraryUI();
  }

  async function handleFiles(fileList) {
    const files = Array.from(fileList || []);
    if (!files.length) return;

    const validItems = [];
    const errors = [];

    for (const f of files) {
      const check = await validateSelectedComicFile(f);
      if (check.valid) {
        validItems.push({ file: f, validation: check });
      } else {
        errors.push(check.reason || `Rejected "${f.name}".`);
      }
    }

    if (!validItems.length) {
      const msg = errors[0] || 'Unsupported file type. Only .cbz, .cbr, .zip, and .pdf comic files are allowed.';
      setStatus(msg);
      showToast(msg, 'warning');
      return;
    }

    if (errors.length) {
      showToast(`${errors.length} unsupported file(s) skipped. Only .cbz, .cbr, .zip, .pdf are allowed.`, 'warning');
    }

    let firstOpenedSession = null;

    for (const { file: f, validation } of validItems) {
      const id = `${f.name}::${f.size}`;
      const ext = (validation.ext || getExtension(f.name) || 'cbz').toLowerCase();
      const format = ext.toUpperCase();

      if (validation.format === 'rar' || ext === 'cbr') {
        const cbrMsg = 'CBR (RAR) archives require native desktop decoding or conversion to .cbz, .zip, or .pdf.';
        setStatus(cbrMsg);
        showToast(cbrMsg, 'warning');
        continue;
      }

      if (validation.format === 'pdf' || ext === 'pdf') {
        setStatus(`Loading PDF: ${f.name}...`);
        await cacheArchiveInIdb(id, f, 'PDF');
        const pdfUrl = URL.createObjectURL(f);
        const title = deriveTitleFromFile(f.name, null);
        const sess = {
          id,
          title,
          format: 'PDF',
          pages: [],
          pdfUrl,
          file: f,
          fromFolder: false,
          originalFileName: f.name,
          matchedMilestoneId: findMatchedMilestoneId(f.name, null),
        };
        sessionCache.set(id, sess);
        upsertHistory({
          id,
          title,
          format: 'PDF',
          currentPage: 0,
          totalPages: 0,
          lastOpenedAt: Date.now(),
          fromFolder: false,
          originalFileName: f.name,
          matchedMilestoneId: sess.matchedMilestoneId,
        });
        if (!firstOpenedSession) firstOpenedSession = sess;
        continue;
      }

      try {
        setStatus(`Extracting ${f.name}...`);
        const { pages, comicInfo } = await extractZipFromBlob(f, f.name);
        await cacheArchiveInIdb(id, f, format);
        const title = deriveTitleFromFile(f.name, comicInfo);
        const matchedMilestoneId = findMatchedMilestoneId(f.name, comicInfo);
        const sess = {
          id,
          title,
          format,
          pages,
          pdfUrl: null,
          file: f,
          fromFolder: false,
          originalFileName: f.name,
          comicInfo: comicInfo || null,
          matchedMilestoneId,
        };
        const coverUrl = await ensureComicThumbnail(sess);
        if (coverUrl) sess.coverUrl = coverUrl;
        sessionCache.set(id, sess);

        const prev = loadHistory().find((h) => h.id === id);
        const savedProgress = await idbGet(IDB_STORES.progress, id);
        const startPage = Math.max(
          0,
          Math.min(
            (savedProgress && typeof savedProgress.page === 'number') ? savedProgress.page : (prev ? prev.currentPage || 0 : 0),
            pages.length - 1
          )
        );

        upsertHistory({
          id,
          title,
          format,
          currentPage: startPage,
          totalPages: pages.length,
          lastOpenedAt: Date.now(),
          fromFolder: false,
          originalFileName: f.name,
          coverUrl: coverUrl && coverUrl.length < 32768 ? coverUrl : null,
          matchedMilestoneId,
          savedZoom: (savedProgress && savedProgress.zoom) || (prev && prev.savedZoom) || 1,
        });

        if (!firstOpenedSession) firstOpenedSession = sess;
      } catch (err) {
        const msg = err?.message || `Could not extract "${f.name}".`;
        setStatus(msg);
        showToast(msg, 'warning');
      }
    }

    if (firstOpenedSession) {
      setStatus('');
      await openWebReaderSession(firstOpenedSession);
    }
  }

  async function openWebReaderSession(sess, overridePage) {
    const existingTab = openTabs.find((t) => !t.isDesktop && t.id === sess.id);
    if (existingTab) {
      existingTab.pages = sess.pages || existingTab.pages;
      existingTab.pdfUrl = sess.pdfUrl || existingTab.pdfUrl;
      if (typeof overridePage === 'number') existingTab.state.page = overridePage;
      activateTab(existingTab.tabId);
      return existingTab;
    }

    const savedProgress = await idbGet(IDB_STORES.progress, sess.id);
    const histEntry = loadHistory().find((h) => h.id === sess.id);
    const globalPrefs = loadReaderPrefs();
    const parsedMeta = (typeof core().parseComicFilename === 'function')
      ? core().parseComicFilename(sess.originalFileName || sess.title)
      : {};
    const series = sess.comicInfo?.series || parsedMeta.series || '';
    const sp = getLocalSeriesPrefs(series.trim().toLowerCase());

    const total = sess.pages ? sess.pages.length : 0;
    const savedPage = (savedProgress && typeof savedProgress.page === 'number')
      ? savedProgress.page
      : getSavedPageForId(sess.id);
    let startPage = typeof overridePage === 'number' ? overridePage : savedPage;
    startPage = total ? Math.max(0, Math.min(startPage, total - 1)) : 0;

    const savedZoom = (savedProgress && Number.isFinite(Number(savedProgress.zoom)))
      ? Number(savedProgress.zoom)
      : (histEntry && Number.isFinite(Number(histEntry.savedZoom)) ? Number(histEntry.savedZoom) : 1);

    const bookmarks = normalizeBookmarks(
      (savedProgress && savedProgress.bookmarkedPages) || (histEntry && histEntry.bookmarkedPages) || []
    );

    const tabId = `web::${sess.id}`;
    const tabSession = {
      tabId,
      id: sess.id,
      isDesktop: false,
      desktopSessionId: null,
      comicId: null,
      path: null,
      title: sess.title,
      series,
      issueNum: sess.comicInfo?.number || parsedMeta.issueLabel || '',
      publisher: sess.comicInfo?.publisher || '',
      year: sess.comicInfo?.year || parsedMeta.year || null,
      creators: [sess.comicInfo?.writer, sess.comicInfo?.penciller].filter(Boolean).join(', '),
      summary: sess.comicInfo?.summary || '',
      format: sess.format,
      pages: sess.pages || [],
      totalPages: total,
      pdfUrl: sess.pdfUrl || null,
      file: sess.file || null,
      fromFolder: !!sess.fromFolder,
      originalFileName: sess.originalFileName || null,
      comicInfo: sess.comicInfo || null,
      matchedMilestoneId: sess.matchedMilestoneId || null,
      coverUrl: sess.coverUrl || null,
      bookmarks,
      prevComic: null,
      nextComic: null,
      state: {
        page: startPage,
        mode: (savedProgress && READING_MODES.includes(savedProgress.mode))
          ? savedProgress.mode
          : (sp && READING_MODES.includes(sp.mode) ? sp.mode : globalPrefs.mode),
        fit: (savedProgress && FIT_MODES.includes(savedProgress.fit))
          ? savedProgress.fit
          : (sp && FIT_MODES.includes(sp.fit) ? sp.fit : globalPrefs.fit),
        bg: (savedProgress && BG_THEMES.includes(savedProgress.bg))
          ? savedProgress.bg
          : (sp && BG_THEMES.includes(sp.bg) ? sp.bg : globalPrefs.bg),
        dim: (savedProgress && Number.isFinite(Number(savedProgress.dim)))
          ? Math.max(0, Math.min(0.7, Number(savedProgress.dim)))
          : globalPrefs.dim,
        zoom: Math.max(0.5, Math.min(3.5, savedZoom)),
        showThumbs: false,
        filters: defaultFilters(),
      },
    };

    openTabs.push(tabSession);
    activateTab(tabId);
    return tabSession;
  }

  function activateTab(tabId) {
    const found = openTabs.find((t) => t.tabId === tabId);
    if (!found) return;
    activeTabId = tabId;
    activeSession = found;
    renderedVerticalKey = '';
    uiState.gridOpen = false;
    uiState.showingCompletion = false;
    uiState.hudHidden = false;

    document.getElementById('comic-reader-overlay')?.classList.remove('hidden');
    document.body.style.overflow = 'hidden';

    renderTabsBar();
    renderFiltersPanel();
    renderInfoPanel();
    renderGridOverlay();
    renderShortcutsDialog();
    renderReaderViewport({ scrollToVerticalPage: true });
    showHud({ autoHide: true });
  }

  function closeTab(tabId) {
    const idx = openTabs.findIndex((t) => t.tabId === tabId);
    if (idx < 0) return;
    const [removed] = openTabs.splice(idx, 1);

    persistComicProgress(removed, { immediateDesktop: true });
    if (removed.isDesktop && removed.desktopSessionId) {
      const invoke = getTauriInvoke();
      if (invoke) {
        invoke('reader_close_session', { session_id: removed.desktopSessionId }).catch(() => {});
      }
    }

    if (!openTabs.length) {
      closeReader({ skipTabCleanup: true });
      return;
    }

    if (activeTabId === tabId) {
      const nextTab = openTabs[Math.min(idx, openTabs.length - 1)];
      activateTab(nextTab.tabId);
    } else {
      renderTabsBar();
    }
  }

  function closeReader({ skipTabCleanup = false } = {}) {
    clearHudTimers();
    hideScrubberPreview();
    hideMagnifierLens();
    uiState.gridOpen = false;
    uiState.filtersOpen = false;
    uiState.infoOpen = false;
    uiState.shortcutsOpen = false;
    uiState.magnifierOn = false;
    uiState.showingCompletion = false;
    renderedVerticalKey = '';
    preloadedImages.clear();

    for (const url of autoCropCache.values()) {
      try { URL.revokeObjectURL(url); } catch {}
    }
    autoCropCache.clear();

    if (!skipTabCleanup) {
      const invoke = getTauriInvoke();
      while (openTabs.length) {
        const t = openTabs.pop();
        persistComicProgress(t, { immediateDesktop: true });
        if (invoke && t.isDesktop && t.desktopSessionId) {
          invoke('reader_close_session', { session_id: t.desktopSessionId }).catch(() => {});
        }
      }
    }

    renderTabsBar();
    renderFiltersPanel();
    renderInfoPanel();
    renderGridOverlay();
    renderShortcutsDialog();

    document.getElementById('comic-reader-overlay')?.classList.add('hidden');
    document.body.style.overflow = '';
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
    }
    activeTabId = null;
    activeSession = null;
  }

  // --- File System Access API Helpers (Read-Only Lazy Scan) ---
  async function walkDirectoryHandle(dirHandle, depth = 0, out = []) {
    if (!dirHandle || depth > MAX_DIR_DEPTH) return out;
    for await (const entry of dirHandle.values()) {
      if (entry.kind === 'file') {
        if (ALLOWED_EXT_FALLBACK_RE.test(entry.name)) {
          out.push({ name: entry.name, handle: entry });
        }
      } else if (entry.kind === 'directory' && depth < MAX_DIR_DEPTH) {
        await walkDirectoryHandle(entry, depth + 1, out);
      }
    }
    return out;
  }

  async function pickFolderWithFsaOrFallback() {
    const folderInput = document.getElementById('reader-folder-input');
    if (typeof window.showDirectoryPicker === 'function') {
      try {
        const dirHandle = await window.showDirectoryPicker({ mode: 'read' });
        await idbPut(IDB_STORES.handles, { id: 'comics_folder', handle: dirHandle, name: dirHandle.name });
        setStatus(`Reading "${dirHandle.name}"...`);
        const entries = await walkDirectoryHandle(dirHandle);
        await handleFolderHandles(entries, dirHandle.name);
        return;
      } catch (err) {
        if (err && err.name === 'AbortError') return;
      }
    }
    if (folderInput) folderInput.click();
  }

  async function pickFilesWithFsaOrFallback() {
    const fileInput = document.getElementById('reader-file-input');
    if (typeof window.showOpenFilePicker === 'function') {
      try {
        const handles = await window.showOpenFilePicker({
          multiple: true,
          excludeAcceptAllOption: true,
          types: [{
            description: 'Comic Archives & PDFs',
            accept: {
              'application/vnd.comicbook+zip': ['.cbz'],
              'application/vnd.comicbook-rar': ['.cbr'],
              'application/zip': ['.zip'],
              'application/pdf': ['.pdf'],
            },
          }],
        });
        const files = [];
        for (const h of handles) {
          files.push(await h.getFile());
        }
        await handleFiles(files);
        return;
      } catch (err) {
        if (err && err.name === 'AbortError') return;
      }
    }
    if (fileInput) fileInput.click();
  }

  // --- HUD, Preloader & Scrubber Preview ---
  function clearHudTimers() {
    if (hudHideTimer) {
      clearTimeout(hudHideTimer);
      hudHideTimer = null;
    }
  }

  function applyHudVisibility() {
    const overlay = document.getElementById('comic-reader-overlay');
    if (!overlay) return;
    overlay.classList.toggle('is-hud-hidden', !!uiState.hudHidden);
  }

  function hideHud() {
    if (!activeSession || activeSession.pdfUrl || uiState.gridOpen || uiState.filtersOpen || uiState.infoOpen || uiState.shortcutsOpen || uiState.showingCompletion) return;
    uiState.hudHidden = true;
    applyHudVisibility();
  }

  function showHud({ autoHide = true } = {}) {
    uiState.hudHidden = false;
    applyHudVisibility();
    clearHudTimers();
    if (autoHide && activeSession && !activeSession.pdfUrl && !uiState.gridOpen && !uiState.filtersOpen && !uiState.infoOpen && !uiState.shortcutsOpen && !uiState.showingCompletion) {
      hudHideTimer = setTimeout(hideHud, HUD_IDLE_MS);
    }
  }

  function toggleHud() {
    if (uiState.hudHidden) showHud({ autoHide: true });
    else {
      clearHudTimers();
      hideHud();
    }
  }

  function showHudToast(text) {
    const toastEl = document.getElementById('reader-hud-toast');
    if (!toastEl) return;
    toastEl.textContent = text;
    toastEl.classList.remove('hidden');
    if (hudToastTimer) clearTimeout(hudToastTimer);
    hudToastTimer = setTimeout(() => {
      toastEl.classList.add('hidden');
    }, 1400);
  }

  function preloadAdjacentPages(currentIndex, sess) {
    const pages = sess?.pages || [];
    if (!pages.length) return;

    if (sess.isDesktop && sess.desktopSessionId) {
      const invoke = getTauriInvoke();
      if (invoke) {
        invoke('reader_preload_pages', {
          session_id: sess.desktopSessionId,
          page_index: currentIndex,
        }).catch(() => {});
      }
    }

    const indices = [currentIndex - 1, currentIndex + 1, currentIndex + 2, currentIndex + 3];
    const keepUrls = new Set();
    for (const idx of indices) {
      if (idx >= 0 && idx < pages.length && pages[idx]?.url) {
        const url = pages[idx].url;
        keepUrls.add(url);
        if (!preloadedImages.has(url)) {
          const img = new Image();
          img.src = url;
          preloadedImages.set(url, img);
        }
      }
    }
    for (const key of preloadedImages.keys()) {
      if (!keepUrls.has(key)) preloadedImages.delete(key);
    }
  }

  function hideScrubberPreview() {
    const preview = document.getElementById('reader-scrubber-preview');
    if (preview) preview.classList.add('hidden');
  }

  function updateScrubberPreview(clientX, forcedIndex) {
    if (!activeSession || activeSession.pdfUrl) return;
    const pages = activeSession.pages || [];
    const total = pages.length;
    if (!total) return;

    const scrubber = document.getElementById('reader-scrubber');
    const preview = document.getElementById('reader-scrubber-preview');
    const previewImg = document.getElementById('reader-scrubber-preview-img');
    const previewLabel = document.getElementById('reader-scrubber-preview-label');
    if (!scrubber || !preview || !previewImg || !previewLabel) return;

    const rect = scrubber.getBoundingClientRect();
    let idx;
    let anchorX;
    if (typeof forcedIndex === 'number') {
      idx = Math.max(0, Math.min(total - 1, forcedIndex));
      const ratio = total > 1 ? idx / (total - 1) : 0.5;
      anchorX = rect.left + ratio * rect.width;
    } else {
      const ratio = Math.max(0, Math.min(1, (clientX - rect.left) / Math.max(1, rect.width)));
      idx = Math.round(ratio * Math.max(0, total - 1));
      anchorX = clientX;
    }

    const clampedX = Math.max(64, Math.min(window.innerWidth - 64, anchorX));
    preview.style.left = `${clampedX}px`;
    previewImg.src = pages[idx].url;
    previewLabel.textContent = `Page ${idx + 1} / ${total}`;
    preview.classList.remove('hidden');
  }

  // --- SVG Image Filters & Auto-Crop White Margins ---
  function ensureStageReaderInjectedDom() {
    const overlay = document.getElementById('comic-reader-overlay');
    if (!overlay) return;

    if (!document.getElementById('reader-tabs-bar')) {
      const tabsBar = document.createElement('div');
      tabsBar.id = 'reader-tabs-bar';
      tabsBar.className = 'reader-tabs-bar hidden';
      tabsBar.setAttribute('role', 'tablist');
      tabsBar.setAttribute('aria-label', 'Open comics');
      overlay.insertBefore(tabsBar, overlay.querySelector('.reader-topbar'));
    }

    const controls = document.getElementById('reader-image-controls');
    if (controls && !document.getElementById('btn-reader-filters')) {
      const toolsGroup = document.getElementById('btn-reader-thumbs')?.parentElement || controls;
      const fsBtn = document.getElementById('btn-reader-fullscreen');
      const addCtrl = (id, svgHtml, title, onClick) => {
        const b = document.createElement('button');
        b.id = id;
        b.type = 'button';
        b.className = 'reader-tool-btn';
        b.innerHTML = svgHtml;
        b.title = title;
        b.setAttribute('aria-label', title);
        b.addEventListener('click', onClick);
        if (fsBtn && fsBtn.parentElement === toolsGroup) toolsGroup.insertBefore(b, fsBtn);
        else toolsGroup.appendChild(b);
        return b;
      };

      addCtrl(
        'btn-reader-magnifier',
        '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="11" cy="11" r="7"/><line x1="21" y1="21" x2="16.65" y2="16.65"/><line x1="11" y1="8" x2="11" y2="14"/><line x1="8" y1="11" x2="14" y2="11"/></svg>',
        'Magnifier loupe (Z)',
        toggleMagnifier,
      );
      addCtrl(
        'btn-reader-bookmark',
        '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M19 21l-7-5-7 5V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2z"/></svg>',
        'Bookmark page (B)',
        toggleCurrentBookmark,
      );
      addCtrl(
        'btn-reader-filters',
        '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><line x1="4" y1="21" x2="4" y2="14"/><line x1="4" y1="10" x2="4" y2="3"/><line x1="12" y1="21" x2="12" y2="12"/><line x1="12" y1="8" x2="12" y2="3"/><line x1="20" y1="21" x2="20" y2="16"/><line x1="20" y1="12" x2="20" y2="3"/><line x1="1" y1="14" x2="7" y2="14"/><line x1="9" y1="8" x2="15" y2="8"/><line x1="17" y1="16" x2="23" y2="16"/></svg>',
        'Display & image filters (E)',
        toggleFiltersPanel,
      );
      addCtrl(
        'btn-reader-info',
        '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><line x1="12" y1="16" x2="12" y2="12"/><line x1="12" y1="8" x2="12.01" y2="8"/></svg>',
        'Comic info & bookmarks (I)',
        toggleInfoPanel,
      );
      addCtrl(
        'btn-reader-shortcuts',
        '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><path d="M9.09 9a3 3 0 0 1 5.83 1c0 2-3 3-3 3"/><line x1="12" y1="17" x2="12.01" y2="17"/></svg>',
        'Keyboard shortcuts (?)',
        openShortcutsDialog,
      );
    }

    const bottomBar = overlay.querySelector('.reader-bottombar');
    if (bottomBar && !document.getElementById('btn-reader-prev-issue')) {
      const prevBtn = document.getElementById('btn-reader-prev');
      const nextBtn = document.getElementById('btn-reader-next');

      const prevIssueBtn = document.createElement('button');
      prevIssueBtn.id = 'btn-reader-prev-issue';
      prevIssueBtn.type = 'button';
      prevIssueBtn.className = 'icon-btn hidden';
      prevIssueBtn.textContent = '⟪ Prev Issue';
      prevIssueBtn.title = 'Previous issue in series ([)';
      prevIssueBtn.addEventListener('click', () => openAdjacentIssue('prev'));
      if (prevBtn) bottomBar.insertBefore(prevIssueBtn, prevBtn);

      const nextIssueBtn = document.createElement('button');
      nextIssueBtn.id = 'btn-reader-next-issue';
      nextIssueBtn.type = 'button';
      nextIssueBtn.className = 'icon-btn hidden';
      nextIssueBtn.textContent = 'Next Issue ⟫';
      nextIssueBtn.title = 'Next issue in series (])';
      nextIssueBtn.addEventListener('click', () => openAdjacentIssue('next'));
      if (nextBtn && nextBtn.nextSibling) bottomBar.insertBefore(nextIssueBtn, nextBtn.nextSibling);
      else bottomBar.appendChild(nextIssueBtn);
    }

    if (!document.getElementById('panel-reader-svg-defs')) {
      const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
      svg.id = 'panel-reader-svg-defs';
      svg.setAttribute('width', '0');
      svg.setAttribute('height', '0');
      svg.style.position = 'absolute';
      svg.style.pointerEvents = 'none';
      svg.setAttribute('aria-hidden', 'true');
      svg.innerHTML = `
        <defs>
          <filter id="panel-reader-svg-filter" color-interpolation-filters="sRGB">
            <feComponentTransfer>
              <feFuncR id="pr-gamma-r" type="gamma" amplitude="1" exponent="1" offset="0" />
              <feFuncG id="pr-gamma-g" type="gamma" amplitude="1" exponent="1" offset="0" />
              <feFuncB id="pr-gamma-b" type="gamma" amplitude="1" exponent="1" offset="0" />
            </feComponentTransfer>
            <feConvolveMatrix id="pr-sharpen-matrix" order="3" kernelMatrix="0 0 0 0 1 0 0 0 0" preserveAlpha="true" />
          </filter>
        </defs>
      `;
      overlay.appendChild(svg);
    }

    const ensureDiv = (id, cls, role, label) => {
      if (document.getElementById(id)) return;
      const el = document.createElement('div');
      el.id = id;
      el.className = cls + ' hidden';
      if (role) el.setAttribute('role', role);
      if (label) el.setAttribute('aria-label', label);
      overlay.appendChild(el);
    };

    ensureDiv('reader-filters-panel', 'reader-filters-panel', 'dialog', 'Image filters');
    ensureDiv('reader-info-panel', 'reader-info-panel', 'complementary', 'Comic info and bookmarks');
    ensureDiv('reader-magnifier-lens', 'reader-magnifier-lens', null, null);
    ensureDiv('reader-shortcuts-dialog', 'reader-shortcuts-dialog', 'dialog', 'Reader keyboard shortcuts');
  }

  function updateSvgFilterDefs(filters) {
    const exp = (1 / Math.max(0.2, Number(filters.gamma) || 1)).toFixed(3);
    ['pr-gamma-r', 'pr-gamma-g', 'pr-gamma-b'].forEach((id) => {
      document.getElementById(id)?.setAttribute('exponent', exp);
    });
    const matrix = filters.sharpen ? '0 -1 0 -1 5 -1 0 -1 0' : '0 0 0 0 1 0 0 0 0';
    document.getElementById('pr-sharpen-matrix')?.setAttribute('kernelMatrix', matrix);
  }

  function buildImageFilterCss(filters) {
    if (!filters) return '';
    updateSvgFilterDefs(filters);
    const parts = [];
    if (filters.brightness !== 100) parts.push(`brightness(${filters.brightness}%)`);
    if (filters.contrast !== 100) parts.push(`contrast(${filters.contrast}%)`);
    if (filters.invert) parts.push('invert(100%)');
    if (filters.grayscale) parts.push('grayscale(100%)');
    if (Math.abs((filters.gamma || 1) - 1) > 0.01 || filters.sharpen) {
      parts.push('url(#panel-reader-svg-filter)');
    }
    return parts.join(' ');
  }

  function applyFiltersToRenderedImages() {
    const stage = document.getElementById('reader-stage');
    if (!stage || !activeSession) return;
    const cssFilter = buildImageFilterCss(activeSession.state.filters);
    stage.querySelectorAll('.reader-page-img').forEach((img) => {
      img.style.filter = cssFilter;
    });
  }

  async function applyAutoCropToImageElement(img, originalUrl) {
    if (!img || !originalUrl || !activeSession?.state?.filters?.autoCrop) return;
    if (autoCropCache.has(originalUrl)) {
      const cachedUrl = autoCropCache.get(originalUrl);
      if (cachedUrl && img.src !== cachedUrl) img.src = cachedUrl;
      return;
    }

    const analyzeAndCrop = async () => {
      try {
        const w = img.naturalWidth;
        const h = img.naturalHeight;
        if (!w || !h || w < 32 || h < 32) return;

        const sampleCanvas = document.createElement('canvas');
        const scale = Math.min(1, 400 / Math.max(w, h));
        const sw = Math.max(16, Math.round(w * scale));
        const sh = Math.max(16, Math.round(h * scale));
        sampleCanvas.width = sw;
        sampleCanvas.height = sh;
        const sCtx = sampleCanvas.getContext('2d', { willReadFrequently: true });
        if (!sCtx) return;
        sCtx.drawImage(img, 0, 0, sw, sh);
        const data = sCtx.getImageData(0, 0, sw, sh).data;

        const isNearWhite = (x, y) => {
          const i = (y * sw + x) * 4;
          return data[i] >= 238 && data[i + 1] >= 238 && data[i + 2] >= 238;
        };

        const rowIsWhite = (y) => {
          for (let x = 0; x < sw; x += 2) {
            if (!isNearWhite(x, y)) return false;
          }
          return true;
        };
        const colIsWhite = (x, topY, botY) => {
          for (let y = topY; y <= botY; y += 2) {
            if (!isNearWhite(x, y)) return false;
          }
          return true;
        };

        const maxY = Math.floor(sh * 0.18);
        const maxX = Math.floor(sw * 0.18);
        let top = 0;
        while (top < maxY && rowIsWhite(top)) top++;
        let bottom = sh - 1;
        while (bottom > sh - 1 - maxY && rowIsWhite(bottom)) bottom--;
        let left = 0;
        while (left < maxX && colIsWhite(left, top, bottom)) left++;
        let right = sw - 1;
        while (right > sw - 1 - maxX && colIsWhite(right, top, bottom)) right--;

        if (top <= 2 && left <= 2 && bottom >= sh - 3 && right >= sw - 3) {
          autoCropCache.set(originalUrl, originalUrl);
          return;
        }

        const cropX = Math.floor(left / scale);
        const cropY = Math.floor(top / scale);
        const cropW = Math.max(16, Math.ceil((right - left + 1) / scale));
        const cropH = Math.max(16, Math.ceil((bottom - top + 1) / scale));

        const outCanvas = document.createElement('canvas');
        outCanvas.width = cropW;
        outCanvas.height = cropH;
        const oCtx = outCanvas.getContext('2d');
        if (!oCtx) return;
        oCtx.drawImage(img, cropX, cropY, cropW, cropH, 0, 0, cropW, cropH);

        const blob = await new Promise((resolve) => outCanvas.toBlob(resolve, 'image/jpeg', 0.92));
        if (!blob) return;
        const croppedUrl = URL.createObjectURL(blob);
        autoCropCache.set(originalUrl, croppedUrl);
        if (activeSession?.state?.filters?.autoCrop && img.isConnected) {
          img.src = croppedUrl;
        }
      } catch {
        // Gracefully ignore cross-origin or decode errors
      }
    };

    if (img.complete && img.naturalWidth > 0) {
      analyzeAndCrop();
    } else {
      img.addEventListener('load', analyzeAndCrop, { once: true });
    }
  }

  // --- Tabs Bar, Filters Panel, Info Panel, Magnifier, Grid, Completion & Shortcuts ---
  function renderTabsBar() {
    const bar = document.getElementById('reader-tabs-bar');
    if (!bar) return;
    if (openTabs.length <= 1) {
      bar.classList.add('hidden');
      bar.innerHTML = '';
      return;
    }
    bar.classList.remove('hidden');
    bar.innerHTML = openTabs.map((t) => `
      <div class="reader-tab ${t.tabId === activeTabId ? 'is-active' : ''}" role="tab" aria-selected="${t.tabId === activeTabId ? 'true' : 'false'}" data-switch-tab="${escapeHtml(t.tabId)}">
        <span class="reader-tab-title">${escapeHtml(t.title)}</span>
        <button type="button" class="reader-tab-close" data-close-tab="${escapeHtml(t.tabId)}" aria-label="Close ${escapeHtml(t.title)}">✕</button>
      </div>
    `).join('');

    bar.querySelectorAll('[data-switch-tab]').forEach((el) => {
      el.addEventListener('click', (e) => {
        if (e.target.closest('[data-close-tab]')) return;
        activateTab(el.getAttribute('data-switch-tab'));
      });
    });
    bar.querySelectorAll('[data-close-tab]').forEach((btn) => {
      btn.addEventListener('click', (e) => {
        e.stopPropagation();
        closeTab(btn.getAttribute('data-close-tab'));
      });
    });
  }

  function renderFiltersPanel() {
    const panel = document.getElementById('reader-filters-panel');
    const toggleBtn = document.getElementById('btn-reader-filters');
    if (toggleBtn) toggleBtn.classList.toggle('is-active', !!uiState.filtersOpen);
    if (!panel) return;

    if (!uiState.filtersOpen || !activeSession || activeSession.pdfUrl) {
      panel.classList.add('hidden');
      panel.innerHTML = '';
      return;
    }

    const st = activeSession.state;
    const f = st.filters;
    panel.classList.remove('hidden');
    panel.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
        <strong style="font-size:14px;">Display &amp; Filters</strong>
        <button type="button" id="btn-rf-close" class="reader-tool-btn" aria-label="Close filters">✕</button>
      </div>
      <div class="reader-filters-row">
        <span>Canvas Theme</span>
        <div class="reader-bg-swatches" role="group" aria-label="Canvas theme">
          <button type="button" class="reader-bg-swatch ${st.bg === 'charcoal' ? 'is-active' : ''}" data-rf-bg="charcoal"><span class="reader-bg-dot" style="background:#1b1b1f;"></span>Charcoal</button>
          <button type="button" class="reader-bg-swatch ${st.bg === 'black' ? 'is-active' : ''}" data-rf-bg="black"><span class="reader-bg-dot" style="background:#000000;"></span>Black</button>
          <button type="button" class="reader-bg-swatch ${st.bg === 'paper' ? 'is-active' : ''}" data-rf-bg="paper"><span class="reader-bg-dot" style="background:#f3efe6;"></span>Paper</button>
        </div>
      </div>
      <label class="reader-filters-row">
        <span>Screen Dimmer: <strong id="rf-val-dim">${Math.round((st.dim || 0) * 100)}%</strong></span>
        <input id="rf-dim" type="range" min="0" max="0.7" step="0.05" value="${st.dim || 0}" />
      </label>
      <label class="reader-filters-row">
        <span>Brightness: <strong id="rf-val-brightness">${f.brightness}%</strong></span>
        <input id="rf-brightness" type="range" min="50" max="160" step="5" value="${f.brightness}" />
      </label>
      <label class="reader-filters-row">
        <span>Contrast: <strong id="rf-val-contrast">${f.contrast}%</strong></span>
        <input id="rf-contrast" type="range" min="60" max="170" step="5" value="${f.contrast}" />
      </label>
      <label class="reader-filters-row">
        <span>Gamma: <strong id="rf-val-gamma">${f.gamma.toFixed(1)}</strong></span>
        <input id="rf-gamma" type="range" min="0.5" max="2.0" step="0.1" value="${f.gamma}" />
      </label>
      <label style="display:flex;align-items:center;justify-content:space-between;font-size:13px;cursor:pointer;">
        <span>Sharpen</span>
        <input id="rf-sharpen" type="checkbox" class="a11y-check" ${f.sharpen ? 'checked' : ''} />
      </label>
      <label style="display:flex;align-items:center;justify-content:space-between;font-size:13px;cursor:pointer;">
        <span>Auto-crop white margins</span>
        <input id="rf-autocrop" type="checkbox" class="a11y-check" ${f.autoCrop ? 'checked' : ''} />
      </label>
      <label style="display:flex;align-items:center;justify-content:space-between;font-size:13px;cursor:pointer;">
        <span>Invert colors</span>
        <input id="rf-invert" type="checkbox" class="a11y-check" ${f.invert ? 'checked' : ''} />
      </label>
      <label style="display:flex;align-items:center;justify-content:space-between;font-size:13px;cursor:pointer;">
        <span>Grayscale</span>
        <input id="rf-grayscale" type="checkbox" class="a11y-check" ${f.grayscale ? 'checked' : ''} />
      </label>
      <label style="display:flex;align-items:center;justify-content:space-between;font-size:13px;cursor:pointer;">
        <span>Page-turn animation</span>
        <input id="rf-pageturn" type="checkbox" class="a11y-check" ${uiState.pageTurnAnim ? 'checked' : ''} />
      </label>
      <div style="display:flex;gap:8px;justify-content:flex-end;">
        <button type="button" id="btn-rf-reset" class="panel-btn panel-btn--secondary" style="min-height:34px;padding:4px 12px;font-size:12px;">Reset Filters</button>
      </div>
    `;

    document.getElementById('btn-rf-close')?.addEventListener('click', () => {
      uiState.filtersOpen = false;
      renderFiltersPanel();
      showHud({ autoHide: true });
    });

    panel.querySelectorAll('[data-rf-bg]').forEach((btn) => {
      btn.addEventListener('click', () => {
        st.bg = btn.getAttribute('data-rf-bg');
        saveSeriesPrefs(activeSession);
        renderFiltersPanel();
        renderReaderViewport();
      });
    });

    document.getElementById('rf-dim')?.addEventListener('input', (e) => {
      st.dim = parseFloat(e.target.value) || 0;
      const valEl = document.getElementById('rf-val-dim');
      if (valEl) valEl.textContent = `${Math.round(st.dim * 100)}%`;
      const dimLayer = document.getElementById('reader-dim-layer');
      if (dimLayer) dimLayer.style.opacity = String(st.dim);
      persistComicProgress(activeSession);
    });

    const wireRange = (id, key, fmt) => {
      document.getElementById(id)?.addEventListener('input', (e) => {
        f[key] = parseFloat(e.target.value);
        const valEl = document.getElementById(`rf-val-${key}`);
        if (valEl) valEl.textContent = fmt(f[key]);
        applyFiltersToRenderedImages();
      });
    };
    wireRange('rf-brightness', 'brightness', (v) => `${v}%`);
    wireRange('rf-contrast', 'contrast', (v) => `${v}%`);
    wireRange('rf-gamma', 'gamma', (v) => v.toFixed(1));

    const wireCheck = (id, key, rerender = false) => {
      document.getElementById(id)?.addEventListener('change', (e) => {
        f[key] = !!e.target.checked;
        if (rerender) {
          renderedVerticalKey = '';
          renderReaderViewport();
        } else {
          applyFiltersToRenderedImages();
        }
      });
    };
    wireCheck('rf-sharpen', 'sharpen', false);
    wireCheck('rf-autocrop', 'autoCrop', true);
    wireCheck('rf-invert', 'invert', false);
    wireCheck('rf-grayscale', 'grayscale', false);

    document.getElementById('rf-pageturn')?.addEventListener('change', (e) => {
      uiState.pageTurnAnim = !!e.target.checked;
      saveReaderPrefs(activeSession.state);
    });

    document.getElementById('btn-rf-reset')?.addEventListener('click', () => {
      const hadAutoCrop = !!f.autoCrop;
      activeSession.state.filters = defaultFilters();
      renderFiltersPanel();
      if (hadAutoCrop) {
        renderedVerticalKey = '';
        renderReaderViewport();
      } else {
        applyFiltersToRenderedImages();
      }
    });
  }

  function toggleFiltersPanel() {
    if (!activeSession || activeSession.pdfUrl) return;
    uiState.filtersOpen = !uiState.filtersOpen;
    if (uiState.filtersOpen) uiState.infoOpen = false;
    renderFiltersPanel();
    renderInfoPanel();
    showHud({ autoHide: !uiState.filtersOpen });
  }

  function renderInfoPanel() {
    const panel = document.getElementById('reader-info-panel');
    const toggleBtn = document.getElementById('btn-reader-info');
    if (toggleBtn) toggleBtn.classList.toggle('is-active', !!uiState.infoOpen);
    if (!panel) return;

    if (!uiState.infoOpen || !activeSession) {
      panel.classList.add('hidden');
      panel.innerHTML = '';
      return;
    }

    const sess = activeSession;
    const st = sess.state;
    const pages = sess.pages || [];
    const total = pages.length;
    const pct = total > 0 ? Math.round(((st.page + 1) / total) * 100) : 0;
    const bookmarks = normalizeBookmarks(sess.bookmarks);
    const isBookmarked = bookmarks.some((b) => b.page === st.page);

    panel.classList.remove('hidden');
    panel.innerHTML = `
      <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
        <strong style="font-size:16px;">Comic Info</strong>
        <button type="button" id="btn-ri-close" class="icon-btn" aria-label="Close info panel">✕</button>
      </div>
      <div style="display:flex;flex-direction:column;gap:6px;">
        <div style="font-size:15px;font-weight:700;">${escapeHtml(sess.title)}</div>
        <div class="reader-page-info" style="font-size:12px;">
          ${[
            sess.series ? `Series: ${sess.series}` : '',
            sess.issueNum ? `#${sess.issueNum}` : '',
            sess.publisher || '',
            sess.year ? String(sess.year) : '',
            sess.format,
          ].filter(Boolean).map(escapeHtml).join(' · ')}
        </div>
        ${sess.creators ? `<div style="font-size:12px;color:var(--panel-text-secondary);">Creators: ${escapeHtml(sess.creators)}</div>` : ''}
        ${sess.summary ? `<p style="margin:4px 0 0;font-size:12px;line-height:1.5;color:var(--panel-text-secondary);">${escapeHtml(sess.summary)}</p>` : ''}
      </div>
      ${total ? `
        <div style="display:flex;flex-direction:column;gap:6px;">
          <div style="display:flex;justify-content:space-between;font-size:12px;">
            <span>Progress</span>
            <span class="reader-page-info">Page ${st.page + 1} / ${total} (${pct}%)</span>
          </div>
          <div class="progress-track"><div class="progress-fill" style="width:${pct}%"></div></div>
        </div>
      ` : ''}
      ${!sess.pdfUrl ? `
        <div style="display:flex;flex-direction:column;gap:8px;">
          <div style="display:flex;align-items:center;justify-content:space-between;">
            <strong style="font-size:13px;">Bookmarks (${bookmarks.length})</strong>
            <button type="button" id="btn-ri-toggle-bm" class="panel-btn panel-btn--secondary" style="min-height:32px;padding:4px 10px;font-size:12px;">
              ${isBookmarked ? '★ Remove Page ' + (st.page + 1) : '☆ Bookmark Page ' + (st.page + 1)}
            </button>
          </div>
          <div style="display:flex;flex-direction:column;gap:6px;">
            ${bookmarks.length ? bookmarks.map((b) => `
              <div style="display:flex;align-items:center;justify-content:space-between;gap:6px;padding:6px 10px;border-radius:8px;background:var(--panel-surface-raised);">
                <button type="button" class="list-item-btn" style="flex:1;text-align:left;background:transparent;border:0;color:inherit;cursor:pointer;font-size:12px;" data-ri-jump="${b.page}">
                  ${escapeHtml(b.label)}
                </button>
                <button type="button" class="tool-btn" data-ri-del-bm="${b.page}" aria-label="Remove bookmark">✕</button>
              </div>
            `).join('') : '<span style="font-size:12px;color:var(--panel-text-muted);">No bookmarks yet. Press B to bookmark the current page.</span>'}
          </div>
        </div>
        <div style="display:flex;flex-direction:column;gap:8px;">
          <strong style="font-size:13px;">Pages</strong>
          <div style="display:grid;grid-template-columns:repeat(3,minmax(0,1fr));gap:8px;">
            ${pages.map((pg, idx) => `
              <button type="button" class="reader-thumb-btn ${idx === st.page ? 'is-active' : ''}" style="width:100%;" data-ri-thumb="${idx}">
                <img src="${escapeHtml(pg.url)}" alt="Page ${idx + 1}" loading="lazy" />
                <span>${idx + 1}</span>
              </button>
            `).join('')}
          </div>
        </div>
      ` : ''}
    `;

    document.getElementById('btn-ri-close')?.addEventListener('click', () => {
      uiState.infoOpen = false;
      renderInfoPanel();
      showHud({ autoHide: true });
    });
    document.getElementById('btn-ri-toggle-bm')?.addEventListener('click', () => toggleCurrentBookmark());

    panel.querySelectorAll('[data-ri-jump]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const pg = parseInt(btn.getAttribute('data-ri-jump'), 10);
        if (Number.isFinite(pg)) {
          uiState.showingCompletion = false;
          sess.state.page = pg;
          renderReaderViewport({ scrollToVerticalPage: true });
          renderInfoPanel();
        }
      });
    });

    panel.querySelectorAll('[data-ri-del-bm]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const pg = parseInt(btn.getAttribute('data-ri-del-bm'), 10);
        if (Number.isFinite(pg)) toggleBookmarkAtPage(pg);
      });
    });

    panel.querySelectorAll('[data-ri-thumb]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const pg = parseInt(btn.getAttribute('data-ri-thumb'), 10);
        if (Number.isFinite(pg)) {
          uiState.showingCompletion = false;
          sess.state.page = pg;
          renderReaderViewport({ scrollToVerticalPage: true });
          renderInfoPanel();
        }
      });
    });
  }

  function toggleInfoPanel() {
    if (!activeSession) return;
    uiState.infoOpen = !uiState.infoOpen;
    if (uiState.infoOpen) uiState.filtersOpen = false;
    renderInfoPanel();
    renderFiltersPanel();
    showHud({ autoHide: !uiState.infoOpen });
  }

  async function toggleBookmarkAtPage(targetPage) {
    if (!activeSession || activeSession.pdfUrl) return;
    const sess = activeSession;
    const pg = Math.max(0, Number(targetPage) || 0);
    const label = `Page ${pg + 1}`;
    const wasBookmarked = normalizeBookmarks(sess.bookmarks).some((b) => b.page === pg);

    if (sess.isDesktop && sess.comicId != null) {
      const invoke = getTauriInvoke();
      if (invoke) {
        try {
          const updated = await invoke('reader_toggle_bookmark', {
            comic_id: Number(sess.comicId),
            page: pg,
            label,
          });
          sess.bookmarks = normalizeBookmarks(updated);
        } catch {}
      }
    } else {
      const list = normalizeBookmarks(sess.bookmarks);
      sess.bookmarks = wasBookmarked
        ? list.filter((b) => b.page !== pg)
        : normalizeBookmarks([...list, { page: pg, label }]);
      await persistComicProgress(sess);
    }

    updateBookmarkButtonState();
    if (uiState.infoOpen) renderInfoPanel();
    showHudToast(wasBookmarked ? `Bookmark removed (Page ${pg + 1})` : `Bookmarked Page ${pg + 1}`);
  }

  function toggleCurrentBookmark() {
    if (!activeSession) return;
    toggleBookmarkAtPage(activeSession.state.page);
  }

  function updateBookmarkButtonState() {
    const btn = document.getElementById('btn-reader-bookmark');
    if (!btn || !activeSession) return;
    const active = normalizeBookmarks(activeSession.bookmarks).some((b) => b.page === activeSession.state.page);
    const svgPath = btn.querySelector('path');
    if (svgPath) svgPath.setAttribute('fill', active ? 'currentColor' : 'none');
    btn.classList.toggle('is-active', active);
    btn.setAttribute('aria-pressed', active ? 'true' : 'false');
  }

  // --- Magnifier Loupe ---
  function hideMagnifierLens() {
    const lens = document.getElementById('reader-magnifier-lens');
    if (lens) lens.classList.add('hidden');
  }

  function toggleMagnifier() {
    if (!activeSession || activeSession.pdfUrl) return;
    uiState.magnifierOn = !uiState.magnifierOn;
    document.getElementById('btn-reader-magnifier')?.classList.toggle('is-active', uiState.magnifierOn);
    if (!uiState.magnifierOn) hideMagnifierLens();
    showHudToast(uiState.magnifierOn ? 'Magnifier Loupe ON (2.2x)' : 'Magnifier Loupe OFF');
  }

  function updateMagnifierAtPointer(clientX, clientY) {
    const lens = document.getElementById('reader-magnifier-lens');
    const stage = document.getElementById('reader-stage');
    if (!lens || !stage || !uiState.magnifierOn || !activeSession || activeSession.pdfUrl || uiState.showingCompletion) {
      hideMagnifierLens();
      return;
    }
    const imgs = Array.from(stage.querySelectorAll('.reader-page-img'));
    const hit = imgs.find((img) => {
      const r = img.getBoundingClientRect();
      return clientX >= r.left && clientX <= r.right && clientY >= r.top && clientY <= r.bottom;
    });
    if (!hit) {
      hideMagnifierLens();
      return;
    }
    const rect = hit.getBoundingClientRect();
    const zoom = 2.2;
    const half = 90;
    const relX = clientX - rect.left;
    const relY = clientY - rect.top;

    lens.style.left = `${clientX}px`;
    lens.style.top = `${clientY}px`;
    lens.style.backgroundImage = `url("${hit.src}")`;
    lens.style.backgroundSize = `${rect.width * zoom}px ${rect.height * zoom}px`;
    lens.style.backgroundPosition = `${-(relX * zoom - half)}px ${-(relY * zoom - half)}px`;
    lens.style.filter = hit.style.filter || '';
    lens.classList.remove('hidden');
  }

  // --- Series Navigation & Completion Card ---
  async function openAdjacentIssue(direction) {
    if (!activeSession) return;
    const target = direction === 'prev' ? activeSession.prevComic : activeSession.nextComic;
    if (!target) {
      showHudToast(direction === 'prev' ? 'No previous issue in series' : 'No next issue in series');
      return;
    }
    await openDesktopComic(target.id);
  }

  function updateAdjacentIssueButtons() {
    const prevBtn = document.getElementById('btn-reader-prev-issue');
    const nextBtn = document.getElementById('btn-reader-next-issue');
    if (prevBtn) prevBtn.classList.toggle('hidden', !(activeSession && activeSession.prevComic));
    if (nextBtn) nextBtn.classList.toggle('hidden', !(activeSession && activeSession.nextComic));
  }

  function renderCompletionCard() {
    const stage = document.getElementById('reader-stage');
    if (!stage || !activeSession) return;
    const sess = activeSession;
    const nextIssue = sess.nextComic;
    const total = sess.pages?.length || sess.totalPages || 0;

    stage.className = 'reader-stage';
    stage.innerHTML = `
      <div class="reader-completion-card">
        <span class="next-guide-kicker">Issue Complete</span>
        <h2 style="margin:0;font-size:20px;">${escapeHtml(sess.title)}</h2>
        <p style="margin:0;font-size:13px;color:var(--panel-text-secondary);">Finished all ${total} pages.</p>
        <div style="display:flex;flex-wrap:wrap;gap:10px;justify-content:center;width:100%;margin-top:8px;">
          <button type="button" id="btn-comp-mark-done" class="panel-btn panel-btn--primary">✓ Mark Done</button>
          ${nextIssue ? `<button type="button" id="btn-comp-next-issue" class="panel-btn panel-btn--secondary">Open Next: ${escapeHtml(nextIssue.title)}</button>` : ''}
          ${!nextIssue && window.PanelApp?.selectTrack ? `<button type="button" id="btn-comp-guide" class="panel-btn panel-btn--secondary">Open Reading Guide</button>` : ''}
          <button type="button" id="btn-comp-library" class="panel-btn panel-btn--secondary">Back to Library</button>
          <button type="button" id="btn-comp-stay" class="panel-btn panel-btn--tertiary">Stay on Last Page</button>
        </div>
      </div>
    `;

    document.getElementById('btn-comp-mark-done')?.addEventListener('click', async () => {
      sess.state.page = Math.max(0, total - 1);
      await persistComicProgress(sess, { immediateDesktop: true, explicitReadStatus: 'finished' });
      showToast(`Marked "${sess.title}" as finished!`, 'success');
      showHudToast('Marked Done');
    });
    document.getElementById('btn-comp-next-issue')?.addEventListener('click', () => openAdjacentIssue('next'));
    document.getElementById('btn-comp-guide')?.addEventListener('click', () => {
      closeReader();
      window.PanelApp?.selectTrack?.('all');
    });
    document.getElementById('btn-comp-library')?.addEventListener('click', () => closeReader());
    document.getElementById('btn-comp-stay')?.addEventListener('click', () => {
      uiState.showingCompletion = false;
      renderReaderViewport({ scrollToVerticalPage: true });
    });
  }

  // --- Grid Overlay & Shortcuts Cheat Sheet ---
  function renderGridOverlay() {
    const gridEl = document.getElementById('reader-grid-overlay');
    if (!gridEl) return;

    if (!uiState.gridOpen || !activeSession || activeSession.pdfUrl) {
      gridEl.classList.add('hidden');
      gridEl.innerHTML = '';
      return;
    }

    const pages = activeSession.pages || [];
    const curPage = activeSession.state.page;
    gridEl.classList.remove('hidden');
    gridEl.innerHTML = `
      <div class="reader-grid-header">
        <div>
          <div class="reader-doc-title" style="max-width:none;">${escapeHtml(activeSession.title)}</div>
          <div class="reader-page-info">${pages.length} pages · Currently on Page ${curPage + 1}</div>
        </div>
        <button type="button" id="btn-reader-grid-close" class="icon-btn" aria-label="Close page grid">✕ Close</button>
      </div>
      <div class="reader-grid-items">
        ${pages.map((pg, idx) => `
          <button type="button" class="reader-grid-item ${idx === curPage ? 'is-active' : ''}" data-grid-page="${idx}">
            <img src="${escapeHtml(pg.url)}" alt="Page ${idx + 1}" loading="lazy" />
            <span>Page ${idx + 1}</span>
          </button>
        `).join('')}
      </div>
    `;

    document.getElementById('btn-reader-grid-close')?.addEventListener('click', closeGridOverlay);
    gridEl.querySelectorAll('[data-grid-page]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const idx = parseInt(btn.getAttribute('data-grid-page'), 10);
        if (Number.isFinite(idx)) {
          uiState.showingCompletion = false;
          activeSession.state.page = idx;
          closeGridOverlay();
          renderReaderViewport({ scrollToVerticalPage: true });
        }
      });
    });

    const activeBtn = gridEl.querySelector('.reader-grid-item.is-active');
    if (activeBtn && typeof activeBtn.scrollIntoView === 'function') {
      activeBtn.scrollIntoView({ block: 'center' });
    }
  }

  function openGridOverlay() {
    if (!activeSession || activeSession.pdfUrl) return;
    uiState.gridOpen = true;
    clearHudTimers();
    showHud({ autoHide: false });
    renderGridOverlay();
  }

  function closeGridOverlay() {
    uiState.gridOpen = false;
    renderGridOverlay();
    showHud({ autoHide: true });
  }

  function toggleGridOverlay() {
    if (uiState.gridOpen) closeGridOverlay();
    else openGridOverlay();
  }

  function renderShortcutsDialog() {
    const dlg = document.getElementById('reader-shortcuts-dialog');
    if (!dlg) return;
    if (!uiState.shortcutsOpen) {
      dlg.classList.add('hidden');
      dlg.innerHTML = '';
      return;
    }

    const map = getShortcuts();
    dlg.classList.remove('hidden');
    dlg.innerHTML = `
      <div class="reader-shortcuts-card">
        <div style="display:flex;align-items:center;justify-content:space-between;gap:8px;">
          <h3 style="margin:0;font-size:18px;">Reader Keyboard Shortcuts</h3>
          <button type="button" id="btn-rs-close" class="icon-btn" aria-label="Close shortcuts">✕</button>
        </div>
        <div style="display:flex;flex-direction:column;gap:8px;">
          ${Object.keys(DEFAULT_SHORTCUTS).map((act) => {
            const keyLabel = map[act] === ' ' ? 'Space' : map[act];
            return `
              <div class="shortcut-row">
                <span style="font-size:13px;font-weight:600;">${escapeHtml(SHORTCUT_LABELS[act] || act)}</span>
                <kbd class="palette-kbd">${escapeHtml(keyLabel)}</kbd>
              </div>
            `;
          }).join('')}
          <div class="shortcut-row">
            <span style="font-size:13px;font-weight:600;">First / Last Page</span>
            <kbd class="palette-kbd">Home / End</kbd>
          </div>
          <div class="shortcut-row">
            <span style="font-size:13px;font-weight:600;">Middle-Click Pan</span>
            <kbd class="palette-kbd">Middle Drag</kbd>
          </div>
          <div class="shortcut-row">
            <span style="font-size:13px;font-weight:600;">Close Overlay / Reader</span>
            <kbd class="palette-kbd">Esc</kbd>
          </div>
        </div>
        <div style="display:flex;justify-content:space-between;align-items:center;gap:8px;flex-wrap:wrap;">
          <span style="font-size:12px;color:var(--panel-text-muted);">Rebind keys in Settings → Reading &amp; Display.</span>
          <button type="button" id="btn-rs-reset" class="panel-btn panel-btn--secondary" style="min-height:34px;padding:4px 12px;font-size:12px;">Reset Defaults</button>
        </div>
      </div>
    `;

    document.getElementById('btn-rs-close')?.addEventListener('click', closeShortcutsDialog);
    document.getElementById('btn-rs-reset')?.addEventListener('click', () => {
      resetShortcuts();
      showToast('Reader shortcuts reset to defaults');
    });
    dlg.onclick = (e) => {
      if (e.target === dlg) closeShortcutsDialog();
    };
  }

  function openShortcutsDialog() {
    uiState.shortcutsOpen = true;
    clearHudTimers();
    showHud({ autoHide: false });
    renderShortcutsDialog();
  }

  function closeShortcutsDialog() {
    uiState.shortcutsOpen = false;
    renderShortcutsDialog();
    showHud({ autoHide: true });
  }

  // --- Viewport Rendering ---
  function updateReaderChrome(total, p) {
    const st = getActiveState();
    const pageInfoEl = document.getElementById('reader-page-info');
    const bottomCounter = document.getElementById('reader-bottom-page-counter');
    const scrubber = document.getElementById('reader-scrubber');
    const zoomLabel = document.getElementById('reader-zoom-label');
    const thumbsBtn = document.getElementById('btn-reader-thumbs');
    const edgePrev = document.getElementById('btn-reader-edge-prev');
    const edgeNext = document.getElementById('btn-reader-edge-next');

    const label = `${p + 1} / ${total}`;
    if (pageInfoEl) pageInfoEl.textContent = label;
    if (bottomCounter) bottomCounter.textContent = label;
    if (scrubber) {
      scrubber.min = '0';
      scrubber.max = String(Math.max(0, total - 1));
      scrubber.value = String(p);
      const pct = total > 1 ? ((p / (total - 1)) * 100).toFixed(1) : '100';
      scrubber.style.setProperty('--scrubber-pct', `${pct}%`);
    }
    if (zoomLabel) zoomLabel.textContent = Math.round(st.zoom * 100) + '%';

    document.querySelectorAll('[data-reader-fit]').forEach((btn) => {
      const active = btn.getAttribute('data-reader-fit') === st.fit;
      btn.classList.toggle('is-active', active);
      btn.setAttribute('aria-pressed', active ? 'true' : 'false');
    });
    document.querySelectorAll('[data-reader-mode]').forEach((btn) => {
      const active = btn.getAttribute('data-reader-mode') === st.mode;
      btn.classList.toggle('is-active', active);
      btn.setAttribute('aria-pressed', active ? 'true' : 'false');
    });
    if (thumbsBtn) {
      thumbsBtn.classList.toggle('is-active', !!st.showThumbs);
      thumbsBtn.setAttribute('aria-pressed', st.showThumbs ? 'true' : 'false');
    }
    const hideEdge = st.mode === 'vertical' || !!activeSession?.pdfUrl || !!uiState.showingCompletion;
    edgePrev?.classList.toggle('hidden', hideEdge);
    edgeNext?.classList.toggle('hidden', hideEdge);

    updateBookmarkButtonState();
    updateAdjacentIssueButtons();
  }

  function renderReaderViewport(opts = {}) {
    if (!activeSession) return;
    const sess = activeSession;
    const st = sess.state;
    const overlay = document.getElementById('comic-reader-overlay');
    const titleEl = document.getElementById('reader-doc-title');
    const pageInfoEl = document.getElementById('reader-page-info');
    const stage = document.getElementById('reader-stage');
    const dimLayer = document.getElementById('reader-dim-layer');
    const thumbsBar = document.getElementById('reader-thumbs-bar');
    const controlsWrap = document.getElementById('reader-image-controls');
    const edgePrev = document.getElementById('btn-reader-edge-prev');
    const edgeNext = document.getElementById('btn-reader-edge-next');
    if (!overlay || !stage) return;

    overlay.setAttribute('data-reader-bg', st.bg);
    if (dimLayer) dimLayer.style.opacity = String(st.dim);
    if (titleEl) titleEl.textContent = sess.title;
    updateAdjacentIssueButtons();

    if (sess.pdfUrl) {
      renderedVerticalKey = '';
      if (pageInfoEl) pageInfoEl.textContent = 'PDF';
      controlsWrap?.classList.add('hidden');
      thumbsBar?.classList.add('hidden');
      edgePrev?.classList.add('hidden');
      edgeNext?.classList.add('hidden');
      stage.className = 'reader-stage';
      stage.innerHTML = `<iframe src="${escapeHtml(sess.pdfUrl)}" class="reader-pdf-frame" title="${escapeHtml(sess.title)}"></iframe>`;
      showHud({ autoHide: false });
      return;
    }

    controlsWrap?.classList.remove('hidden');

    if (uiState.showingCompletion) {
      renderedVerticalKey = '';
      edgePrev?.classList.add('hidden');
      edgeNext?.classList.add('hidden');
      renderCompletionCard();
      showHud({ autoHide: false });
      return;
    }

    const pages = sess.pages || [];
    const total = pages.length;
    if (!total) return;

    const p = Math.max(0, Math.min(st.page, total - 1));
    st.page = p;

    updateReaderChrome(total, p);
    persistComicProgress(sess);
    preloadAdjacentPages(p, sess);
    if (uiState.infoOpen) renderInfoPanel();

    if (uiState.hudHidden) {
      showHudToast(`Page ${p + 1} of ${total}`);
    }

    const fitCls = `is-${st.fit}`;
    const isZoomed = Math.abs(st.zoom - 1) >= 0.01;
    const modeCls = st.mode === 'vertical' ? 'vertical' : (st.mode === 'double' ? 'double' : 'single');
    const stageClass = `reader-stage is-${modeCls} ${fitCls}${isZoomed ? ' is-zoomed' : ''}`;
    const animCls = (uiState.pageTurnAnim && animateNextTurn) ? ' reader-page-anim' : '';
    animateNextTurn = false;
    const zoomStyle = isZoomed ? `transform: scale(${st.zoom}); transform-origin: top center;` : '';
    const filterCss = buildImageFilterCss(st.filters);
    const filterStyle = filterCss ? ` filter: ${filterCss};` : '';
    stage.style.cursor = st.zoom > 1.05 ? 'grab' : '';

    if (st.mode === 'vertical') {
      const vKey = `${sess.tabId}::vertical::${st.fit}::${st.zoom}::${st.filters.autoCrop ? 'crop' : 'raw'}`;
      stage.className = stageClass;
      if (renderedVerticalKey !== vKey) {
        renderedVerticalKey = vKey;
        stage.innerHTML = pages.map((pg, idx) => `
          <img src="${escapeHtml(pg.url)}" alt="Page ${idx + 1}" data-vpage-idx="${idx}" data-orig-url="${escapeHtml(pg.url)}" class="reader-page-img ${fitCls}" style="${zoomStyle}${filterStyle}" loading="lazy" />
        `).join('');
        if (st.filters.autoCrop) {
          stage.querySelectorAll('.reader-page-img').forEach((img) => {
            applyAutoCropToImageElement(img, img.getAttribute('data-orig-url'));
          });
        }
      } else {
        applyFiltersToRenderedImages();
      }
      if (opts.scrollToVerticalPage) {
        const targetImg = stage.querySelector(`[data-vpage-idx="${p}"]`);
        if (targetImg && typeof targetImg.scrollIntoView === 'function') {
          targetImg.scrollIntoView({ behavior: 'auto', block: 'start' });
        }
      }
    } else if (st.mode === 'double') {
      renderedVerticalKey = '';
      stage.className = stageClass;
      const second = p + 1 < total ? pages[p + 1] : null;
      stage.innerHTML = `
        <div class="reader-spread${animCls}" style="${zoomStyle}">
          <img src="${escapeHtml(pages[p].url)}" data-orig-url="${escapeHtml(pages[p].url)}" alt="Page ${p + 1}" class="reader-page-img ${fitCls}" style="${filterStyle}" />
          ${second ? `<img src="${escapeHtml(second.url)}" data-orig-url="${escapeHtml(second.url)}" alt="Page ${p + 2}" class="reader-page-img ${fitCls}" style="${filterStyle}" />` : ''}
        </div>
      `;
      stage.scrollTop = 0;
      stage.scrollLeft = 0;
      if (st.filters.autoCrop) {
        stage.querySelectorAll('.reader-page-img').forEach((img) => {
          applyAutoCropToImageElement(img, img.getAttribute('data-orig-url'));
        });
      }
    } else {
      renderedVerticalKey = '';
      stage.className = stageClass;
      stage.innerHTML = `<img src="${escapeHtml(pages[p].url)}" data-orig-url="${escapeHtml(pages[p].url)}" alt="Page ${p + 1}" class="reader-page-img ${fitCls}${animCls}" style="${zoomStyle}${filterStyle}" />`;
      stage.scrollTop = 0;
      stage.scrollLeft = 0;
      if (st.filters.autoCrop) {
        const img = stage.querySelector('.reader-page-img');
        if (img) applyAutoCropToImageElement(img, pages[p].url);
      }
    }

    if (st.showThumbs && thumbsBar) {
      thumbsBar.classList.remove('hidden');
      thumbsBar.innerHTML = pages.map((pg, idx) => `
        <button type="button" class="reader-thumb-btn ${idx === p ? 'is-active' : ''}" data-thumb-idx="${idx}">
          <img src="${escapeHtml(pg.url)}" alt="Page ${idx + 1}" loading="lazy" />
          <span>${idx + 1}</span>
        </button>
      `).join('');
      thumbsBar.querySelectorAll('[data-thumb-idx]').forEach((btn) => {
        btn.addEventListener('click', () => {
          uiState.showingCompletion = false;
          st.page = parseInt(btn.getAttribute('data-thumb-idx'), 10);
          renderReaderViewport({ scrollToVerticalPage: true });
        });
      });
      thumbsBar.querySelector('.is-active')?.scrollIntoView({ behavior: 'auto', block: 'nearest', inline: 'center' });
    } else if (thumbsBar) {
      thumbsBar.classList.add('hidden');
    }
  }

  function advanceReading(delta) {
    if (!activeSession || !activeSession.pages || !activeSession.pages.length) return;
    const st = activeSession.state;
    const total = activeSession.pages.length;
    const mult = st.mode === 'double' ? 2 : 1;

    if (uiState.showingCompletion) {
      if (delta < 0) {
        uiState.showingCompletion = false;
        renderReaderViewport({ scrollToVerticalPage: true });
      }
      return;
    }

    if (delta > 0 && st.page >= total - 1) {
      uiState.showingCompletion = true;
      renderReaderViewport();
      return;
    }

    const next = Math.max(0, Math.min(total - 1, st.page + delta * mult));
    if (next !== st.page) {
      st.page = next;
      animateNextTurn = true;
      renderReaderViewport({ scrollToVerticalPage: true });
    } else if (uiState.hudHidden) {
      showHudToast(`Page ${st.page + 1} of ${total}`);
    }
  }

  function stepVisual(visualDelta) {
    const logicalDelta = getActiveState().mode === 'rtl' ? -visualDelta : visualDelta;
    advanceReading(logicalDelta);
  }

  function setZoom(nextZoom, { liveOnly = false } = {}) {
    if (!activeSession) return;
    const st = activeSession.state;
    const clamped = Math.max(0.5, Math.min(3.5, +Number(nextZoom).toFixed(2)));
    st.zoom = clamped;
    if (liveOnly) {
      const stage = document.getElementById('reader-stage');
      const zoomLabel = document.getElementById('reader-zoom-label');
      if (zoomLabel) zoomLabel.textContent = Math.round(clamped * 100) + '%';
      if (stage) {
        const isZoomed = Math.abs(clamped - 1) >= 0.01;
        stage.classList.toggle('is-zoomed', isZoomed);
        stage.style.cursor = clamped > 1.05 ? 'grab' : '';
        stage.querySelectorAll('.reader-page-img, .reader-spread').forEach((el) => {
          if (st.mode === 'double' && el.classList.contains('reader-page-img')) return;
          if (isZoomed) {
            el.style.transform = `scale(${clamped})`;
            el.style.transformOrigin = 'top center';
          } else {
            el.style.transform = '';
            el.style.transformOrigin = '';
          }
        });
      }
      return;
    }
    renderReaderViewport();
  }

  function toggleFullscreen() {
    const overlay = document.getElementById('comic-reader-overlay');
    if (!overlay) return;
    if (!document.fullscreenElement) {
      overlay.requestFullscreen && overlay.requestFullscreen().catch(() => {});
    } else {
      document.exitFullscreen().catch(() => {});
    }
  }

  function switchLibSubTab(tab) {
    libSubTab = tab;
    const comicsPane = document.getElementById('reader-comics-pane');
    const listsPane = document.getElementById('reader-lists-pane');
    if (comicsPane) comicsPane.classList.toggle('hidden', tab !== 'comics');
    if (listsPane) listsPane.classList.toggle('hidden', tab !== 'lists');
    document.querySelectorAll('[data-lib-tab]').forEach((b) => {
      b.classList.toggle('is-active', b.getAttribute('data-lib-tab') === tab);
    });
    if (tab === 'lists') renderLists();
    else refreshLibraryUI();
  }

  function matchesBinding(e, binding) {
    if (!binding) return false;
    if (binding.length === 1 && /^[a-z]$/i.test(binding)) {
      return e.key.toLowerCase() === binding.toLowerCase();
    }
    return e.key === binding;
  }

  // --- Initialization & Event Wiring ---
  function init() {
    ensureStageReaderInjectedDom();

    const fileInput = document.getElementById('reader-file-input');
    const folderInput = document.getElementById('reader-folder-input');
    const dropzone = document.getElementById('reader-dropzone');

    if (fileInput) {
      fileInput.addEventListener('change', (e) => {
        handleFiles(e.target.files);
        fileInput.value = '';
      });
    }
    if (folderInput) {
      folderInput.addEventListener('change', (e) => {
        handleFolderFiles(e.target.files);
        folderInput.value = '';
      });
    }
    if (dropzone) {
      dropzone.addEventListener('click', () => pickFilesWithFsaOrFallback());
      dropzone.addEventListener('keydown', (e) => {
        if (e.key === 'Enter' || e.key === ' ') {
          e.preventDefault();
          pickFilesWithFsaOrFallback();
        }
      });
      dropzone.addEventListener('dragover', (e) => {
        e.preventDefault();
        dropzone.classList.add('is-dragover');
      });
      dropzone.addEventListener('dragleave', () => dropzone.classList.remove('is-dragover'));
      dropzone.addEventListener('drop', (e) => {
        e.preventDefault();
        dropzone.classList.remove('is-dragover');
        if (e.dataTransfer && e.dataTransfer.files) handleFiles(e.dataTransfer.files);
      });
    }

    const bind = (id, ev, fn) => {
      const el = document.getElementById(id);
      if (el) el.addEventListener(ev, fn);
    };

    bind('btn-pick-folder', 'click', () => pickFolderWithFsaOrFallback());
    bind('btn-clear-folder', 'click', () => {
      folderNameLabel = '';
      for (const [k, v] of sessionCache.entries()) {
        if (v.fromFolder) sessionCache.delete(k);
      }
      saveHistory(loadHistory().filter((h) => !h.fromFolder));
      idbDelete(IDB_STORES.handles, 'comics_folder');
      setStatus('');
      refreshLibraryUI();
    });

    document.querySelectorAll('[data-lib-tab]').forEach((btn) => {
      btn.addEventListener('click', () => switchLibSubTab(btn.getAttribute('data-lib-tab')));
    });

    bind('reader-search-input', 'input', (e) => {
      libSearch = e.target.value;
      refreshLibraryUI();
    });
    document.querySelectorAll('[data-lib-status]').forEach((btn) => {
      btn.addEventListener('click', () => {
        libStatusFilter = btn.getAttribute('data-lib-status');
        document.querySelectorAll('[data-lib-status]').forEach((b) => b.classList.toggle('is-active', b === btn));
        refreshLibraryUI();
      });
    });

    bind('create-list-form', 'submit', (e) => {
      e.preventDefault();
      const nameEl = document.getElementById('new-list-name');
      const noteEl = document.getElementById('new-list-note');
      const name = nameEl.value.trim();
      if (!name) return;
      const created = {
        id: 'list_' + Date.now(),
        name,
        note: noteEl ? noteEl.value.trim() : '',
        items: [],
        createdAt: Date.now(),
      };
      expandedLists.add(created.id);
      setCustomLists([created].concat(getCustomLists()));
      nameEl.value = '';
      if (noteEl) noteEl.value = '';
    });

    bind('btn-reader-close', 'click', () => closeReader());
    bind('btn-reader-prev', 'click', () => {
      showHud({ autoHide: true });
      advanceReading(-1);
    });
    bind('btn-reader-next', 'click', () => {
      showHud({ autoHide: true });
      advanceReading(1);
    });
    bind('btn-reader-edge-prev', 'click', () => {
      showHud({ autoHide: true });
      stepVisual(-1);
    });
    bind('btn-reader-edge-next', 'click', () => {
      showHud({ autoHide: true });
      stepVisual(1);
    });

    const scrubber = document.getElementById('reader-scrubber');
    if (scrubber) {
      scrubber.addEventListener('input', (e) => {
        if (!activeSession) return;
        uiState.showingCompletion = false;
        showHud({ autoHide: true });
        const nextPage = parseInt(e.target.value, 10) || 0;
        activeSession.state.page = nextPage;
        updateScrubberPreview(0, nextPage);
        renderReaderViewport({ scrollToVerticalPage: true });
      });
      scrubber.addEventListener('mousemove', (e) => updateScrubberPreview(e.clientX));
      scrubber.addEventListener('pointermove', (e) => updateScrubberPreview(e.clientX));
      scrubber.addEventListener('touchmove', (e) => {
        if (e.touches && e.touches[0]) updateScrubberPreview(e.touches[0].clientX);
      }, { passive: true });
      ['mouseleave', 'pointerup', 'touchend', 'change', 'blur'].forEach((ev) => {
        scrubber.addEventListener(ev, hideScrubberPreview);
      });
    }

    document.querySelectorAll('[data-reader-mode]').forEach((btn) => {
      btn.addEventListener('click', () => {
        if (!activeSession) return;
        activeSession.state.mode = btn.getAttribute('data-reader-mode');
        renderedVerticalKey = '';
        saveSeriesPrefs(activeSession);
        showHud({ autoHide: true });
        renderReaderViewport({ scrollToVerticalPage: true });
      });
    });
    document.querySelectorAll('[data-reader-fit]').forEach((btn) => {
      btn.addEventListener('click', () => {
        if (!activeSession) return;
        activeSession.state.fit = btn.getAttribute('data-reader-fit');
        activeSession.state.zoom = 1;
        renderedVerticalKey = '';
        saveSeriesPrefs(activeSession);
        showHud({ autoHide: true });
        renderReaderViewport({ scrollToVerticalPage: true });
      });
    });
    bind('btn-reader-zoom-out', 'click', () => {
      showHud({ autoHide: true });
      setZoom(getActiveState().zoom - 0.25);
    });
    bind('btn-reader-zoom-reset', 'click', () => {
      showHud({ autoHide: true });
      setZoom(1);
    });
    bind('btn-reader-zoom-in', 'click', () => {
      showHud({ autoHide: true });
      setZoom(getActiveState().zoom + 0.25);
    });
    bind('btn-reader-thumbs', 'click', () => {
      if (!activeSession) return;
      activeSession.state.showThumbs = !activeSession.state.showThumbs;
      showHud({ autoHide: true });
      renderReaderViewport();
    });
    bind('btn-reader-fullscreen', 'click', () => {
      showHud({ autoHide: true });
      toggleFullscreen();
    });

    const overlay = document.getElementById('comic-reader-overlay');
    if (overlay) {
      overlay.addEventListener('mousemove', (e) => {
        if (!activeSession || activeSession.pdfUrl) return;
        const inBar = !!e.target.closest('.reader-topbar, .reader-bottombar, .reader-thumbs-bar, .reader-tabs-bar, .reader-filters-panel, .reader-info-panel, .reader-edge-nav');
        showHud({ autoHide: !inBar });
        updateMagnifierAtPointer(e.clientX, e.clientY);
      });
    }

    const stage = document.getElementById('reader-stage');
    if (stage) {
      stage.addEventListener('dblclick', () => {
        if (!activeSession || activeSession.pdfUrl || uiState.showingCompletion) return;
        setZoom(activeSession.state.zoom > 1.05 ? 1 : 2);
      });

      let panState = null;
      stage.addEventListener('mousedown', (e) => {
        if (e.button === 1 && activeSession && !activeSession.pdfUrl) {
          e.preventDefault();
        }
      });

      stage.addEventListener('pointerdown', (e) => {
        if (!activeSession || activeSession.pdfUrl || uiState.showingCompletion) return;
        const isMiddle = e.button === 1;
        const isZoomedLeft = e.button === 0 && activeSession.state.zoom > 1.05;
        if (!isMiddle && !isZoomedLeft) return;
        if (isMiddle) e.preventDefault();
        didDragPan = false;
        panState = {
          pointerId: e.pointerId,
          startX: e.clientX,
          startY: e.clientY,
          scrollLeft: stage.scrollLeft,
          scrollTop: stage.scrollTop,
        };
        stage.style.cursor = 'grabbing';
      });

      stage.addEventListener('pointermove', (e) => {
        if (panState && e.pointerId === panState.pointerId) {
          const dx = e.clientX - panState.startX;
          const dy = e.clientY - panState.startY;
          if (Math.abs(dx) > 5 || Math.abs(dy) > 5) didDragPan = true;
          stage.scrollLeft = panState.scrollLeft - dx;
          stage.scrollTop = panState.scrollTop - dy;
        }
        if (uiState.magnifierOn) updateMagnifierAtPointer(e.clientX, e.clientY);
      });

      const endPan = () => {
        if (!panState) return;
        panState = null;
        stage.style.cursor = getActiveState().zoom > 1.05 ? 'grab' : '';
      };
      stage.addEventListener('pointerup', endPan);
      stage.addEventListener('pointercancel', endPan);
      stage.addEventListener('mouseleave', hideMagnifierLens);

      stage.addEventListener('click', (e) => {
        if (didDragPan) {
          didDragPan = false;
          return;
        }
        if (!activeSession || activeSession.pdfUrl || uiState.showingCompletion) return;
        if (activeSession.state.mode === 'vertical' || activeSession.state.zoom > 1.05) {
          toggleHud();
          return;
        }
        const rect = stage.getBoundingClientRect();
        const relX = (e.clientX - rect.left) / Math.max(1, rect.width);
        if (relX < 1 / 3) {
          stepVisual(-1);
        } else if (relX > 2 / 3) {
          stepVisual(1);
        } else {
          toggleHud();
        }
      });

      stage.addEventListener('wheel', (e) => {
        if (!activeSession || activeSession.pdfUrl || !e.ctrlKey) return;
        e.preventDefault();
        const delta = e.deltaY < 0 ? 0.15 : -0.15;
        setZoom(activeSession.state.zoom + delta);
      }, { passive: false });

      let pinchStartDist = 0;
      let pinchStartZoom = 1;
      const getTouchDist = (t1, t2) => Math.hypot(t2.clientX - t1.clientX, t2.clientY - t1.clientY);

      stage.addEventListener('touchstart', (e) => {
        if (!activeSession || activeSession.pdfUrl) return;
        if (e.touches.length === 2) {
          pinchStartDist = getTouchDist(e.touches[0], e.touches[1]);
          pinchStartZoom = activeSession.state.zoom;
        }
      }, { passive: true });

      stage.addEventListener('touchmove', (e) => {
        if (!activeSession || activeSession.pdfUrl || e.touches.length !== 2 || !pinchStartDist) return;
        e.preventDefault();
        const dist = getTouchDist(e.touches[0], e.touches[1]);
        setZoom(pinchStartZoom * (dist / pinchStartDist), { liveOnly: true });
      }, { passive: false });

      stage.addEventListener('touchend', (e) => {
        if (pinchStartDist && e.touches.length < 2) {
          pinchStartDist = 0;
          if (activeSession && !activeSession.pdfUrl) {
            renderReaderViewport();
          }
        }
      }, { passive: true });

      let verticalScrollTick = 0;
      stage.addEventListener('scroll', () => {
        if (!activeSession || activeSession.pdfUrl || activeSession.state.mode !== 'vertical' || uiState.showingCompletion) return;
        if (verticalScrollTick) return;
        verticalScrollTick = requestAnimationFrame(() => {
          verticalScrollTick = 0;
          const imgs = stage.querySelectorAll('[data-vpage-idx]');
          if (!imgs.length) return;
          const midY = stage.getBoundingClientRect().top + stage.clientHeight * 0.35;
          let bestIdx = activeSession.state.page;
          let bestDist = Infinity;
          imgs.forEach((img) => {
            const r = img.getBoundingClientRect();
            const dist = Math.abs(r.top - midY);
            if (dist < bestDist) {
              bestDist = dist;
              bestIdx = parseInt(img.getAttribute('data-vpage-idx'), 10);
            }
          });
          if (Number.isFinite(bestIdx) && bestIdx !== activeSession.state.page) {
            activeSession.state.page = bestIdx;
            updateReaderChrome((activeSession.pages || []).length, bestIdx);
            persistComicProgress(activeSession);
          }
        });
      }, { passive: true });
    }

    // Keyboard shortcuts (capture phase; respects custom bindings)
    document.addEventListener('keydown', (e) => {
      if (!activeSession) return;

      if (e.key === 'Escape') {
        e.preventDefault();
        e.stopPropagation();
        if (uiState.shortcutsOpen) closeShortcutsDialog();
        else if (uiState.gridOpen) closeGridOverlay();
        else if (uiState.filtersOpen) {
          uiState.filtersOpen = false;
          renderFiltersPanel();
        } else if (uiState.infoOpen) {
          uiState.infoOpen = false;
          renderInfoPanel();
        } else if (uiState.showingCompletion) {
          uiState.showingCompletion = false;
          renderReaderViewport({ scrollToVerticalPage: true });
        } else {
          closeReader();
        }
        return;
      }

      const tag = (e.target && e.target.tagName) ? e.target.tagName.toLowerCase() : '';
      if (tag === 'input' || tag === 'textarea' || tag === 'select') return;
      if (e.ctrlKey || e.metaKey || e.altKey) return;

      const shortcuts = getShortcuts();

      if (matchesBinding(e, shortcuts.help) || e.key === '?') {
        e.preventDefault();
        e.stopPropagation();
        if (uiState.shortcutsOpen) closeShortcutsDialog();
        else openShortcutsDialog();
        return;
      }

      if (uiState.shortcutsOpen) return;

      if (matchesBinding(e, shortcuts.fullscreen)) {
        e.preventDefault();
        e.stopPropagation();
        toggleFullscreen();
        return;
      }
      if (matchesBinding(e, shortcuts.info)) {
        e.preventDefault();
        e.stopPropagation();
        toggleInfoPanel();
        return;
      }

      if (activeSession.pdfUrl) return;

      if (matchesBinding(e, shortcuts.grid)) {
        e.preventDefault();
        e.stopPropagation();
        toggleGridOverlay();
        return;
      }

      if (uiState.gridOpen) return;

      const total = (activeSession.pages || []).length;

      if (matchesBinding(e, shortcuts.next)) {
        e.preventDefault();
        e.stopPropagation();
        if (shortcuts.next === 'ArrowRight') stepVisual(1);
        else advanceReading(1);
      } else if (matchesBinding(e, shortcuts.prev)) {
        e.preventDefault();
        e.stopPropagation();
        if (shortcuts.prev === 'ArrowLeft') stepVisual(-1);
        else advanceReading(-1);
      } else if (e.key === ' ') {
        e.preventDefault();
        e.stopPropagation();
        advanceReading(e.shiftKey ? -1 : 1);
      } else if (e.key === 'PageDown') {
        e.preventDefault();
        e.stopPropagation();
        advanceReading(1);
      } else if (e.key === 'PageUp') {
        e.preventDefault();
        e.stopPropagation();
        advanceReading(-1);
      } else if (e.key === 'Home') {
        e.preventDefault();
        e.stopPropagation();
        if (total) {
          uiState.showingCompletion = false;
          activeSession.state.page = 0;
          renderReaderViewport({ scrollToVerticalPage: true });
        }
      } else if (e.key === 'End') {
        e.preventDefault();
        e.stopPropagation();
        if (total) {
          uiState.showingCompletion = false;
          activeSession.state.page = total - 1;
          renderReaderViewport({ scrollToVerticalPage: true });
        }
      } else if (matchesBinding(e, shortcuts.mode)) {
        e.preventDefault();
        e.stopPropagation();
        const nextIdx = (READING_MODES.indexOf(activeSession.state.mode) + 1) % READING_MODES.length;
        activeSession.state.mode = READING_MODES[nextIdx];
        renderedVerticalKey = '';
        saveSeriesPrefs(activeSession);
        showHud({ autoHide: true });
        renderReaderViewport({ scrollToVerticalPage: true });
        showHudToast(`Mode: ${activeSession.state.mode.toUpperCase()}`);
      } else if (matchesBinding(e, shortcuts.bookmark)) {
        e.preventDefault();
        e.stopPropagation();
        toggleCurrentBookmark();
      } else if (matchesBinding(e, shortcuts.magnifier)) {
        e.preventDefault();
        e.stopPropagation();
        toggleMagnifier();
      } else if (matchesBinding(e, shortcuts.filters)) {
        e.preventDefault();
        e.stopPropagation();
        toggleFiltersPanel();
      } else if (matchesBinding(e, shortcuts.nextIssue)) {
        e.preventDefault();
        e.stopPropagation();
        openAdjacentIssue('next');
      } else if (matchesBinding(e, shortcuts.prevIssue)) {
        e.preventDefault();
        e.stopPropagation();
        openAdjacentIssue('prev');
      } else if (matchesBinding(e, shortcuts.zoomIn) || e.key === '+') {
        e.preventDefault();
        e.stopPropagation();
        setZoom(activeSession.state.zoom + 0.25);
      } else if (matchesBinding(e, shortcuts.zoomOut)) {
        e.preventDefault();
        e.stopPropagation();
        setZoom(activeSession.state.zoom - 0.25);
      } else if (matchesBinding(e, shortcuts.zoomReset)) {
        e.preventDefault();
        e.stopPropagation();
        setZoom(1);
      }
    }, true);

    if ('launchQueue' in window && window.launchQueue && typeof window.launchQueue.setConsumer === 'function') {
      window.launchQueue.setConsumer(async (launchParams) => {
        if (!launchParams || !Array.isArray(launchParams.files) || !launchParams.files.length) return;
        const files = [];
        for (const handle of launchParams.files) {
          try {
            if (handle && typeof handle.getFile === 'function') {
              files.push(await handle.getFile());
            }
          } catch {}
        }
        if (files.length) handleFiles(files);
      });
    }

    syncCachedArchiveIndex().then(() => {
      refreshLibraryUI();
      hydrateThumbnailsFromIdb();
    });
    renderLibrary();
    renderLists();
  }

  window.PanelReader = {
    init,
    renderLibrary,
    renderLists,
    getCustomLists,
    setCustomLists,
    renderInlineListPicker,
    openComicById,
    handleFiles,
    openDesktopComic,
    openDesktopPath,
    toggleInfoPanel,
    openShortcutsDialog,
    getShortcuts,
    setShortcuts,
    resetShortcuts,
  };
})();
