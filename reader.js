(function () {
  const HISTORY_KEY = 'panel_reader_history_v1';
  const CUSTOM_LISTS_KEY = 'panel_custom_lists_v1';
  const READER_PREFS_KEY = 'panel_reader_prefs_v1';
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
  const HUD_IDLE_MS = 3500;
  const MAX_DIR_DEPTH = 5;

  function core() {
    return (typeof globalThis !== 'undefined' && globalThis.PanelCore) ? globalThis.PanelCore : {};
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

  // --- localStorage Helpers (backwards compatible) ---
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
        fit: ['fit-screen', 'fit-width', 'fit-height', 'original'].includes(raw.fit) ? raw.fit : 'fit-screen',
        bg: ['black', 'charcoal', 'paper'].includes(raw.bg) ? raw.bg : 'black',
        dim: Number.isFinite(Number(raw.dim)) ? Math.max(0, Math.min(0.7, Number(raw.dim))) : 0,
      };
    } catch {
      return { mode: 'ltr', fit: 'fit-screen', bg: 'black', dim: 0 };
    }
  }

  function saveReaderPrefs() {
    try {
      localStorage.setItem(READER_PREFS_KEY, JSON.stringify({
        mode: readerState.mode,
        fit: readerState.fit,
        bg: readerState.bg,
        dim: readerState.dim,
      }));
    } catch {}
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

  // --- Archive Extraction via Web Worker + Main-Thread Fallback ---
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
        // Re-throw explicit archive/RAR/corrupt errors; only fall back if worker transport itself failed.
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
    if (!session || !session.pages || !session.pages.length) return null;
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

  // --- Reader State ---
  const sessionCache = new Map(); // id -> { id, title, format, pages, pdfUrl, file, fromFolder, originalFileName, comicInfo, matchedMilestoneId, coverUrl }
  let activeSession = null;
  let folderNameLabel = '';
  let libSubTab = 'comics';
  let libSearch = '';
  let libStatusFilter = 'all';
  const expandedLists = new Set();

  const initialPrefs = loadReaderPrefs();
  let readerState = {
    page: 0,
    mode: initialPrefs.mode,
    fit: initialPrefs.fit,
    zoom: 1,
    dim: initialPrefs.dim,
    bg: initialPrefs.bg,
    showThumbs: false,
    gridOpen: false,
    hudHidden: false,
  };

  let hudHideTimer = null;
  let hudToastTimer = null;
  let renderedVerticalKey = '';
  let didDragPan = false;
  const preloadedImages = new Map(); // url -> HTMLImageElement

  function getSavedPageForId(id) {
    const found = loadHistory().find((h) => h.id === id);
    return found ? (found.currentPage || 0) : 0;
  }

  function revokeSessionUrls(sess) {
    if (!sess) return;
    (sess.pages || []).forEach((p) => {
      if (p && p.url) URL.revokeObjectURL(p.url);
    });
    if (sess.pdfUrl) URL.revokeObjectURL(sess.pdfUrl);
  }

  async function persistComicProgress(sess) {
    if (!sess) return;
    const total = sess.pages ? sess.pages.length : 0;
    const p = total ? Math.max(0, Math.min(readerState.page, total - 1)) : 0;
    const now = Date.now();

    await idbPut(IDB_STORES.progress, {
      id: sess.id,
      page: p,
      totalPages: total,
      zoom: readerState.zoom,
      mode: readerState.mode,
      fit: readerState.fit,
      bg: readerState.bg,
      dim: readerState.dim,
      updatedAt: now,
      title: sess.title,
      format: sess.format,
      comicInfo: sess.comicInfo || null,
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
      savedZoom: readerState.zoom,
      bookmarkedPages: (prevHist && prevHist.bookmarkedPages) || [],
    });

    saveReaderPrefs();
    recordReadingActivityDay();
  }

  // --- Inline List Picker (used by Guide & Library) ---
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
        const id = btn.getAttribute('data-reader-open');
        openComicById(id);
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

  // --- Opening Comics (Session / IDB Offline Cache / File Picker) ---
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
      await openReaderSession(sess);
      return;
    }
    const blobSource = sess.file;
    if (!blobSource) return;

    const fileName = sess.originalFileName || blobSource.name || `${sess.title}.cbz`;
    const ext = getExtension(fileName);

    if (ext === 'cbr') {
      if (window.PanelDesktop && typeof window.PanelDesktop.decodeCbr === 'function') {
        try {
          setStatus(`Decoding ${fileName}...`);
          const pages = await window.PanelDesktop.decodeCbr(blobSource, sess);
          sess.pages = pages;
          setStatus('');
          await openReaderSession(sess);
          return;
        } catch (err) {
          const msg = err?.message || 'Could not decode CBR archive.';
          setStatus(msg);
          showToast(msg, 'warning');
          return;
        }
      }
      const cbrMsg = 'CBR (RAR) archives require native desktop decoding or conversion to .cbz, .zip, or .pdf.';
      setStatus(cbrMsg);
      showToast(cbrMsg, 'warning');
      return;
    }

    if (ext === 'pdf' || sess.format === 'PDF') {
      sess.pdfUrl = URL.createObjectURL(blobSource);
      await openReaderSession(sess, 0);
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
      await openReaderSession(sess);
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

  async function handleFolderFiles(fileList, explicitFolderName) {
    const rawFiles = Array.from(fileList || []);
    const candidateFiles = [];
    let rejectedCount = 0;

    for (const f of rawFiles) {
      const check = await validateSelectedComicFile(f);
      if (check.valid) {
        candidateFiles.push({ file: f, validation: check });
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

    candidateFiles.forEach(({ file: f, validation }) => {
      const id = `${f.name}::${f.size}`;
      const ext = (validation.ext || getExtension(f.name) || 'cbz').toUpperCase();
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
    setStatus(`Found ${candidateFiles.length} comic(s) in "${folderNameLabel}".`);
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
        if (window.PanelDesktop && typeof window.PanelDesktop.decodeCbr === 'function') {
          try {
            setStatus(`Decoding ${f.name}...`);
            const sess = {
              id,
              title: deriveTitleFromFile(f.name, null),
              format: 'CBR',
              pages: null,
              pdfUrl: null,
              file: f,
              fromFolder: false,
              originalFileName: f.name,
              matchedMilestoneId: findMatchedMilestoneId(f.name, null),
            };
            sess.pages = await window.PanelDesktop.decodeCbr(f, sess);
            await cacheArchiveInIdb(id, f, 'CBR');
            const coverUrl = await ensureComicThumbnail(sess);
            if (coverUrl) sess.coverUrl = coverUrl;
            sessionCache.set(id, sess);
            if (!firstOpenedSession) firstOpenedSession = sess;
            continue;
          } catch (err) {
            const msg = err?.message || 'Could not decode CBR archive.';
            setStatus(msg);
            showToast(msg, 'warning');
            continue;
          }
        }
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
      await openReaderSession(firstOpenedSession);
    }
  }

  // --- File System Access API Helpers ---
  async function walkDirectoryHandle(dirHandle, depth = 0, out = []) {
    if (!dirHandle || depth > MAX_DIR_DEPTH) return out;
    for await (const entry of dirHandle.values()) {
      if (entry.kind === 'file') {
        if (ALLOWED_EXT_FALLBACK_RE.test(entry.name)) {
          try {
            const file = await entry.getFile();
            out.push(file);
          } catch {}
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
        setStatus(`Scanning "${dirHandle.name}"...`);
        const files = await walkDirectoryHandle(dirHandle);
        await handleFolderFiles(files, dirHandle.name);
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

  // --- Fullscreen Reader Session & HUD ---
  function clearHudTimers() {
    if (hudHideTimer) {
      clearTimeout(hudHideTimer);
      hudHideTimer = null;
    }
  }

  function applyHudVisibility() {
    const overlay = document.getElementById('comic-reader-overlay');
    if (!overlay) return;
    overlay.classList.toggle('is-hud-hidden', !!readerState.hudHidden);
  }

  function hideHud() {
    if (!activeSession || activeSession.pdfUrl || readerState.gridOpen) return;
    readerState.hudHidden = true;
    applyHudVisibility();
  }

  function showHud({ autoHide = true } = {}) {
    readerState.hudHidden = false;
    applyHudVisibility();
    clearHudTimers();
    if (autoHide && activeSession && !activeSession.pdfUrl && !readerState.gridOpen) {
      hudHideTimer = setTimeout(hideHud, HUD_IDLE_MS);
    }
  }

  function toggleHud() {
    if (readerState.hudHidden) showHud({ autoHide: true });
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

  function preloadAdjacentPages(currentIndex, pages) {
    if (!Array.isArray(pages) || !pages.length) return;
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

  function renderGridOverlay() {
    const gridEl = document.getElementById('reader-grid-overlay');
    if (!gridEl) return;

    if (!readerState.gridOpen || !activeSession || activeSession.pdfUrl) {
      gridEl.classList.add('hidden');
      gridEl.innerHTML = '';
      return;
    }

    const pages = activeSession.pages || [];
    gridEl.classList.remove('hidden');
    gridEl.innerHTML = `
      <div class="reader-grid-header">
        <div>
          <div class="reader-doc-title" style="max-width:none;">${escapeHtml(activeSession.title)}</div>
          <div class="reader-page-info">${pages.length} pages · Currently on Page ${readerState.page + 1}</div>
        </div>
        <button type="button" id="btn-reader-grid-close" class="icon-btn" aria-label="Close page grid">✕ Close</button>
      </div>
      <div class="reader-grid-items">
        ${pages.map((pg, idx) => `
          <button type="button" class="reader-grid-item ${idx === readerState.page ? 'is-active' : ''}" data-grid-page="${idx}">
            <img src="${pg.url}" alt="Page ${idx + 1}" loading="lazy" />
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
          readerState.page = idx;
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
    readerState.gridOpen = true;
    clearHudTimers();
    showHud({ autoHide: false });
    renderGridOverlay();
  }

  function closeGridOverlay() {
    readerState.gridOpen = false;
    renderGridOverlay();
    showHud({ autoHide: true });
  }

  function toggleGridOverlay() {
    if (readerState.gridOpen) closeGridOverlay();
    else openGridOverlay();
  }

  async function openReaderSession(sess, overridePage) {
    activeSession = sess;
    renderedVerticalKey = '';
    readerState.gridOpen = false;
    readerState.hudHidden = false;

    const savedProgress = await idbGet(IDB_STORES.progress, sess.id);
    const histEntry = loadHistory().find((h) => h.id === sess.id);
    const globalPrefs = loadReaderPrefs();

    readerState.mode = (savedProgress && READING_MODES.includes(savedProgress.mode))
      ? savedProgress.mode
      : globalPrefs.mode;
    readerState.fit = (savedProgress && ['fit-screen', 'fit-width', 'fit-height', 'original'].includes(savedProgress.fit))
      ? savedProgress.fit
      : globalPrefs.fit;
    readerState.bg = (savedProgress && ['black', 'charcoal', 'paper'].includes(savedProgress.bg))
      ? savedProgress.bg
      : globalPrefs.bg;
    readerState.dim = (savedProgress && Number.isFinite(Number(savedProgress.dim)))
      ? Math.max(0, Math.min(0.7, Number(savedProgress.dim)))
      : globalPrefs.dim;

    const savedZoom = (savedProgress && Number.isFinite(Number(savedProgress.zoom)))
      ? Number(savedProgress.zoom)
      : (histEntry && Number.isFinite(Number(histEntry.savedZoom)) ? Number(histEntry.savedZoom) : 1);
    readerState.zoom = Math.max(0.5, Math.min(3.5, savedZoom));

    const savedPage = (savedProgress && typeof savedProgress.page === 'number')
      ? savedProgress.page
      : getSavedPageForId(sess.id);
    readerState.page = typeof overridePage === 'number' ? overridePage : savedPage;

    if (sess.pages && sess.pages.length) {
      readerState.page = Math.max(0, Math.min(readerState.page, sess.pages.length - 1));
    } else {
      readerState.page = 0;
    }

    document.getElementById('comic-reader-overlay')?.classList.remove('hidden');
    document.body.style.overflow = 'hidden';
    renderGridOverlay();
    renderReaderViewport({ scrollToVerticalPage: true });
    showHud({ autoHide: true });
  }

  function closeReader() {
    clearHudTimers();
    hideScrubberPreview();
    readerState.gridOpen = false;
    renderedVerticalKey = '';
    preloadedImages.clear();
    renderGridOverlay();

    document.getElementById('comic-reader-overlay')?.classList.add('hidden');
    document.body.style.overflow = '';
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
    }
    activeSession = null;
  }

  function updateReaderChrome(total, p) {
    const pageInfoEl = document.getElementById('reader-page-info');
    const scrubber = document.getElementById('reader-scrubber');
    const zoomLabel = document.getElementById('reader-zoom-label');
    const modeSelect = document.getElementById('reader-mode-select');
    const fitSelect = document.getElementById('reader-fit-select');
    const bgSelect = document.getElementById('reader-bg-select');
    const dimSlider = document.getElementById('reader-dim-slider');

    if (pageInfoEl) pageInfoEl.textContent = `Page ${p + 1} / ${total}`;
    if (scrubber) {
      scrubber.min = '0';
      scrubber.max = String(Math.max(0, total - 1));
      scrubber.value = String(p);
    }
    if (zoomLabel) zoomLabel.textContent = Math.round(readerState.zoom * 100) + '%';
    if (modeSelect) modeSelect.value = readerState.mode;
    if (fitSelect) fitSelect.value = readerState.fit;
    if (bgSelect) bgSelect.value = readerState.bg;
    if (dimSlider) dimSlider.value = String(readerState.dim);
  }

  function renderReaderViewport(opts = {}) {
    if (!activeSession) return;
    const overlay = document.getElementById('comic-reader-overlay');
    const titleEl = document.getElementById('reader-doc-title');
    const pageInfoEl = document.getElementById('reader-page-info');
    const stage = document.getElementById('reader-stage');
    const dimLayer = document.getElementById('reader-dim-layer');
    const thumbsBar = document.getElementById('reader-thumbs-bar');
    const controlsWrap = document.getElementById('reader-image-controls');
    if (!overlay || !stage) return;

    overlay.setAttribute('data-reader-bg', readerState.bg);
    if (dimLayer) dimLayer.style.opacity = String(readerState.dim);
    if (titleEl) titleEl.textContent = activeSession.title;

    if (activeSession.pdfUrl) {
      renderedVerticalKey = '';
      if (pageInfoEl) pageInfoEl.textContent = 'PDF Document';
      controlsWrap?.classList.add('hidden');
      thumbsBar?.classList.add('hidden');
      stage.className = 'reader-stage';
      stage.innerHTML = `<iframe src="${escapeHtml(activeSession.pdfUrl)}" class="reader-pdf-frame" title="${escapeHtml(activeSession.title)}"></iframe>`;
      showHud({ autoHide: false });
      return;
    }

    controlsWrap?.classList.remove('hidden');
    const pages = activeSession.pages || [];
    const total = pages.length;
    if (!total) return;

    const p = Math.max(0, Math.min(readerState.page, total - 1));
    readerState.page = p;

    updateReaderChrome(total, p);
    persistComicProgress(activeSession);
    preloadAdjacentPages(p, pages);

    if (readerState.hudHidden) {
      showHudToast(`Page ${p + 1} of ${total}`);
    }

    const fitCls = `is-${readerState.fit}`;
    const stageFitCls = readerState.fit === 'fit-height' ? ' is-fit-height' : '';
    const zoomStyle = `transform: scale(${readerState.zoom}); transform-origin: top center;`;
    stage.style.cursor = readerState.zoom > 1.05 ? 'grab' : '';

    if (readerState.mode === 'vertical') {
      const vKey = `${activeSession.id}::vertical::${readerState.fit}::${readerState.zoom}`;
      stage.className = `reader-stage is-vertical${stageFitCls}`;
      if (renderedVerticalKey !== vKey) {
        renderedVerticalKey = vKey;
        stage.innerHTML = pages.map((pg, idx) => `
          <img src="${pg.url}" alt="Page ${idx + 1}" data-vpage-idx="${idx}" class="reader-page-img ${fitCls}" style="${zoomStyle}" loading="lazy" />
        `).join('');
      }
      if (opts.scrollToVerticalPage) {
        const targetImg = stage.querySelector(`[data-vpage-idx="${p}"]`);
        if (targetImg && typeof targetImg.scrollIntoView === 'function') {
          targetImg.scrollIntoView({ behavior: 'auto', block: 'start' });
        }
      }
    } else if (readerState.mode === 'double') {
      renderedVerticalKey = '';
      stage.className = `reader-stage is-double${stageFitCls}`;
      const second = p + 1 < total ? pages[p + 1] : null;
      stage.innerHTML = `
        <div class="reader-spread" style="${zoomStyle}">
          <img src="${pages[p].url}" alt="Page ${p + 1}" class="reader-page-img ${fitCls}" />
          ${second ? `<img src="${second.url}" alt="Page ${p + 2}" class="reader-page-img ${fitCls}" />` : ''}
        </div>
      `;
    } else {
      renderedVerticalKey = '';
      stage.className = `reader-stage is-single${stageFitCls}`;
      stage.innerHTML = `<img src="${pages[p].url}" alt="Page ${p + 1}" class="reader-page-img ${fitCls}" style="${zoomStyle}" />`;
    }

    if (readerState.showThumbs && thumbsBar) {
      thumbsBar.classList.remove('hidden');
      thumbsBar.innerHTML = pages.map((pg, idx) => `
        <button type="button" class="reader-thumb-btn ${idx === p ? 'is-active' : ''}" data-thumb-idx="${idx}">
          <img src="${pg.url}" alt="Page ${idx + 1}" loading="lazy" />
          <span>${idx + 1}</span>
        </button>
      `).join('');
      thumbsBar.querySelectorAll('[data-thumb-idx]').forEach((btn) => {
        btn.addEventListener('click', () => {
          readerState.page = parseInt(btn.getAttribute('data-thumb-idx'), 10);
          renderReaderViewport({ scrollToVerticalPage: true });
        });
      });
    } else if (thumbsBar) {
      thumbsBar.classList.add('hidden');
    }
  }

  function advanceReading(delta) {
    if (!activeSession || !activeSession.pages || !activeSession.pages.length) return;
    const total = activeSession.pages.length;
    const mult = readerState.mode === 'double' ? 2 : 1;
    const next = Math.max(0, Math.min(total - 1, readerState.page + delta * mult));
    if (next !== readerState.page) {
      readerState.page = next;
      renderReaderViewport({ scrollToVerticalPage: true });
    } else if (readerState.hudHidden) {
      showHudToast(`Page ${readerState.page + 1} of ${total}`);
    }
  }

  function stepVisual(visualDelta) {
    const logicalDelta = readerState.mode === 'rtl' ? -visualDelta : visualDelta;
    advanceReading(logicalDelta);
  }

  function setZoom(nextZoom, { liveOnly = false } = {}) {
    const clamped = Math.max(0.5, Math.min(3.5, +Number(nextZoom).toFixed(2)));
    readerState.zoom = clamped;
    if (liveOnly) {
      const stage = document.getElementById('reader-stage');
      const zoomLabel = document.getElementById('reader-zoom-label');
      if (zoomLabel) zoomLabel.textContent = Math.round(clamped * 100) + '%';
      if (stage) {
        stage.style.cursor = clamped > 1.05 ? 'grab' : '';
        stage.querySelectorAll('.reader-page-img, .reader-spread').forEach((el) => {
          if (readerState.mode === 'double' && el.classList.contains('reader-page-img')) return;
          el.style.transform = `scale(${clamped})`;
          el.style.transformOrigin = 'top center';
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

  // --- Initialization & Event Wiring ---
  function init() {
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

    // Reader toolbar & scrubber controls
    bind('btn-reader-close', 'click', closeReader);
    bind('btn-reader-prev', 'click', () => {
      showHud({ autoHide: true });
      advanceReading(-1);
    });
    bind('btn-reader-next', 'click', () => {
      showHud({ autoHide: true });
      advanceReading(1);
    });

    const scrubber = document.getElementById('reader-scrubber');
    if (scrubber) {
      scrubber.addEventListener('input', (e) => {
        showHud({ autoHide: true });
        const nextPage = parseInt(e.target.value, 10) || 0;
        readerState.page = nextPage;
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

    bind('reader-mode-select', 'change', (e) => {
      readerState.mode = e.target.value;
      renderedVerticalKey = '';
      showHud({ autoHide: true });
      renderReaderViewport({ scrollToVerticalPage: true });
    });
    bind('reader-fit-select', 'change', (e) => {
      readerState.fit = e.target.value;
      renderedVerticalKey = '';
      showHud({ autoHide: true });
      renderReaderViewport({ scrollToVerticalPage: true });
    });
    bind('reader-bg-select', 'change', (e) => {
      readerState.bg = e.target.value;
      showHud({ autoHide: true });
      renderReaderViewport();
    });
    bind('reader-dim-slider', 'input', (e) => {
      readerState.dim = parseFloat(e.target.value) || 0;
      const dimLayer = document.getElementById('reader-dim-layer');
      if (dimLayer) dimLayer.style.opacity = String(readerState.dim);
      showHud({ autoHide: true });
      if (activeSession) persistComicProgress(activeSession);
    });
    bind('btn-reader-zoom-out', 'click', () => {
      showHud({ autoHide: true });
      setZoom(readerState.zoom - 0.25);
    });
    bind('btn-reader-zoom-reset', 'click', () => {
      showHud({ autoHide: true });
      setZoom(1);
    });
    bind('btn-reader-zoom-in', 'click', () => {
      showHud({ autoHide: true });
      setZoom(readerState.zoom + 0.25);
    });
    bind('btn-reader-thumbs', 'click', () => {
      readerState.showThumbs = !readerState.showThumbs;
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
        const inBar = !!e.target.closest('.reader-topbar, .reader-bottombar, .reader-thumbs-bar');
        showHud({ autoHide: !inBar });
      });
    }

    // Stage gestures: double-click zoom, click zones, wheel zoom, pointer drag-pan, touch pinch, vertical scroll tracking
    const stage = document.getElementById('reader-stage');
    if (stage) {
      stage.addEventListener('dblclick', () => {
        if (!activeSession || activeSession.pdfUrl) return;
        setZoom(readerState.zoom > 1.05 ? 1 : 2);
      });

      let panState = null;
      stage.addEventListener('pointerdown', (e) => {
        if (!activeSession || activeSession.pdfUrl || readerState.zoom <= 1.05) return;
        if (e.button !== 0) return;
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
        if (!panState || e.pointerId !== panState.pointerId) return;
        const dx = e.clientX - panState.startX;
        const dy = e.clientY - panState.startY;
        if (Math.abs(dx) > 5 || Math.abs(dy) > 5) didDragPan = true;
        stage.scrollLeft = panState.scrollLeft - dx;
        stage.scrollTop = panState.scrollTop - dy;
      });

      const endPan = () => {
        if (!panState) return;
        panState = null;
        stage.style.cursor = readerState.zoom > 1.05 ? 'grab' : '';
      };
      stage.addEventListener('pointerup', endPan);
      stage.addEventListener('pointercancel', endPan);

      stage.addEventListener('click', (e) => {
        if (didDragPan) {
          didDragPan = false;
          return;
        }
        if (!activeSession || activeSession.pdfUrl) return;
        if (readerState.mode === 'vertical' || readerState.zoom > 1.05) {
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
        setZoom(readerState.zoom + delta);
      }, { passive: false });

      // Touch pinch-to-zoom
      let pinchStartDist = 0;
      let pinchStartZoom = 1;
      const getTouchDist = (t1, t2) => Math.hypot(t2.clientX - t1.clientX, t2.clientY - t1.clientY);

      stage.addEventListener('touchstart', (e) => {
        if (!activeSession || activeSession.pdfUrl) return;
        if (e.touches.length === 2) {
          pinchStartDist = getTouchDist(e.touches[0], e.touches[1]);
          pinchStartZoom = readerState.zoom;
        }
      }, { passive: true });

      stage.addEventListener('touchmove', (e) => {
        if (!activeSession || activeSession.pdfUrl || e.touches.length !== 2 || !pinchStartDist) return;
        e.preventDefault();
        const dist = getTouchDist(e.touches[0], e.touches[1]);
        const scaleFactor = dist / pinchStartDist;
        setZoom(pinchStartZoom * scaleFactor, { liveOnly: true });
      }, { passive: false });

      stage.addEventListener('touchend', (e) => {
        if (pinchStartDist && e.touches.length < 2) {
          pinchStartDist = 0;
          if (activeSession && !activeSession.pdfUrl) {
            renderReaderViewport();
          }
        }
      }, { passive: true });

      // Track vertical scroll page position
      let verticalScrollTick = 0;
      stage.addEventListener('scroll', () => {
        if (!activeSession || activeSession.pdfUrl || readerState.mode !== 'vertical') return;
        if (verticalScrollTick) return;
        verticalScrollTick = requestAnimationFrame(() => {
          verticalScrollTick = 0;
          const imgs = stage.querySelectorAll('[data-vpage-idx]');
          if (!imgs.length) return;
          const midY = stage.getBoundingClientRect().top + stage.clientHeight * 0.35;
          let bestIdx = readerState.page;
          let bestDist = Infinity;
          imgs.forEach((img) => {
            const r = img.getBoundingClientRect();
            const dist = Math.abs(r.top - midY);
            if (dist < bestDist) {
              bestDist = dist;
              bestIdx = parseInt(img.getAttribute('data-vpage-idx'), 10);
            }
          });
          if (Number.isFinite(bestIdx) && bestIdx !== readerState.page) {
            readerState.page = bestIdx;
            updateReaderChrome((activeSession.pages || []).length, bestIdx);
            persistComicProgress(activeSession);
          }
        });
      }, { passive: true });
    }

    // Keyboard shortcuts (capture phase so open reader supersedes background app shortcuts)
    document.addEventListener('keydown', (e) => {
      if (!activeSession) return;

      if (e.key === 'Escape') {
        e.preventDefault();
        e.stopPropagation();
        if (readerState.gridOpen) closeGridOverlay();
        else closeReader();
        return;
      }

      const tag = (e.target && e.target.tagName) ? e.target.tagName.toLowerCase() : '';
      if (tag === 'input' || tag === 'textarea' || tag === 'select') return;
      if (e.ctrlKey || e.metaKey || e.altKey) return;

      if (e.key === 'f' || e.key === 'F') {
        e.preventDefault();
        e.stopPropagation();
        toggleFullscreen();
        return;
      }

      if (activeSession.pdfUrl) return;

      const total = (activeSession.pages || []).length;
      if (e.key === 'g' || e.key === 'G') {
        e.preventDefault();
        e.stopPropagation();
        toggleGridOverlay();
      } else if (readerState.gridOpen) {
        return;
      } else if (e.key === 'ArrowRight') {
        e.preventDefault();
        e.stopPropagation();
        stepVisual(1);
      } else if (e.key === 'ArrowLeft') {
        e.preventDefault();
        e.stopPropagation();
        stepVisual(-1);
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
          readerState.page = 0;
          renderReaderViewport({ scrollToVerticalPage: true });
        }
      } else if (e.key === 'End') {
        e.preventDefault();
        e.stopPropagation();
        if (total) {
          readerState.page = total - 1;
          renderReaderViewport({ scrollToVerticalPage: true });
        }
      } else if (e.key === 'm' || e.key === 'M') {
        e.preventDefault();
        e.stopPropagation();
        const nextIdx = (READING_MODES.indexOf(readerState.mode) + 1) % READING_MODES.length;
        readerState.mode = READING_MODES[nextIdx];
        renderedVerticalKey = '';
        showHud({ autoHide: true });
        renderReaderViewport({ scrollToVerticalPage: true });
        showHudToast(`Mode: ${readerState.mode.toUpperCase()}`);
      } else if (e.key === '+' || e.key === '=') {
        e.preventDefault();
        e.stopPropagation();
        setZoom(readerState.zoom + 0.25);
      } else if (e.key === '-') {
        e.preventDefault();
        e.stopPropagation();
        setZoom(readerState.zoom - 0.25);
      } else if (e.key === '0') {
        e.preventDefault();
        e.stopPropagation();
        setZoom(1);
      }
    }, true);

    // PWA File Handling API (launchQueue)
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

    // Hydrate IndexedDB cache status & thumbnails, then render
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
  };
})();
