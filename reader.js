(function () {
  const HISTORY_KEY = 'panel_reader_history_v1';
  const CUSTOM_LISTS_KEY = 'panel_custom_lists_v1';
  const IMAGE_RE = /\.(jpe?g|png|webp|gif)$/i;
  const ARCHIVE_EXT_RE = /\.(cbz|zip|pdf)$/i;

  function escapeHtml(str) {
    return String(str == null ? '' : str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function isComicImageName(name) {
    if (!name || name.endsWith('/')) return false;
    const norm = name.replace(/\\/g, '/');
    if (/^__MACOSX\//i.test(norm)) return false;
    const base = norm.split('/').pop() || '';
    if (!base || base.startsWith('.')) return false;
    return IMAGE_RE.test(base);
  }

  function getMimeType(name) {
    const ext = (name.split('.').pop() || '').toLowerCase();
    if (ext === 'png') return 'image/png';
    if (ext === 'webp') return 'image/webp';
    if (ext === 'gif') return 'image/gif';
    return 'image/jpeg';
  }

  async function inflateRaw(bytes) {
    if (typeof DecompressionStream === 'undefined') {
      throw new Error('This browser does not support DecompressionStream deflate-raw.');
    }
    const ds = new DecompressionStream('deflate-raw');
    const stream = new Blob([bytes]).stream().pipeThrough(ds);
    const buf = await new Response(stream).arrayBuffer();
    return new Uint8Array(buf);
  }

  async function extractZipPages(buffer) {
    const view = new DataView(buffer);
    const bytes = new Uint8Array(buffer);
    const len = bytes.length;

    let eocdOffset = -1;
    const minSearch = Math.max(0, len - 65557);
    for (let i = len - 22; i >= minSearch; i--) {
      if (view.getUint32(i, true) === 0x06054b50) {
        eocdOffset = i;
        break;
      }
    }
    if (eocdOffset < 0) throw new Error('Invalid CBZ/ZIP archive (missing EOCD header).');

    const totalEntries = view.getUint16(eocdOffset + 10, true);
    const cdOffset = view.getUint32(eocdOffset + 16, true);
    const decoder = new TextDecoder('utf-8');

    const entries = [];
    let ptr = cdOffset;
    for (let i = 0; i < totalEntries && ptr + 46 <= len; i++) {
      if (view.getUint32(ptr, true) !== 0x02014b50) break;
      const method = view.getUint16(ptr + 10, true);
      const compSize = view.getUint32(ptr + 20, true);
      const nameLen = view.getUint16(ptr + 28, true);
      const extraLen = view.getUint16(ptr + 30, true);
      const commentLen = view.getUint16(ptr + 32, true);
      const localHeaderOffset = view.getUint32(ptr + 42, true);
      const name = decoder.decode(bytes.subarray(ptr + 46, ptr + 46 + nameLen));
      ptr += 46 + nameLen + extraLen + commentLen;

      if (isComicImageName(name)) {
        entries.push({ name, method, compSize, localHeaderOffset });
      }
    }

    if (!entries.length) {
      throw new Error('No comic images (.jpg, .png, .webp) found inside archive.');
    }

    entries.sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true, sensitivity: 'base' }));

    const pages = [];
    for (const entry of entries) {
      const lh = entry.localHeaderOffset;
      if (lh + 30 > len || view.getUint32(lh, true) !== 0x04034b50) continue;
      const lhNameLen = view.getUint16(lh + 26, true);
      const lhExtraLen = view.getUint16(lh + 28, true);
      const dataStart = lh + 30 + lhNameLen + lhExtraLen;
      const rawSlice = bytes.subarray(dataStart, dataStart + entry.compSize);

      let outBytes;
      if (entry.method === 0) {
        outBytes = rawSlice;
      } else if (entry.method === 8) {
        outBytes = await inflateRaw(rawSlice);
      } else {
        continue;
      }
      const blob = new Blob([outBytes], { type: getMimeType(entry.name) });
      pages.push({ name: entry.name, url: URL.createObjectURL(blob) });
    }

    if (!pages.length) {
      throw new Error('Could not extract any readable image pages from archive.');
    }
    return pages;
  }

  function loadHistory() {
    try {
      const arr = JSON.parse(localStorage.getItem(HISTORY_KEY) || '[]');
      return Array.isArray(arr) ? arr : [];
    } catch (e) {
      return [];
    }
  }

  function saveHistory(list) {
    try {
      localStorage.setItem(HISTORY_KEY, JSON.stringify(list.slice(0, 100)));
    } catch (e) {}
  }

  function getCustomLists() {
    try {
      const arr = JSON.parse(localStorage.getItem(CUSTOM_LISTS_KEY) || '[]');
      return Array.isArray(arr) ? arr : [];
    } catch (e) {
      return [];
    }
  }

  function setCustomLists(lists) {
    try {
      localStorage.setItem(CUSTOM_LISTS_KEY, JSON.stringify(Array.isArray(lists) ? lists : []));
    } catch (e) {}
    renderLists();
    if (window.PanelApp && window.PanelApp.refreshSync) window.PanelApp.refreshSync();
  }

  let sessionCache = new Map(); // id -> { id, title, format, pages, pdfUrl, file }
  let activeSession = null;
  let folderNameLabel = '';
  let libSubTab = 'comics'; // 'comics' | 'lists'
  let libSearch = '';
  let libStatusFilter = 'all'; // 'all' | 'reading' | 'unread' | 'finished'
  let expandedLists = new Set();

  let readerState = {
    page: 0,
    mode: 'ltr', // ltr | rtl | double | vertical
    fit: 'fit-screen', // fit-screen | fit-width | original
    zoom: 1,
    dim: 0,
    bg: 'black', // black | charcoal | paper
    showThumbs: false
  };

  function getSavedPageForId(id) {
    const found = loadHistory().find(h => h.id === id);
    return found ? (found.currentPage || 0) : 0;
  }

  function upsertHistory(entry) {
    const list = loadHistory().filter(h => h.id !== entry.id);
    list.unshift(entry);
    saveHistory(list);
    renderLibrary();
  }

  function renderInlineListPicker(container, item, onNotify) {
    const lists = getCustomLists();
    container.innerHTML = `
      <div class="inline-list-picker">
        <div class="sources-action-title">Add to Reading List</div>
        <div style="display:flex;flex-wrap:wrap;gap:6px;">
          ${lists.map(l => {
            const exists = (l.items || []).some(x => x.type === item.type && x.refId === item.refId);
            return `<button type="button" class="release-action-chip" data-pick-list="${escapeHtml(l.id)}">${exists ? '✓ ' : '+ '}${escapeHtml(l.name)}</button>`;
          }).join('') || '<span style="font-size:12px;color:var(--muted);">No custom lists yet.</span>'}
        </div>
        <div style="display:flex;gap:6px;flex-wrap:wrap;">
          <input type="text" class="search-input" data-new-list-inline="1" placeholder="New list name..." style="flex:1 1 160px;height:34px;" />
          <button type="button" class="btn-cta" data-create-list-inline="1" style="min-height:34px;padding:4px 12px;font-size:12px;">Create &amp; Add</button>
        </div>
      </div>
    `;

    container.querySelectorAll('[data-pick-list]').forEach(btn => {
      btn.addEventListener('click', () => {
        const listId = btn.getAttribute('data-pick-list');
        const next = getCustomLists().map(l => {
          if (l.id !== listId) return l;
          const items = Array.isArray(l.items) ? l.items : [];
          const exists = items.some(x => x.type === item.type && x.refId === item.refId);
          const updatedItems = exists
            ? items.filter(x => !(x.type === item.type && x.refId === item.refId))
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
          createdAt: Date.now()
        };
        setCustomLists([created].concat(getCustomLists()));
        renderInlineListPicker(container, item, onNotify);
        if (onNotify) onNotify(`Added to "${name}"`);
      });
    }
  }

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
    const history = loadHistory().filter(h => {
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

    if (!history.length) {
      listEl.innerHTML = `
        <div class="empty-state">
          <h3>${loadHistory().length ? 'No comics match those filters' : 'No comics loaded yet'}</h3>
          <p>${loadHistory().length ? 'Clear search or status filters.' : 'Select your comics folder above or drop a .cbz, .zip, or .pdf file to read right in Panel.'}</p>
        </div>
      `;
      return;
    }

    listEl.innerHTML = history.map((h, idx) => {
      const loaded = sessionCache.has(h.id);
      const pct = h.totalPages > 0 ? Math.round(((h.currentPage + 1) / h.totalPages) * 100) : 0;
      return `
        <div class="reader-lib-card">
          <div class="reader-lib-badge">${escapeHtml(h.format || 'CBZ')}</div>
          <div class="reader-lib-info">
            <div class="reader-lib-title">${escapeHtml(h.title)}</div>
            <div class="reader-lib-meta">
              ${h.totalPages ? `Page ${h.currentPage + 1} / ${h.totalPages} (${pct}%)` : 'Ready to open'}
              · ${loaded ? 'Loaded in session' : 'Re-select folder/file to resume'}
            </div>
            ${h.totalPages ? `<div class="progress-track" style="margin-top:6px;"><div class="progress-fill" style="width:${pct}%"></div></div>` : ''}
            <div id="lib-picker-${idx}" class="hidden" style="margin-top:8px;"></div>
          </div>
          <div class="reader-lib-actions">
            <button type="button" class="btn-cta" style="min-height:34px;padding:4px 12px;font-size:12px;" data-reader-open="${escapeHtml(h.id)}">
              ${loaded ? (h.currentPage > 0 ? 'Resume' : 'Read') : 'Open File'}
            </button>
            <button type="button" class="tool-btn" data-reader-add-list="${idx}">+ List</button>
            <button type="button" class="btn-danger" style="min-height:34px;padding:4px 10px;" data-reader-del="${escapeHtml(h.id)}">Remove</button>
          </div>
        </div>
      `;
    }).join('');

    listEl.querySelectorAll('[data-reader-open]').forEach(btn => {
      btn.addEventListener('click', () => {
        const id = btn.getAttribute('data-reader-open');
        const sess = sessionCache.get(id);
        if (sess) {
          openLazyOrLoadedSession(sess);
        } else {
          const input = document.getElementById('reader-file-input');
          if (input) input.click();
        }
      });
    });

    listEl.querySelectorAll('[data-reader-add-list]').forEach(btn => {
      btn.addEventListener('click', () => {
        const idx = parseInt(btn.getAttribute('data-reader-add-list'), 10);
        const h = history[idx];
        const slot = document.getElementById(`lib-picker-${idx}`);
        if (!h || !slot) return;
        slot.classList.toggle('hidden');
        if (!slot.classList.contains('hidden')) {
          renderInlineListPicker(slot, { type: 'comic', refId: h.id, title: h.title }, (msg) => {
            if (window.PanelApp && window.PanelApp.showToast) window.PanelApp.showToast(msg);
          });
        }
      });
    });

    listEl.querySelectorAll('[data-reader-del]').forEach(btn => {
      btn.addEventListener('click', () => {
        const id = btn.getAttribute('data-reader-del');
        const sess = sessionCache.get(id);
        if (sess) {
          (sess.pages || []).forEach(p => URL.revokeObjectURL(p.url));
          if (sess.pdfUrl) URL.revokeObjectURL(sess.pdfUrl);
          sessionCache.delete(id);
        }
        saveHistory(loadHistory().filter(h => h.id !== id));
        renderLibrary();
      });
    });
  }

  function renderLists() {
    const customContainer = document.getElementById('custom-lists-container');
    const curatedContainer = document.getElementById('curated-lists-container');
    if (!customContainer || !curatedContainer) return;

    const catalog = window.MARVEL_CATALOG || { tracks: [], roadmap: [] };
    const milestoneMap = new Map((catalog.roadmap || []).map(m => [m.id, m]));
    const historyMap = new Map(loadHistory().map(h => [h.id, h]));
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
      customContainer.innerHTML = customLists.map(list => {
        const items = Array.isArray(list.items) ? list.items : [];
        const isOpen = expandedLists.has(list.id);
        const doneCount = items.filter(it => {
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
                ${items.length ? items.map(it => {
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

      customContainer.querySelectorAll('[data-toggle-custom-list]').forEach(btn => {
        btn.addEventListener('click', () => {
          const id = btn.getAttribute('data-toggle-custom-list');
          if (expandedLists.has(id)) expandedLists.delete(id);
          else expandedLists.add(id);
          renderLists();
        });
      });
      customContainer.querySelectorAll('[data-del-custom-list]').forEach(btn => {
        btn.addEventListener('click', () => {
          const id = btn.getAttribute('data-del-custom-list');
          setCustomLists(getCustomLists().filter(l => l.id !== id));
        });
      });
      customContainer.querySelectorAll('[data-open-list-item]').forEach(btn => {
        btn.addEventListener('click', () => {
          const [type, ...rest] = btn.getAttribute('data-open-list-item').split('|');
          const refId = rest.join('|');
          if (type === 'milestone' && window.PanelApp) {
            window.PanelApp.openMilestoneById(refId);
          } else if (type === 'comic') {
            const sess = sessionCache.get(refId);
            if (sess) openLazyOrLoadedSession(sess);
            else if (window.PanelApp) window.PanelApp.showToast('Re-select the comic file/folder in My Comics to open.');
          }
        });
      });
      customContainer.querySelectorAll('[data-rm-list-item]').forEach(btn => {
        btn.addEventListener('click', () => {
          const [listId, type, ...rest] = btn.getAttribute('data-rm-list-item').split('|');
          const refId = rest.join('|');
          setCustomLists(getCustomLists().map(l => {
            if (l.id !== listId) return l;
            return Object.assign({}, l, {
              items: (l.items || []).filter(x => !(x.type === type && x.refId === refId))
            });
          }));
        });
      });
    }

    const curated = (catalog.tracks || []).filter(t => t.id !== 'all');
    curatedContainer.innerHTML = curated.map(t => {
      const ids = t.ids || [];
      const done = ids.filter(id => isDoneFn(id)).length;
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
              ${ids.map(mid => {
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

    curatedContainer.querySelectorAll('[data-toggle-curated]').forEach(btn => {
      btn.addEventListener('click', () => {
        const key = 'curated_' + btn.getAttribute('data-toggle-curated');
        if (expandedLists.has(key)) expandedLists.delete(key);
        else expandedLists.add(key);
        renderLists();
      });
    });
    curatedContainer.querySelectorAll('[data-go-track]').forEach(btn => {
      btn.addEventListener('click', () => {
        if (window.PanelApp) window.PanelApp.selectTrack(btn.getAttribute('data-go-track'));
      });
    });
    curatedContainer.querySelectorAll('[data-open-curated-m]').forEach(btn => {
      btn.addEventListener('click', () => {
        if (window.PanelApp) window.PanelApp.openMilestoneById(btn.getAttribute('data-open-curated-m'));
      });
    });
  }

  async function openLazyOrLoadedSession(sess) {
    if ((sess.pages && sess.pages.length) || sess.pdfUrl) {
      openReaderSession(sess);
      return;
    }
    if (!sess.file) return;
    const statusEl = document.getElementById('reader-status');
    const setStatus = (msg) => { if (statusEl) statusEl.textContent = msg; };
    const ext = (sess.file.name.split('.').pop() || '').toLowerCase();
    if (ext === 'pdf') {
      sess.pdfUrl = URL.createObjectURL(sess.file);
      openReaderSession(sess, 0);
      return;
    }
    try {
      setStatus(`Opening ${sess.file.name}...`);
      const buf = await sess.file.arrayBuffer();
      const pages = await extractZipPages(buf);
      sess.pages = pages;
      const startPage = Math.min(getSavedPageForId(sess.id), pages.length - 1);
      setStatus('');
      openReaderSession(sess, startPage);
    } catch (err) {
      setStatus(err.message || 'Could not extract comic archive.');
    }
  }

  function handleFolderFiles(fileList) {
    const files = Array.from(fileList || []).filter(f => ARCHIVE_EXT_RE.test(f.name));
    const statusEl = document.getElementById('reader-status');
    if (!files.length) {
      if (statusEl) statusEl.textContent = 'No .cbz, .zip, or .pdf files found in that folder.';
      return;
    }
    const firstPath = files[0].webkitRelativePath || '';
    folderNameLabel = firstPath.includes('/') ? firstPath.split('/')[0] : 'Selected Folder';

    files.sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true, sensitivity: 'base' }));

    const existingMap = new Map(loadHistory().map(h => [h.id, h]));
    const manualHistory = loadHistory().filter(h => !h.fromFolder);
    const folderEntries = [];

    // Clear previous folder entries from sessionCache
    for (const [k, v] of sessionCache.entries()) {
      if (v.fromFolder) sessionCache.delete(k);
    }

    files.forEach(f => {
      const id = `${f.name}::${f.size}`;
      const ext = (f.name.split('.').pop() || '').toUpperCase() || 'CBZ';
      const title = f.name.replace(/\.[^.]+$/, '');
      const prev = existingMap.get(id);
      sessionCache.set(id, { id, title, format: ext, pages: null, pdfUrl: null, file: f, fromFolder: true });
      folderEntries.push({
        id,
        title,
        format: ext,
        currentPage: prev ? (prev.currentPage || 0) : 0,
        totalPages: prev ? (prev.totalPages || 0) : 0,
        lastOpenedAt: prev ? (prev.lastOpenedAt || Date.now()) : f.lastModified,
        fromFolder: true
      });
    });

    saveHistory(folderEntries.concat(manualHistory));
    if (statusEl) statusEl.textContent = `Found ${files.length} comic(s) in "${folderNameLabel}".`;
    renderLibrary();
  }

  async function handleFiles(fileList) {
    const files = Array.from(fileList || []);
    if (!files.length) return;
    const statusEl = document.getElementById('reader-status');
    const setStatus = (msg) => { if (statusEl) statusEl.textContent = msg; };

    if (files.length === 1 && !IMAGE_RE.test(files[0].name)) {
      const f = files[0];
      const ext = (f.name.split('.').pop() || '').toLowerCase();
      if (ext === 'cbr' || ext === 'rar') {
        setStatus('CBR (RAR) archives are not supported natively in browsers. Convert to .cbz, .zip, or .pdf.');
        return;
      }
      const id = `${f.name}::${f.size}`;
      const title = f.name.replace(/\.[^.]+$/, '');

      if (ext === 'pdf') {
        setStatus(`Loading PDF: ${f.name}...`);
        const pdfUrl = URL.createObjectURL(f);
        const sess = { id, title, format: 'PDF', pages: [], pdfUrl, fromFolder: false };
        sessionCache.set(id, sess);
        upsertHistory({ id, title, format: 'PDF', currentPage: 0, totalPages: 0, lastOpenedAt: Date.now(), fromFolder: false });
        setStatus('');
        openReaderSession(sess);
        return;
      }

      try {
        setStatus(`Extracting ${f.name}...`);
        const buf = await f.arrayBuffer();
        const pages = await extractZipPages(buf);
        const startPage = Math.min(getSavedPageForId(id), pages.length - 1);
        const sess = { id, title, format: ext.toUpperCase() || 'CBZ', pages, pdfUrl: null, fromFolder: false };
        sessionCache.set(id, sess);
        upsertHistory({ id, title, format: sess.format, currentPage: startPage, totalPages: pages.length, lastOpenedAt: Date.now(), fromFolder: false });
        setStatus('');
        openReaderSession(sess, startPage);
      } catch (err) {
        setStatus(err.message || 'Could not extract comic archive.');
      }
      return;
    }

    const imgs = files.filter(f => IMAGE_RE.test(f.name))
      .sort((a, b) => a.name.localeCompare(b.name, undefined, { numeric: true, sensitivity: 'base' }));
    if (!imgs.length) {
      setStatus('No supported comic files (.cbz, .zip, .pdf, or images) selected.');
      return;
    }
    const pages = imgs.map(f => ({ name: f.name, url: URL.createObjectURL(f) }));
    const title = imgs[0].name.replace(/\.[^.]+$/, '') + ` (+${imgs.length - 1})`;
    const id = `imgs::${title}::${imgs.length}`;
    const sess = { id, title, format: 'IMG', pages, pdfUrl: null, fromFolder: false };
    sessionCache.set(id, sess);
    upsertHistory({ id, title, format: 'IMG', currentPage: 0, totalPages: pages.length, lastOpenedAt: Date.now(), fromFolder: false });
    setStatus('');
    openReaderSession(sess, 0);
  }

  function openReaderSession(sess, overridePage) {
    activeSession = sess;
    readerState.zoom = 1;
    readerState.page = typeof overridePage === 'number' ? overridePage : getSavedPageForId(sess.id);
    if (sess.pages && sess.pages.length) {
      readerState.page = Math.max(0, Math.min(readerState.page, sess.pages.length - 1));
    }
    document.getElementById('comic-reader-overlay').classList.remove('hidden');
    document.body.style.overflow = 'hidden';
    renderReaderViewport();
  }

  function closeReader() {
    document.getElementById('comic-reader-overlay').classList.add('hidden');
    document.body.style.overflow = '';
    if (document.fullscreenElement) {
      document.exitFullscreen().catch(() => {});
    }
    activeSession = null;
  }

  function renderReaderViewport() {
    if (!activeSession) return;
    const overlay = document.getElementById('comic-reader-overlay');
    const titleEl = document.getElementById('reader-doc-title');
    const pageInfoEl = document.getElementById('reader-page-info');
    const stage = document.getElementById('reader-stage');
    const scrubber = document.getElementById('reader-scrubber');
    const dimLayer = document.getElementById('reader-dim-layer');
    const thumbsBar = document.getElementById('reader-thumbs-bar');
    const controlsWrap = document.getElementById('reader-image-controls');

    overlay.setAttribute('data-reader-bg', readerState.bg);
    dimLayer.style.opacity = String(readerState.dim);
    titleEl.textContent = activeSession.title;

    if (activeSession.pdfUrl) {
      pageInfoEl.textContent = 'PDF Document';
      controlsWrap.classList.add('hidden');
      thumbsBar.classList.add('hidden');
      stage.innerHTML = `<iframe src="${escapeHtml(activeSession.pdfUrl)}" class="reader-pdf-frame" title="${escapeHtml(activeSession.title)}"></iframe>`;
      return;
    }

    controlsWrap.classList.remove('hidden');
    const pages = activeSession.pages || [];
    const total = pages.length;
    const p = Math.max(0, Math.min(readerState.page, total - 1));
    readerState.page = p;

    upsertHistory({
      id: activeSession.id,
      title: activeSession.title,
      format: activeSession.format,
      currentPage: p,
      totalPages: total,
      lastOpenedAt: Date.now(),
      fromFolder: !!activeSession.fromFolder
    });

    pageInfoEl.textContent = `Page ${p + 1} / ${total}`;
    scrubber.min = '0';
    scrubber.max = String(Math.max(0, total - 1));
    scrubber.value = String(p);

    document.getElementById('reader-zoom-label').textContent = Math.round(readerState.zoom * 100) + '%';
    document.getElementById('reader-mode-select').value = readerState.mode;
    document.getElementById('reader-fit-select').value = readerState.fit;
    document.getElementById('reader-bg-select').value = readerState.bg;

    const fitCls = `is-${readerState.fit}`;
    const zoomStyle = `transform: scale(${readerState.zoom}); transform-origin: top center;`;

    if (readerState.mode === 'vertical') {
      stage.className = 'reader-stage is-vertical';
      stage.innerHTML = pages.map((pg, idx) => `
        <img src="${pg.url}" alt="Page ${idx + 1}" class="reader-page-img ${fitCls}" style="${zoomStyle}" loading="lazy" />
      `).join('');
    } else if (readerState.mode === 'double') {
      stage.className = 'reader-stage is-double';
      const second = p + 1 < total ? pages[p + 1] : null;
      stage.innerHTML = `
        <div class="reader-spread" style="${zoomStyle}">
          <img src="${pages[p].url}" alt="Page ${p + 1}" class="reader-page-img ${fitCls}" />
          ${second ? `<img src="${second.url}" alt="Page ${p + 2}" class="reader-page-img ${fitCls}" />` : ''}
        </div>
      `;
    } else {
      stage.className = 'reader-stage is-single';
      stage.innerHTML = `<img src="${pages[p].url}" alt="Page ${p + 1}" class="reader-page-img ${fitCls}" style="${zoomStyle}" />`;
    }

    if (readerState.showThumbs) {
      thumbsBar.classList.remove('hidden');
      thumbsBar.innerHTML = pages.map((pg, idx) => `
        <button type="button" class="reader-thumb-btn ${idx === p ? 'is-active' : ''}" data-thumb-idx="${idx}">
          <img src="${pg.url}" alt="Page ${idx + 1}" loading="lazy" />
          <span>${idx + 1}</span>
        </button>
      `).join('');
      thumbsBar.querySelectorAll('[data-thumb-idx]').forEach(btn => {
        btn.addEventListener('click', () => {
          readerState.page = parseInt(btn.getAttribute('data-thumb-idx'), 10);
          renderReaderViewport();
        });
      });
    } else {
      thumbsBar.classList.add('hidden');
    }
  }

  function stepPage(delta) {
    if (!activeSession || !activeSession.pages || !activeSession.pages.length) return;
    const total = activeSession.pages.length;
    const mult = readerState.mode === 'double' ? 2 : 1;
    const dir = readerState.mode === 'rtl' ? -delta : delta;
    const next = Math.max(0, Math.min(total - 1, readerState.page + dir * mult));
    if (next !== readerState.page) {
      readerState.page = next;
      renderReaderViewport();
    }
  }

  function switchLibSubTab(tab) {
    libSubTab = tab;
    const comicsPane = document.getElementById('reader-comics-pane');
    const listsPane = document.getElementById('reader-lists-pane');
    if (comicsPane) comicsPane.classList.toggle('hidden', tab !== 'comics');
    if (listsPane) listsPane.classList.toggle('hidden', tab !== 'lists');
    document.querySelectorAll('[data-lib-tab]').forEach(b => {
      b.classList.toggle('is-active', b.getAttribute('data-lib-tab') === tab);
    });
    if (tab === 'lists') renderLists();
    else renderLibrary();
  }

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
      dropzone.addEventListener('click', () => fileInput && fileInput.click());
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

    bind('btn-pick-folder', 'click', () => folderInput && folderInput.click());
    bind('btn-clear-folder', 'click', () => {
      folderNameLabel = '';
      for (const [k, v] of sessionCache.entries()) {
        if (v.fromFolder) sessionCache.delete(k);
      }
      saveHistory(loadHistory().filter(h => !h.fromFolder));
      const statusEl = document.getElementById('reader-status');
      if (statusEl) statusEl.textContent = '';
      renderLibrary();
    });

    document.querySelectorAll('[data-lib-tab]').forEach(btn => {
      btn.addEventListener('click', () => switchLibSubTab(btn.getAttribute('data-lib-tab')));
    });

    bind('reader-search-input', 'input', (e) => {
      libSearch = e.target.value;
      renderLibrary();
    });
    document.querySelectorAll('[data-lib-status]').forEach(btn => {
      btn.addEventListener('click', () => {
        libStatusFilter = btn.getAttribute('data-lib-status');
        document.querySelectorAll('[data-lib-status]').forEach(b => b.classList.toggle('is-active', b === btn));
        renderLibrary();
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
        createdAt: Date.now()
      };
      expandedLists.add(created.id);
      setCustomLists([created].concat(getCustomLists()));
      nameEl.value = '';
      if (noteEl) noteEl.value = '';
    });

    bind('btn-reader-close', 'click', closeReader);
    bind('btn-reader-prev', 'click', () => stepPage(-1));
    bind('btn-reader-next', 'click', () => stepPage(1));
    bind('reader-scrubber', 'input', (e) => {
      readerState.page = parseInt(e.target.value, 10) || 0;
      renderReaderViewport();
    });
    bind('reader-mode-select', 'change', (e) => {
      readerState.mode = e.target.value;
      renderReaderViewport();
    });
    bind('reader-fit-select', 'change', (e) => {
      readerState.fit = e.target.value;
      renderReaderViewport();
    });
    bind('reader-bg-select', 'change', (e) => {
      readerState.bg = e.target.value;
      renderReaderViewport();
    });
    bind('reader-dim-slider', 'input', (e) => {
      readerState.dim = parseFloat(e.target.value) || 0;
      document.getElementById('reader-dim-layer').style.opacity = String(readerState.dim);
    });
    bind('btn-reader-zoom-out', 'click', () => {
      readerState.zoom = Math.max(0.5, +(readerState.zoom - 0.25).toFixed(2));
      renderReaderViewport();
    });
    bind('btn-reader-zoom-reset', 'click', () => {
      readerState.zoom = 1;
      renderReaderViewport();
    });
    bind('btn-reader-zoom-in', 'click', () => {
      readerState.zoom = Math.min(3.5, +(readerState.zoom + 0.25).toFixed(2));
      renderReaderViewport();
    });
    bind('btn-reader-thumbs', 'click', () => {
      readerState.showThumbs = !readerState.showThumbs;
      renderReaderViewport();
    });
    bind('btn-reader-fullscreen', 'click', () => {
      const overlay = document.getElementById('comic-reader-overlay');
      if (!document.fullscreenElement) {
        overlay.requestFullscreen && overlay.requestFullscreen().catch(() => {});
      } else {
        document.exitFullscreen().catch(() => {});
      }
    });

    const stage = document.getElementById('reader-stage');
    if (stage) {
      stage.addEventListener('dblclick', () => {
        if (!activeSession || activeSession.pdfUrl) return;
        readerState.zoom = readerState.zoom > 1.05 ? 1 : 2;
        renderReaderViewport();
      });
      stage.addEventListener('click', (e) => {
        if (!activeSession || activeSession.pdfUrl || readerState.mode === 'vertical') return;
        if (readerState.zoom > 1.05) return;
        const rect = stage.getBoundingClientRect();
        const relX = (e.clientX - rect.left) / Math.max(1, rect.width);
        if (relX < 0.25) stepPage(-1);
        else if (relX > 0.75) stepPage(1);
      });
      stage.addEventListener('wheel', (e) => {
        if (!activeSession || activeSession.pdfUrl || !e.ctrlKey) return;
        e.preventDefault();
        const delta = e.deltaY < 0 ? 0.15 : -0.15;
        readerState.zoom = Math.max(0.5, Math.min(3.5, +(readerState.zoom + delta).toFixed(2)));
        renderReaderViewport();
      }, { passive: false });
    }

    document.addEventListener('keydown', (e) => {
      if (!activeSession) return;
      if (e.key === 'Escape') { closeReader(); return; }
      if (activeSession.pdfUrl) return;
      if (e.key === 'ArrowRight' || e.key === ' ') {
        e.preventDefault();
        stepPage(1);
      } else if (e.key === 'ArrowLeft') {
        e.preventDefault();
        stepPage(-1);
      } else if (e.key === '+' || e.key === '=') {
        readerState.zoom = Math.min(3.5, +(readerState.zoom + 0.25).toFixed(2));
        renderReaderViewport();
      } else if (e.key === '-') {
        readerState.zoom = Math.max(0.5, +(readerState.zoom - 0.25).toFixed(2));
        renderReaderViewport();
      } else if (e.key === 'f' || e.key === 'F') {
        const overlay = document.getElementById('comic-reader-overlay');
        if (!document.fullscreenElement) overlay.requestFullscreen && overlay.requestFullscreen().catch(() => {});
        else document.exitFullscreen().catch(() => {});
      }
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
    renderInlineListPicker
  };
})();
