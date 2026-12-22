import * as PanelCore from './core/index.js';

const {
  PanelEmptyState,
  PanelSkeleton,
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

function formatDate(ts) {
  const n = Number(ts);
  if (!n) return '—';
  const ms = n < 1e12 ? n * 1000 : n;
  try {
    return new Date(ms).toLocaleDateString();
  } catch {
    return '—';
  }
}

export function initDesktopLibrary({ PanelApp, store } = {}) {
  if (typeof window === 'undefined' || !window.__TAURI_INTERNALS__) return null;

  const invoke = window.__TAURI__?.core?.invoke;
  const listen = window.__TAURI__?.event?.listen;
  if (!invoke) return null;

  const root = document.getElementById('desktop-library-root');
  if (!root) return null;

  // Reveal desktop library container and hide web-only panes in #view-reader
  root.classList.remove('hidden');
  document.getElementById('library-subtabs')?.classList.add('hidden');
  document.getElementById('reader-comics-pane')?.classList.add('hidden');
  document.getElementById('reader-lists-pane')?.classList.add('hidden');
  document.getElementById('btn-lib-add')?.classList.add('hidden');

  const CHUNK_SIZE = 120;
  const state = {
    assetOrigin: 'http://panel-asset.localhost',
    section: 'all', // 'all' | 'continue' | 'recent' | 'favorites'
    folderId: null,
    folderPath: null,
    listId: null,
    smartFilterId: null,
    search: '',
    status: 'all',
    publisher: '',
    year: '',
    tag: '',
    sortBy: 'date_added',
    sortDir: 'desc',
    viewMode: 'grid', // 'grid' | 'table' | 'coverflow'
    groupBySeries: false,
    coverSize: 164,
    folders: [],
    folderTrees: new Map(),
    expandedFolders: new Set(),
    expandedSeries: new Set(),
    lists: [],
    tags: [],
    smartFilters: [],
    seriesGroups: [],
    totalCount: 0,
    itemCache: new Map(), // index -> comic
    pendingChunks: new Set(),
    selectedIds: new Set(),
    lastSelectedIndex: -1,
    coverFlowIndex: 0,
    scanBanner: null,
    activeDesktopComic: null,
    queryVersion: 0,
  };

  let searchTimer = null;
  let scrollRaf = null;
  let refreshTimer = null;
  let progressSyncTimer = null;
  let dragComicId = null;

  function toast(msg, tone = 'default') {
    if (PanelApp && typeof PanelApp.showToast === 'function') PanelApp.showToast(msg, tone);
  }

  function coverUrl(comicId, size = 'sm') {
    if (!comicId) return '';
    return `${state.assetOrigin}/cover/${encodeURIComponent(comicId)}?size=${size}`;
  }

  function buildQueryParams(extra = {}) {
    const params = {
      search: state.search.trim() || null,
      folder_id: state.folderId || null,
      folder_path: state.folderPath || null,
      section: (!state.folderId && !state.listId) ? state.section : null,
      list_id: state.listId || null,
      publisher: state.publisher || null,
      status: state.status !== 'all' ? state.status : null,
      year: state.year ? parseInt(state.year, 10) || null : null,
      tag: state.tag || null,
      sort_by: state.sortBy,
      sort_dir: state.sortDir,
      ...extra,
    };
    return params;
  }

  function buildShell() {
    root.innerHTML = `
      <div class="desktop-lib-shell">
        <aside class="desktop-lib-tree" id="desktop-lib-tree" aria-label="Library folders and collections">
          <div class="dlt-group">
            <div class="dlt-head"><span>Library</span></div>
            <button type="button" class="dlt-item is-active" data-dlt-section="all">All Comics</button>
            <button type="button" class="dlt-item" data-dlt-section="continue">Continue Reading</button>
            <button type="button" class="dlt-item" data-dlt-section="recent">Recently Added</button>
            <button type="button" class="dlt-item" data-dlt-section="favorites">Favorites</button>
          </div>

          <div class="dlt-group">
            <div class="dlt-head">
              <span>Folders</span>
              <div class="dlt-head-actions">
                <button type="button" class="dlt-mini-btn" id="btn-dl-rescan-all" title="Rescan all folders">↻</button>
                <button type="button" class="dlt-mini-btn" id="btn-dl-add-folder" title="Add folder">+</button>
              </div>
            </div>
            <div id="dlt-folders-list"></div>
          </div>

          <div class="dlt-group">
            <div class="dlt-head">
              <span>Reading Lists</span>
              <button type="button" class="dlt-mini-btn" id="btn-dl-new-list" title="Create reading list">+</button>
            </div>
            <div id="dlt-lists-list"></div>
          </div>

          <div class="dlt-group">
            <div class="dlt-head"><span>Smart Filters</span></div>
            <div id="dlt-smart-list"></div>
          </div>
        </aside>

        <div class="desktop-lib-main">
          <div id="desktop-scan-banner" class="desktop-scan-banner hidden" role="status" aria-live="polite">
            <div class="desktop-scan-text">
              <strong id="desktop-scan-title">Scanning folder...</strong>
              <span id="desktop-scan-file"></span>
            </div>
            <div class="panel-progress-bar" style="width:180px;">
              <div id="desktop-scan-bar" class="panel-progress-fill" style="width:0%;"></div>
            </div>
          </div>

          <div class="desktop-lib-toolbar">
            <div class="search-field" style="flex:1 1 220px;">
              <svg class="search-icon" width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="11" cy="11" r="8"/><line x1="21" y1="21" x2="16.65" y2="16.65"/></svg>
              <input id="dl-search-input" type="text" class="search-input" placeholder="Search title, series, creators..." aria-label="Search desktop library" />
            </div>

            <select id="dl-status-select" class="select-pill" aria-label="Filter status">
              <option value="all">All Status</option>
              <option value="unread">Unread</option>
              <option value="reading">Reading</option>
              <option value="finished">Finished</option>
            </select>

            <select id="dl-publisher-select" class="select-pill" aria-label="Filter publisher">
              <option value="">All Publishers</option>
              <option value="Marvel">Marvel</option>
              <option value="DC">DC</option>
              <option value="Image">Image</option>
              <option value="Dark Horse">Dark Horse</option>
              <option value="IDW">IDW</option>
            </select>

            <input id="dl-year-input" type="number" min="1930" max="2035" placeholder="Year" class="select-pill" style="width:88px;" aria-label="Filter year" />

            <select id="dl-tag-select" class="select-pill" aria-label="Filter tag">
              <option value="">All Tags</option>
            </select>

            <button type="button" id="btn-dl-save-smart" class="icon-btn has-label" title="Save current filter as Smart Filter">Save Filter</button>
          </div>

          <div class="desktop-lib-subtoolbar">
            <div id="dl-count-label" class="filter-status">0 comics</div>

            <div class="desktop-lib-view-controls">
              <label id="dl-cover-size-wrap" class="reader-dim-wrap" title="Cover size">
                <span>Size</span>
                <input id="dl-cover-size" type="range" min="120" max="240" step="8" value="164" />
              </label>

              <button type="button" id="btn-dl-series-toggle" class="icon-btn has-label" aria-pressed="false">Group by Series</button>

              <div class="view-toggle" id="dl-view-modes" role="group" aria-label="Desktop library view mode">
                <button type="button" data-dl-view="grid" class="view-btn is-active">Grid</button>
                <button type="button" data-dl-view="table" class="view-btn">Table</button>
                <button type="button" data-dl-view="coverflow" class="view-btn">Cover Flow</button>
              </div>

              <button type="button" id="btn-dl-dupes" class="icon-btn has-label">Duplicates</button>
            </div>
          </div>

          <div id="dl-bulk-bar" class="desktop-bulk-bar hidden">
            <span id="dl-bulk-count"><strong>0</strong> selected</span>
            <div class="desktop-bulk-actions">
              <button type="button" class="tool-btn" data-bulk-act="select-all">Select Loaded</button>
              <button type="button" class="tool-btn" data-bulk-act="clear">Clear</button>
              <button type="button" class="tool-btn" data-bulk-act="mark-read">Mark Read</button>
              <button type="button" class="tool-btn" data-bulk-act="mark-unread">Mark Unread</button>
              <button type="button" class="tool-btn" data-bulk-act="favorite">Favorite</button>
              <button type="button" class="tool-btn" data-bulk-act="add-list">+ List</button>
              <button type="button" class="tool-btn" data-bulk-act="edit">Bulk Edit Info</button>
              <button type="button" class="btn-danger" style="min-height:34px;padding:4px 10px;" data-bulk-act="remove">Remove from Library</button>
            </div>
          </div>

          <div id="desktop-lib-viewport" class="desktop-lib-viewport"></div>
        </div>
      </div>
    `;

    ensureOverlays();
    bindShellEvents();
  }

  function ensureOverlays() {
    if (!document.getElementById('desktop-context-menu')) {
      const menu = document.createElement('div');
      menu.id = 'desktop-context-menu';
      menu.className = 'popover-menu desktop-context-menu hidden';
      menu.setAttribute('role', 'menu');
      document.body.appendChild(menu);
    }

    if (!document.getElementById('desktop-metadata-modal')) {
      const modal = document.createElement('div');
      modal.id = 'desktop-metadata-modal';
      modal.className = 'modal-backdrop hidden';
      modal.setAttribute('role', 'dialog');
      modal.setAttribute('aria-modal', 'true');
      modal.setAttribute('aria-label', 'Edit comic metadata');
      modal.innerHTML = `
        <div class="modal-dialog">
          <div class="modal-head">
            <div>
              <p class="hero-kicker">SQLite Metadata Editor</p>
              <h3 id="dl-meta-heading" class="modal-title">Edit Comic Info</h3>
            </div>
            <button type="button" id="btn-dl-meta-close" class="icon-btn" aria-label="Close">✕</button>
          </div>
          <p class="a11y-desc" style="margin-bottom:12px;">Updates Panel's SQLite library database only — original comic files on disk are never modified.</p>
          <form id="dl-meta-form" class="a11y-stack">
            <div class="popover-grid-2">
              <div><label class="popover-label" for="dl-meta-title">Title</label><input id="dl-meta-title" type="text" class="search-input" style="padding-left:14px;" /></div>
              <div><label class="popover-label" for="dl-meta-series">Series</label><input id="dl-meta-series" type="text" class="search-input" style="padding-left:14px;" /></div>
            </div>
            <div class="popover-grid-2">
              <div><label class="popover-label" for="dl-meta-issue">Issue #</label><input id="dl-meta-issue" type="text" class="search-input" style="padding-left:14px;" /></div>
              <div><label class="popover-label" for="dl-meta-volume">Volume</label><input id="dl-meta-volume" type="text" class="search-input" style="padding-left:14px;" /></div>
            </div>
            <div class="popover-grid-2">
              <div><label class="popover-label" for="dl-meta-year">Year</label><input id="dl-meta-year" type="number" class="search-input" style="padding-left:14px;" /></div>
              <div><label class="popover-label" for="dl-meta-publisher">Publisher</label><input id="dl-meta-publisher" type="text" class="search-input" style="padding-left:14px;" /></div>
            </div>
            <div class="popover-grid-2">
              <div><label class="popover-label" for="dl-meta-creators">Creators</label><input id="dl-meta-creators" type="text" class="search-input" style="padding-left:14px;" /></div>
              <div><label class="popover-label" for="dl-meta-tags">Tags (comma-separated)</label><input id="dl-meta-tags" type="text" class="search-input" style="padding-left:14px;" /></div>
            </div>
            <div>
              <label class="popover-label" for="dl-meta-summary">Summary</label>
              <textarea id="dl-meta-summary" class="modal-textarea" style="min-height:90px;"></textarea>
            </div>
            <div class="modal-footer">
              <button type="button" id="btn-dl-meta-cancel" class="panel-btn panel-btn--secondary">Cancel</button>
              <button type="submit" class="panel-btn panel-btn--primary">Save Changes</button>
            </div>
          </form>
        </div>
      `;
      document.body.appendChild(modal);
    }

    if (!document.getElementById('desktop-duplicates-modal')) {
      const modal = document.createElement('div');
      modal.id = 'desktop-duplicates-modal';
      modal.className = 'modal-backdrop hidden';
      modal.setAttribute('role', 'dialog');
      modal.setAttribute('aria-modal', 'true');
      modal.setAttribute('aria-label', 'Duplicate comics review');
      modal.innerHTML = `
        <div class="modal-dialog" style="max-width:760px;">
          <div class="modal-head">
            <div>
              <p class="hero-kicker">Library Maintenance</p>
              <h3 class="modal-title">Duplicate Comics</h3>
            </div>
            <button type="button" id="btn-dl-dupes-close" class="icon-btn" aria-label="Close">✕</button>
          </div>
          <div style="display:flex;gap:8px;margin-bottom:14px;flex-wrap:wrap;" id="dl-dupes-mode-pills">
            <button type="button" class="pill-btn is-active" data-dupe-mode="hash">Exact File Hash</button>
            <button type="button" class="pill-btn" data-dupe-mode="series_issue">Same Series &amp; Issue</button>
          </div>
          <div id="dl-dupes-body" class="a11y-stack"></div>
        </div>
      `;
      document.body.appendChild(modal);
    }

    if (!document.getElementById('desktop-smart-filter-modal')) {
      const modal = document.createElement('div');
      modal.id = 'desktop-smart-filter-modal';
      modal.className = 'modal-backdrop hidden';
      modal.setAttribute('role', 'dialog');
      modal.setAttribute('aria-modal', 'true');
      modal.setAttribute('aria-label', 'Save Smart Filter');
      modal.innerHTML = `
        <div class="modal-dialog is-narrow">
          <div class="modal-head">
            <h3 class="modal-title">Save Smart Filter</h3>
            <button type="button" id="btn-dl-sf-close" class="icon-btn" aria-label="Close">✕</button>
          </div>
          <form id="dl-sf-form" class="a11y-stack">
            <input id="dl-sf-name" type="text" class="search-input" style="padding-left:14px;" placeholder="Filter name (e.g. Unread Marvel 2024)" required />
            <div class="modal-footer">
              <button type="button" id="btn-dl-sf-cancel" class="panel-btn panel-btn--secondary">Cancel</button>
              <button type="submit" class="panel-btn panel-btn--primary">Save Filter</button>
            </div>
          </form>
        </div>
      `;
      document.body.appendChild(modal);
    }

    if (!document.getElementById('desktop-list-picker-modal')) {
      const modal = document.createElement('div');
      modal.id = 'desktop-list-picker-modal';
      modal.className = 'modal-backdrop hidden';
      modal.setAttribute('role', 'dialog');
      modal.setAttribute('aria-modal', 'true');
      modal.setAttribute('aria-label', 'Add to Reading List');
      modal.innerHTML = `
        <div class="modal-dialog is-narrow">
          <div class="modal-head">
            <h3 class="modal-title">Add to Reading List</h3>
            <button type="button" id="btn-dl-lp-close" class="icon-btn" aria-label="Close">✕</button>
          </div>
          <div id="dl-lp-body" class="a11y-stack"></div>
        </div>
      `;
      document.body.appendChild(modal);
    }
  }

  function bindShellEvents() {
    root.querySelectorAll('[data-dlt-section]').forEach((btn) => {
      btn.addEventListener('click', () => {
        state.section = btn.getAttribute('data-dlt-section');
        state.folderId = null;
        state.folderPath = null;
        state.listId = null;
        state.smartFilterId = null;
        syncSidebarActive();
        reloadComics();
      });
    });

    document.getElementById('btn-dl-add-folder')?.addEventListener('click', addDesktopFolder);
    document.getElementById('btn-dl-rescan-all')?.addEventListener('click', () => rescanAll());
    document.getElementById('btn-dl-new-list')?.addEventListener('click', createNewListPrompt);

    document.getElementById('dl-search-input')?.addEventListener('input', (e) => {
      state.search = e.target.value;
      clearTimeout(searchTimer);
      searchTimer = setTimeout(() => reloadComics(), 150);
    });
    document.getElementById('dl-status-select')?.addEventListener('change', (e) => {
      state.status = e.target.value;
      reloadComics();
    });
    document.getElementById('dl-publisher-select')?.addEventListener('change', (e) => {
      state.publisher = e.target.value;
      reloadComics();
    });
    document.getElementById('dl-year-input')?.addEventListener('change', (e) => {
      state.year = e.target.value;
      reloadComics();
    });
    document.getElementById('dl-tag-select')?.addEventListener('change', (e) => {
      state.tag = e.target.value;
      reloadComics();
    });

    document.getElementById('dl-cover-size')?.addEventListener('input', (e) => {
      state.coverSize = parseInt(e.target.value, 10) || 164;
      if (state.viewMode === 'grid' && !state.groupBySeries && !state.listId) {
        renderViewport();
      }
    });

    document.getElementById('btn-dl-series-toggle')?.addEventListener('click', (e) => {
      state.groupBySeries = !state.groupBySeries;
      e.currentTarget.classList.toggle('is-active', state.groupBySeries);
      e.currentTarget.setAttribute('aria-pressed', String(state.groupBySeries));
      reloadComics();
    });

    document.getElementById('dl-view-modes')?.querySelectorAll('[data-dl-view]').forEach((btn) => {
      btn.addEventListener('click', () => {
        state.viewMode = btn.getAttribute('data-dl-view');
        document.getElementById('dl-view-modes')?.querySelectorAll('[data-dl-view]').forEach((b) => b.classList.toggle('is-active', b === btn));
        document.getElementById('dl-cover-size-wrap')?.classList.toggle('hidden', state.viewMode !== 'grid');
        renderViewport();
      });
    });

    document.getElementById('btn-dl-dupes')?.addEventListener('click', () => openDuplicatesDialog('hash'));
    document.getElementById('btn-dl-save-smart')?.addEventListener('click', () => {
      document.getElementById('desktop-smart-filter-modal')?.classList.remove('hidden');
      document.getElementById('dl-sf-name')?.focus();
    });

    document.getElementById('dl-bulk-bar')?.querySelectorAll('[data-bulk-act]').forEach((btn) => {
      btn.addEventListener('click', () => handleBulkAction(btn.getAttribute('data-bulk-act')));
    });

    // Context menu close on outside click
    document.addEventListener('click', (e) => {
      if (!e.target.closest('#desktop-context-menu')) {
        document.getElementById('desktop-context-menu')?.classList.add('hidden');
      }
    });
    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape') {
        document.getElementById('desktop-context-menu')?.classList.add('hidden');
        document.getElementById('desktop-metadata-modal')?.classList.add('hidden');
        document.getElementById('desktop-duplicates-modal')?.classList.add('hidden');
        document.getElementById('desktop-smart-filter-modal')?.classList.add('hidden');
        document.getElementById('desktop-list-picker-modal')?.classList.add('hidden');
      }
    });

    // Metadata modal events
    document.getElementById('btn-dl-meta-close')?.addEventListener('click', () => document.getElementById('desktop-metadata-modal')?.classList.add('hidden'));
    document.getElementById('btn-dl-meta-cancel')?.addEventListener('click', () => document.getElementById('desktop-metadata-modal')?.classList.add('hidden'));
    document.getElementById('dl-meta-form')?.addEventListener('submit', submitMetadataForm);

    // Duplicates modal events
    document.getElementById('btn-dl-dupes-close')?.addEventListener('click', () => document.getElementById('desktop-duplicates-modal')?.classList.add('hidden'));
    document.getElementById('dl-dupes-mode-pills')?.querySelectorAll('[data-dupe-mode]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const mode = btn.getAttribute('data-dupe-mode');
        document.getElementById('dl-dupes-mode-pills')?.querySelectorAll('[data-dupe-mode]').forEach((b) => b.classList.toggle('is-active', b === btn));
        openDuplicatesDialog(mode);
      });
    });

    // Smart Filter modal events
    document.getElementById('btn-dl-sf-close')?.addEventListener('click', () => document.getElementById('desktop-smart-filter-modal')?.classList.add('hidden'));
    document.getElementById('btn-dl-sf-cancel')?.addEventListener('click', () => document.getElementById('desktop-smart-filter-modal')?.classList.add('hidden'));
    document.getElementById('dl-sf-form')?.addEventListener('submit', async (e) => {
      e.preventDefault();
      const nameInput = document.getElementById('dl-sf-name');
      const name = nameInput?.value.trim();
      if (!name) return;
      const queryObj = {
        search: state.search,
        status: state.status,
        publisher: state.publisher,
        year: state.year,
        tag: state.tag,
        sortBy: state.sortBy,
        sortDir: state.sortDir,
      };
      await invoke('library_save_smart_filter', { name, query_json: JSON.stringify(queryObj) });
      if (nameInput) nameInput.value = '';
      document.getElementById('desktop-smart-filter-modal')?.classList.add('hidden');
      await loadSidebarData();
      toast(`Saved smart filter "${name}"`, 'success');
    });

    document.getElementById('btn-dl-lp-close')?.addEventListener('click', () => document.getElementById('desktop-list-picker-modal')?.classList.add('hidden'));
  }

  function syncSidebarActive() {
    root.querySelectorAll('[data-dlt-section]').forEach((btn) => {
      const match = !state.folderId && !state.listId && !state.smartFilterId && btn.getAttribute('data-dlt-section') === state.section;
      btn.classList.toggle('is-active', match);
    });
    root.querySelectorAll('[data-dlt-folder-path]').forEach((btn) => {
      const fp = btn.getAttribute('data-dlt-folder-path');
      const fid = btn.getAttribute('data-dlt-folder-id');
      btn.classList.toggle('is-active', state.folderId != null && String(state.folderId) === String(fid) && (state.folderPath || '') === (fp || ''));
    });
    root.querySelectorAll('[data-dlt-list-id]').forEach((btn) => {
      btn.classList.toggle('is-active', state.listId != null && String(state.listId) === String(btn.getAttribute('data-dlt-list-id')));
    });
    root.querySelectorAll('[data-dlt-smart-id]').forEach((btn) => {
      btn.classList.toggle('is-active', state.smartFilterId != null && String(state.smartFilterId) === String(btn.getAttribute('data-dlt-smart-id')));
    });
  }

  function renderTreeNodes(nodes, folderId, depth = 0) {
    if (!Array.isArray(nodes) || !nodes.length) return '';
    return nodes.map((n) => {
      const hasChildren = Array.isArray(n.children) && n.children.length > 0;
      const expanded = state.expandedFolders.has(`${folderId}::${n.path}`);
      return `
        <div class="dlt-tree-node" style="padding-left:${depth * 10}px;">
          <div class="dlt-tree-row">
            ${hasChildren ? `<button type="button" class="dlt-chevron" data-toggle-tree="${escapeHtml(folderId)}::${escapeHtml(n.path)}" aria-label="Toggle folder">${expanded ? '▾' : '▸'}</button>` : '<span class="dlt-chevron-spacer"></span>'}
            <button type="button" class="dlt-item" data-dlt-folder-id="${escapeHtml(folderId)}" data-dlt-folder-path="${escapeHtml(n.path)}">
              <span class="dlt-item-label">${escapeHtml(n.name)}</span>
              <span class="dlt-count">${n.count ?? 0}</span>
            </button>
          </div>
          ${(hasChildren && expanded) ? renderTreeNodes(n.children, folderId, depth + 1) : ''}
        </div>
      `;
    }).join('');
  }

  function renderSidebarLists() {
    const foldersWrap = document.getElementById('dlt-folders-list');
    if (foldersWrap) {
      if (!state.folders.length) {
        foldersWrap.innerHTML = '<div class="dlt-empty">No folders linked yet</div>';
      } else {
        foldersWrap.innerHTML = state.folders.map((f) => {
          const fidStr = String(f.id);
          const tree = state.folderTrees.get(fidStr) || [];
          const expanded = state.expandedFolders.has(`root::${fidStr}`);
          return `
            <div class="dlt-folder-block">
              <div class="dlt-tree-row">
                <button type="button" class="dlt-chevron" data-toggle-root-folder="${escapeHtml(fidStr)}" aria-label="Expand folder">${expanded ? '▾' : '▸'}</button>
                <button type="button" class="dlt-item" data-dlt-folder-id="${escapeHtml(fidStr)}" data-dlt-folder-path="">
                  <span class="dlt-item-label">${escapeHtml(f.label || f.path)}</span>
                </button>
                <button type="button" class="dlt-mini-btn" data-rescan-folder="${escapeHtml(fidStr)}" title="Rescan">↻</button>
                <button type="button" class="dlt-mini-btn" data-unlink-folder="${escapeHtml(fidStr)}" title="Remove folder from library (files stay on disk)">✕</button>
              </div>
              ${expanded ? renderTreeNodes(tree, fidStr, 1) : ''}
            </div>
          `;
        }).join('');

        foldersWrap.querySelectorAll('[data-toggle-root-folder]').forEach((btn) => {
          btn.addEventListener('click', async () => {
            const fid = String(btn.getAttribute('data-toggle-root-folder'));
            const key = `root::${fid}`;
            if (state.expandedFolders.has(key)) state.expandedFolders.delete(key);
            else {
              state.expandedFolders.add(key);
              if (!state.folderTrees.has(fid)) {
                const tree = await invoke('library_get_folder_tree', { folder_id: fid }).catch(() => []);
                state.folderTrees.set(fid, Array.isArray(tree) ? tree : []);
              }
            }
            renderSidebarLists();
          });
        });

        foldersWrap.querySelectorAll('[data-toggle-tree]').forEach((btn) => {
          btn.addEventListener('click', () => {
            const key = btn.getAttribute('data-toggle-tree');
            if (state.expandedFolders.has(key)) state.expandedFolders.delete(key);
            else state.expandedFolders.add(key);
            renderSidebarLists();
          });
        });

        foldersWrap.querySelectorAll('[data-dlt-folder-id]').forEach((btn) => {
          btn.addEventListener('click', () => {
            state.folderId = btn.getAttribute('data-dlt-folder-id');
            state.folderPath = btn.getAttribute('data-dlt-folder-path') || null;
            state.listId = null;
            state.smartFilterId = null;
            syncSidebarActive();
            reloadComics();
          });
        });

        foldersWrap.querySelectorAll('[data-rescan-folder]').forEach((btn) => {
          btn.addEventListener('click', () => {
            invoke('library_scan', { folder_id: btn.getAttribute('data-rescan-folder') }).catch((e) => toast(String(e), 'warning'));
          });
        });

        foldersWrap.querySelectorAll('[data-unlink-folder]').forEach((btn) => {
          btn.addEventListener('click', async () => {
            const fid = String(btn.getAttribute('data-unlink-folder'));
            await invoke('library_remove_folder', { folder_id: fid });
            if (state.folderId != null && String(state.folderId) === fid) {
              state.folderId = null;
              state.folderPath = null;
            }
            await refreshAll();
            toast('Folder removed from library (files kept on disk)');
          });
        });
      }
    }

    const listsWrap = document.getElementById('dlt-lists-list');
    if (listsWrap) {
      if (!state.lists.length) {
        listsWrap.innerHTML = '<div class="dlt-empty">No reading lists</div>';
      } else {
        listsWrap.innerHTML = state.lists.map((l) => `
          <div class="dlt-tree-row">
            <button type="button" class="dlt-item" data-dlt-list-id="${escapeHtml(l.id)}">
              <span class="dlt-item-label">${escapeHtml(l.name)}</span>
              <span class="dlt-count">${l.item_count ?? (l.items ? l.items.length : 0)}</span>
            </button>
            <button type="button" class="dlt-mini-btn" data-del-list="${escapeHtml(l.id)}" title="Delete list">✕</button>
          </div>
        `).join('');

        listsWrap.querySelectorAll('[data-dlt-list-id]').forEach((btn) => {
          btn.addEventListener('click', () => {
            state.listId = btn.getAttribute('data-dlt-list-id');
            state.folderId = null;
            state.folderPath = null;
            state.smartFilterId = null;
            syncSidebarActive();
            reloadComics();
          });
        });

        listsWrap.querySelectorAll('[data-del-list]').forEach((btn) => {
          btn.addEventListener('click', async () => {
            const lid = String(btn.getAttribute('data-del-list'));
            await invoke('library_delete_list', { list_id: lid });
            if (state.listId != null && String(state.listId) === lid) state.listId = null;
            await refreshAll();
          });
        });
      }
    }

    const sfWrap = document.getElementById('dlt-smart-list');
    if (sfWrap) {
      if (!state.smartFilters.length) {
        sfWrap.innerHTML = '<div class="dlt-empty">No saved filters</div>';
      } else {
        sfWrap.innerHTML = state.smartFilters.map((sf) => `
          <div class="dlt-tree-row">
            <button type="button" class="dlt-item" data-dlt-smart-id="${escapeHtml(sf.id)}">
              <span class="dlt-item-label">${escapeHtml(sf.name)}</span>
            </button>
            <button type="button" class="dlt-mini-btn" data-del-sf="${escapeHtml(sf.id)}" title="Delete smart filter">✕</button>
          </div>
        `).join('');

        sfWrap.querySelectorAll('[data-dlt-smart-id]').forEach((btn) => {
          btn.addEventListener('click', () => {
            const sfId = String(btn.getAttribute('data-dlt-smart-id'));
            const sf = state.smartFilters.find((x) => String(x.id) === sfId);
            if (!sf) return;
            try {
              const q = JSON.parse(sf.query_json || '{}');
              state.smartFilterId = String(sf.id);
              state.folderId = null;
              state.folderPath = null;
              state.listId = null;
              state.search = q.search || '';
              state.status = q.status || 'all';
              state.publisher = q.publisher || '';
              state.year = q.year || '';
              state.tag = q.tag || '';
              state.sortBy = q.sortBy || 'date_added';
              state.sortDir = q.sortDir || 'desc';
              document.getElementById('dl-search-input').value = state.search;
              document.getElementById('dl-status-select').value = state.status;
              document.getElementById('dl-publisher-select').value = state.publisher;
              document.getElementById('dl-year-input').value = state.year;
              document.getElementById('dl-tag-select').value = state.tag;
              syncSidebarActive();
              reloadComics();
            } catch {}
          });
        });

        sfWrap.querySelectorAll('[data-del-sf]').forEach((btn) => {
          btn.addEventListener('click', async () => {
            await invoke('library_delete_smart_filter', { filter_id: btn.getAttribute('data-del-sf') });
            await loadSidebarData();
          });
        });
      }
    }

    syncSidebarActive();
  }

  async function loadSidebarData() {
    const [folders, lists, tags, smartFilters] = await Promise.all([
      invoke('library_list_folders').catch(() => []),
      invoke('library_get_lists').catch(() => []),
      invoke('library_tags_list').catch(() => []),
      invoke('library_list_smart_filters').catch(() => []),
    ]);
    state.folders = Array.isArray(folders) ? folders : [];
    state.lists = Array.isArray(lists) ? lists : [];
    state.tags = Array.isArray(tags) ? tags : [];
    state.smartFilters = Array.isArray(smartFilters) ? smartFilters : [];

    const tagSel = document.getElementById('dl-tag-select');
    if (tagSel) {
      const cur = state.tag;
      tagSel.innerHTML = '<option value="">All Tags</option>' +
        state.tags.map((t) => `<option value="${escapeHtml(t.name)}">${escapeHtml(t.name)} (${t.count})</option>`).join('');
      tagSel.value = cur;
    }

    renderSidebarLists();
  }

  async function reloadComics() {
    state.queryVersion += 1;
    const version = state.queryVersion;
    state.itemCache.clear();
    state.pendingChunks.clear();
    state.selectedIds.clear();
    state.coverFlowIndex = 0;
    updateBulkBar();

    const viewport = document.getElementById('desktop-lib-viewport');
    if (viewport) viewport.innerHTML = `<div class="cover-grid">${PanelSkeleton({ variant: 'cover', count: 12 })}</div>`;

    if (state.groupBySeries && !state.listId) {
      const groups = await invoke('library_get_series_groups', {
        search: state.search.trim() || null,
        folder_id: state.folderId || null,
        status: state.status !== 'all' ? state.status : null,
        publisher: state.publisher || null,
      }).catch(() => []);
      if (version !== state.queryVersion) return;
      state.seriesGroups = Array.isArray(groups) ? groups : [];
      state.totalCount = state.seriesGroups.reduce((acc, g) => acc + (g.total_count || 0), 0);
      document.getElementById('dl-count-label').textContent = `${state.seriesGroups.length} series · ${state.totalCount} issues`;
      renderViewport();
      return;
    }

    await fetchChunk(0, version);
    if (version !== state.queryVersion) return;
    document.getElementById('dl-count-label').textContent = `${state.totalCount} comic${state.totalCount === 1 ? '' : 's'}`;
    renderViewport();
  }

  async function fetchChunk(offset, version = state.queryVersion) {
    if (state.pendingChunks.has(offset)) return;
    state.pendingChunks.add(offset);
    try {
      const res = await invoke('library_query_comics', buildQueryParams({ offset, limit: CHUNK_SIZE }));
      if (version !== state.queryVersion) return;
      state.totalCount = Number(res?.total) || 0;
      const items = Array.isArray(res?.items) ? res.items : [];
      items.forEach((item, i) => {
        state.itemCache.set(offset + i, item);
      });
    } catch (err) {
      toast(String(err), 'warning');
    } finally {
      state.pendingChunks.delete(offset);
    }
  }

  function updateBulkBar() {
    const bar = document.getElementById('dl-bulk-bar');
    const countEl = document.getElementById('dl-bulk-count');
    if (!bar || !countEl) return;
    bar.classList.toggle('hidden', state.selectedIds.size === 0);
    countEl.innerHTML = `<strong>${state.selectedIds.size}</strong> selected`;
  }

  function handleCardSelectionClick(e, comic, index) {
    if (e.shiftKey && state.lastSelectedIndex >= 0) {
      const lo = Math.min(state.lastSelectedIndex, index);
      const hi = Math.max(state.lastSelectedIndex, index);
      for (let i = lo; i <= hi; i++) {
        const c = state.itemCache.get(i);
        if (c) state.selectedIds.add(String(c.id));
      }
      updateBulkBar();
      syncCardSelectedClasses();
      return true;
    }
    if (e.ctrlKey || e.metaKey) {
      const cidStr = String(comic.id);
      if (state.selectedIds.has(cidStr)) state.selectedIds.delete(cidStr);
      else state.selectedIds.add(cidStr);
      state.lastSelectedIndex = index;
      updateBulkBar();
      syncCardSelectedClasses();
      return true;
    }
    return false;
  }

  function syncCardSelectedClasses() {
    const vp = document.getElementById('desktop-lib-viewport');
    if (!vp) return;
    vp.querySelectorAll('[data-comic-id]').forEach((el) => {
      el.classList.toggle('is-selected', state.selectedIds.has(String(el.getAttribute('data-comic-id'))));
    });
  }

  function renderViewport() {
    const vp = document.getElementById('desktop-lib-viewport');
    if (!vp) return;

    if (!state.folders.length && state.totalCount === 0 && !state.listId) {
      vp.innerHTML = PanelEmptyState({
        title: 'Add your comics folder',
        message: 'Link a folder containing .cbz, .cbr, .zip, or .pdf files. Panel indexes covers and ComicInfo.xml in the background without moving your files.',
        primaryLabel: 'Add Comics Folder',
        primaryAttrs: { id: 'btn-dl-empty-add-folder' },
      });
      document.getElementById('btn-dl-empty-add-folder')?.addEventListener('click', addDesktopFolder);
      return;
    }

    if (state.listId) {
      renderReadingListView(vp);
      return;
    }

    if (state.groupBySeries) {
      renderSeriesGroupedView(vp);
      return;
    }

    if (state.totalCount === 0) {
      vp.innerHTML = PanelEmptyState({
        title: 'No comics match these filters',
        message: 'Try clearing search, publisher, year, or status filters.',
      });
      return;
    }

    if (state.viewMode === 'table') {
      renderTableView(vp);
    } else if (state.viewMode === 'coverflow') {
      renderCoverFlowView(vp);
    } else {
      renderVirtualizedGrid(vp);
    }
  }

  // Virtualized 10,000+ Cover Grid
  function renderVirtualizedGrid(vp) {
    vp.innerHTML = `
      <div id="dl-virtual-scroll" class="desktop-virtual-scroll">
        <div id="dl-virtual-spacer" class="desktop-virtual-spacer">
          <div id="dl-virtual-grid" class="desktop-virtual-grid"></div>
        </div>
      </div>
    `;

    const scrollEl = document.getElementById('dl-virtual-scroll');
    const spacerEl = document.getElementById('dl-virtual-spacer');
    const gridEl = document.getElementById('dl-virtual-grid');

    const paintVisible = () => {
      if (!scrollEl || !spacerEl || !gridEl) return;
      const gap = 16;
      const width = Math.max(240, scrollEl.clientWidth - 8);
      const cardW = state.coverSize;
      const cols = Math.max(1, Math.floor((width + gap) / (cardW + gap)));
      const actualCardW = Math.floor((width - gap * (cols - 1)) / cols);
      const rowHeight = Math.round(actualCardW * 1.5) + 64;
      const totalRows = Math.ceil(state.totalCount / cols);

      spacerEl.style.height = `${totalRows * rowHeight}px`;
      gridEl.style.gridTemplateColumns = `repeat(${cols}, minmax(0, 1fr))`;

      const scrollTop = scrollEl.scrollTop;
      const viewH = scrollEl.clientHeight || 600;
      const startRow = Math.max(0, Math.floor(scrollTop / rowHeight) - 2);
      const endRow = Math.min(totalRows - 1, Math.ceil((scrollTop + viewH) / rowHeight) + 2);
      gridEl.style.transform = `translateY(${startRow * rowHeight}px)`;

      const startIdx = startRow * cols;
      const endIdx = Math.min(state.totalCount - 1, (endRow + 1) * cols - 1);

      const missingOffsets = new Set();
      const cardsHtml = [];
      for (let idx = startIdx; idx <= endIdx; idx++) {
        const comic = state.itemCache.get(idx);
        if (!comic) {
          const chunkOff = Math.floor(idx / CHUNK_SIZE) * CHUNK_SIZE;
          missingOffsets.add(chunkOff);
          cardsHtml.push(`<div class="panel-skeleton-cover" style="display:flex;flex-direction:column;gap:8px;"><div class="panel-skeleton-box" style="width:100%;aspect-ratio:2/3;"></div><div class="panel-skeleton-box" style="width:80%;height:12px;"></div></div>`);
          continue;
        }
        const pct = comic.page_count > 0 ? Math.round(((comic.current_page + 1) / comic.page_count) * 100) : 0;
        const selected = state.selectedIds.has(String(comic.id));
        const isDone = comic.read_status === 'finished' || comic.read_status === 'read';
        const badge = comic.format || 'CBZ';
        const sub = comic.series
          ? `${comic.series}${comic.issue_num ? ` #${comic.issue_num}` : ''}`
          : (comic.year ? String(comic.year) : (comic.publisher || ''));

        cardsHtml.push(`
          <div class="desktop-comic-card ${selected ? 'is-selected' : ''}" data-comic-id="${escapeHtml(comic.id)}" data-comic-idx="${idx}" tabindex="0">
            <div class="panel-cover-frame">
              <img src="${escapeHtml(coverUrl(comic.id, 'sm'))}" alt="${escapeHtml(comic.title)}" class="panel-cover-img" loading="lazy" onerror="this.style.display='none';this.nextElementSibling.style.display='flex';" />
              <div class="panel-cover-placeholder" style="display:none;">${escapeHtml(comic.title)}</div>
              <span class="panel-cover-badge">${escapeHtml(badge)}</span>
              ${comic.is_favorite ? '<span class="desktop-fav-badge" title="Favorite">★</span>' : ''}
              ${isDone ? '<span class="shelf-badge-done" title="Read">✓</span>' : ''}
              ${pct > 0 ? `<div class="panel-cover-progress"><div class="panel-progress-bar"><div class="panel-progress-fill" style="width:${pct}%;"></div></div></div>` : ''}
            </div>
            <div class="panel-cover-title">${escapeHtml(comic.title)}</div>
            ${sub ? `<div class="panel-cover-subtitle">${escapeHtml(sub)}</div>` : ''}
          </div>
        `);
      }

      gridEl.innerHTML = cardsHtml.join('');
      bindComicCardElements(gridEl);

      if (missingOffsets.size) {
        const ver = state.queryVersion;
        Promise.all(Array.from(missingOffsets).map((off) => fetchChunk(off, ver))).then(() => {
          if (ver === state.queryVersion) paintVisible();
        });
      }
    };

    scrollEl.addEventListener('scroll', () => {
      if (scrollRaf) return;
      scrollRaf = requestAnimationFrame(() => {
        scrollRaf = null;
        paintVisible();
      });
    });

    paintVisible();
  }

  function bindComicCardElements(container) {
    container.querySelectorAll('[data-comic-id]').forEach((el) => {
      const id = el.getAttribute('data-comic-id');
      const idx = parseInt(el.getAttribute('data-comic-idx'), 10);
      const comic = state.itemCache.get(idx);
      if (!comic) return;

      el.addEventListener('click', (e) => {
        if (handleCardSelectionClick(e, comic, idx)) return;
        openDesktopComic(comic);
      });

      el.addEventListener('keydown', (e) => {
        if (e.key === 'Enter') {
          e.preventDefault();
          openDesktopComic(comic);
        }
      });

      el.addEventListener('contextmenu', (e) => {
        e.preventDefault();
        const idStr = String(id);
        if (!state.selectedIds.has(idStr)) {
          state.selectedIds.clear();
          state.selectedIds.add(idStr);
          updateBulkBar();
          syncCardSelectedClasses();
        }
        showContextMenu(e.clientX, e.clientY, comic);
      });
    });
  }

  // Sortable Table View
  function renderTableView(vp) {
    const cols = [
      ['title', 'Title'],
      ['series', 'Series'],
      ['issue_num', 'Issue'],
      ['publisher', 'Publisher'],
      ['year', 'Year'],
      ['page_count', 'Pages'],
      ['current_page', 'Progress'],
      ['date_added', 'Date Added'],
    ];

    const rows = [];
    for (let i = 0; i < Math.min(state.totalCount, CHUNK_SIZE); i++) {
      const c = state.itemCache.get(i);
      if (!c) continue;
      const pct = c.page_count > 0 ? Math.round(((c.current_page + 1) / c.page_count) * 100) : 0;
      const sel = state.selectedIds.has(String(c.id));
      const isDone = c.read_status === 'finished' || c.read_status === 'read';
      rows.push(`
        <tr class="desktop-table-row ${sel ? 'is-selected' : ''}" data-comic-id="${escapeHtml(c.id)}" data-comic-idx="${i}">
          <td><strong>${escapeHtml(c.title)}</strong></td>
          <td>${escapeHtml(c.series || '—')}</td>
          <td class="mono-cell">${escapeHtml(c.issue_num || '—')}</td>
          <td>${escapeHtml(c.publisher || '—')}</td>
          <td class="mono-cell">${c.year || '—'}</td>
          <td class="mono-cell">${c.page_count || '—'}</td>
          <td class="mono-cell">${isDone ? '100%' : (pct ? `${pct}%` : 'Unread')}</td>
          <td class="mono-cell">${formatDate(c.date_added)}</td>
        </tr>
      `);
    }

    vp.innerHTML = `
      <div class="desktop-table-wrap">
        <table class="desktop-table">
          <thead>
            <tr>
              ${cols.map(([key, label]) => {
                const active = state.sortBy === key;
                const arrow = active ? (state.sortDir === 'asc' ? ' ↑' : ' ↓') : '';
                return `<th><button type="button" class="desktop-th-btn ${active ? 'is-active' : ''}" data-sort-col="${key}">${escapeHtml(label)}${arrow}</button></th>`;
              }).join('')}
            </tr>
          </thead>
          <tbody>${rows.join('')}</tbody>
        </table>
      </div>
    `;

    vp.querySelectorAll('[data-sort-col]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const col = btn.getAttribute('data-sort-col');
        if (state.sortBy === col) state.sortDir = state.sortDir === 'asc' ? 'desc' : 'asc';
        else { state.sortBy = col; state.sortDir = 'asc'; }
        reloadComics();
      });
    });

    bindComicCardElements(vp);
  }

  // Cover Flow Carousel View
  function renderCoverFlowView(vp) {
    const count = Math.min(state.totalCount, CHUNK_SIZE);
    const curIdx = Math.max(0, Math.min(state.coverFlowIndex, count - 1));
    state.coverFlowIndex = curIdx;
    const active = state.itemCache.get(curIdx);

    const visibleIndices = [];
    for (let offset = -3; offset <= 3; offset++) {
      const i = curIdx + offset;
      if (i >= 0 && i < count) visibleIndices.push({ i, offset, comic: state.itemCache.get(i) });
    }

    vp.innerHTML = `
      <div class="coverflow-wrap" tabindex="0" id="dl-coverflow-stage">
        <div class="coverflow-stage">
          ${visibleIndices.map(({ i, offset, comic }) => {
            if (!comic) return '';
            const tx = offset * 135;
            const rot = offset === 0 ? 0 : (offset < 0 ? 28 : -28);
            const scale = offset === 0 ? 1 : Math.max(0.68, 0.86 - Math.abs(offset) * 0.06);
            const z = 10 - Math.abs(offset);
            return `
              <button type="button" class="coverflow-card ${offset === 0 ? 'is-active' : ''}" data-cf-idx="${i}"
                style="transform:translateX(${tx}px) perspective(900px) rotateY(${rot}deg) scale(${scale});z-index:${z};opacity:${offset === 0 ? 1 : 0.72};">
                <img src="${escapeHtml(coverUrl(comic.id, offset === 0 ? 'md' : 'sm'))}" alt="${escapeHtml(comic.title)}" />
              </button>
            `;
          }).join('')}
        </div>

        <input id="dl-cf-scrubber" type="range" min="0" max="${Math.max(0, count - 1)}" value="${curIdx}" class="reader-scrubber" style="max-width:420px;width:100%;" aria-label="Cover Flow scrubber" />

        ${active ? `
          <div class="coverflow-meta">
            <h3>${escapeHtml(active.title)}</h3>
            <p>${escapeHtml([active.series, active.issue_num ? `#${active.issue_num}` : '', active.publisher, active.year].filter(Boolean).join(' · ') || active.format)}</p>
            <div style="display:flex;gap:8px;justify-content:center;flex-wrap:wrap;">
              <button type="button" class="panel-btn panel-btn--primary" id="btn-cf-open">Open Comic</button>
              <button type="button" class="panel-btn panel-btn--secondary" id="btn-cf-edit">Edit Info</button>
            </div>
          </div>
        ` : ''}
      </div>
    `;

    const stage = document.getElementById('dl-coverflow-stage');
    stage?.querySelectorAll('[data-cf-idx]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const idx = parseInt(btn.getAttribute('data-cf-idx'), 10);
        if (idx === state.coverFlowIndex && active) openDesktopComic(active);
        else {
          state.coverFlowIndex = idx;
          renderCoverFlowView(vp);
        }
      });
    });

    document.getElementById('dl-cf-scrubber')?.addEventListener('input', (e) => {
      state.coverFlowIndex = parseInt(e.target.value, 10) || 0;
      renderCoverFlowView(vp);
    });
    document.getElementById('btn-cf-open')?.addEventListener('click', () => active && openDesktopComic(active));
    document.getElementById('btn-cf-edit')?.addEventListener('click', () => active && openMetadataEditor([active]));

    stage?.addEventListener('wheel', (e) => {
      e.preventDefault();
      const delta = e.deltaY > 0 || e.deltaX > 0 ? 1 : -1;
      state.coverFlowIndex = Math.max(0, Math.min(count - 1, state.coverFlowIndex + delta));
      renderCoverFlowView(vp);
    }, { passive: false });

    stage?.addEventListener('keydown', (e) => {
      if (e.key === 'ArrowRight') {
        e.preventDefault();
        state.coverFlowIndex = Math.min(count - 1, state.coverFlowIndex + 1);
        renderCoverFlowView(vp);
      } else if (e.key === 'ArrowLeft') {
        e.preventDefault();
        state.coverFlowIndex = Math.max(0, state.coverFlowIndex - 1);
        renderCoverFlowView(vp);
      } else if (e.key === 'Enter' && active) {
        e.preventDefault();
        openDesktopComic(active);
      }
    });
  }

  // Series Grouping View
  function renderSeriesGroupedView(vp) {
    if (!state.seriesGroups.length) {
      vp.innerHTML = PanelEmptyState({ title: 'No series groups found', message: 'Try adjusting your filters.' });
      return;
    }

    vp.innerHTML = `
      <div class="a11y-stack">
        ${state.seriesGroups.map((g) => {
          const isOpen = state.expandedSeries.has(g.series);
          return `
            <div class="list-card">
              <div class="list-card-head" style="align-items:center;">
                <div style="display:flex;align-items:center;gap:12px;min-width:0;flex:1;">
                  <img src="${escapeHtml(coverUrl(g.cover_comic_id, 'sm'))}" alt="" style="width:44px;aspect-ratio:2/3;border-radius:6px;object-fit:cover;background:var(--panel-surface-raised);" />
                  <div style="min-width:0;">
                    <h4 class="list-card-title">${escapeHtml(g.series)}</h4>
                    <div class="reader-lib-meta">${g.total_count} issues · ${g.unread_count} unread${g.publishers?.length ? ` · ${escapeHtml(g.publishers.join(', '))}` : ''}</div>
                  </div>
                </div>
                <div style="display:flex;gap:8px;flex-wrap:wrap;">
                  ${g.next_unread_comic_id ? `<button type="button" class="panel-btn panel-btn--primary" data-series-next="${escapeHtml(g.next_unread_comic_id)}" data-series-name="${escapeHtml(g.series)}">Next Unread Issue</button>` : ''}
                  <button type="button" class="tool-btn" data-toggle-series="${escapeHtml(g.series)}">${isOpen ? 'Hide Issues' : 'Show Issues'}</button>
                </div>
              </div>
              ${isOpen ? `<div class="cover-grid" data-series-drawer="${escapeHtml(g.series)}" style="margin-top:14px;">${PanelSkeleton({ variant: 'cover', count: 4 })}</div>` : ''}
            </div>
          `;
        }).join('')}
      </div>
    `;

    vp.querySelectorAll('[data-series-next]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const cid = String(btn.getAttribute('data-series-next'));
        const seriesName = btn.getAttribute('data-series-name');
        const res = await invoke('library_query_comics', { series: seriesName, limit: 200, offset: 0 }).catch(() => null);
        const found = (res?.items || []).find((c) => String(c.id) === cid) || (res?.items || [])[0];
        if (found) openDesktopComic(found);
      });
    });

    vp.querySelectorAll('[data-toggle-series]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        const s = btn.getAttribute('data-toggle-series');
        if (state.expandedSeries.has(s)) {
          state.expandedSeries.delete(s);
          renderSeriesGroupedView(vp);
        } else {
          state.expandedSeries.add(s);
          renderSeriesGroupedView(vp);
          const drawer = vp.querySelector(`[data-series-drawer="${CSS.escape(s)}"]`);
          const res = await invoke('library_query_comics', { series: s, sort_by: 'issue_num', sort_dir: 'asc', limit: 200, offset: 0 }).catch(() => ({ items: [] }));
          if (drawer) {
            const items = res?.items || [];
            drawer.innerHTML = items.map((c) => `
              <button type="button" class="panel-cover-card" data-drawer-comic="${escapeHtml(c.id)}">
                <div class="panel-cover-frame">
                  <img src="${escapeHtml(coverUrl(c.id, 'sm'))}" alt="${escapeHtml(c.title)}" class="panel-cover-img" loading="lazy" />
                  ${c.issue_num ? `<span class="panel-cover-badge">#${escapeHtml(c.issue_num)}</span>` : ''}
                </div>
                <span class="panel-cover-title">${escapeHtml(c.title)}</span>
              </button>
            `).join('');
            drawer.querySelectorAll('[data-drawer-comic]').forEach((cBtn, idx) => {
              cBtn.addEventListener('click', () => openDesktopComic(items[idx]));
            });
          }
        }
      });
    });
  }

  // Reading List View with Drag-and-Drop Reordering
  function renderReadingListView(vp) {
    const listObj = state.lists.find((l) => String(l.id) === String(state.listId));
    const items = [];
    for (let i = 0; i < Math.min(state.totalCount, CHUNK_SIZE); i++) {
      const c = state.itemCache.get(i);
      if (c) items.push(c);
    }

    if (!items.length) {
      vp.innerHTML = PanelEmptyState({
        title: listObj ? `"${listObj.name}" is empty` : 'Reading list is empty',
        message: 'Right-click any comic in your library or use Bulk Actions → + List to add comics here.',
      });
      return;
    }

    vp.innerHTML = `
      <div class="list-card" style="margin-bottom:12px;">
        <div class="list-card-head">
          <div>
            <h3 class="list-card-title">${escapeHtml(listObj?.name || 'Reading List')}</h3>
            <p class="list-card-note">Drag rows to reorder reading sequence (${items.length} comics)</p>
          </div>
        </div>
      </div>
      <div class="lists-stack" id="dl-reorder-list">
        ${items.map((c, idx) => `
          <div class="reader-lib-card desktop-drag-row" draggable="true" data-drag-id="${escapeHtml(c.id)}" data-comic-idx="${idx}">
            <span class="drag-handle" aria-hidden="true">⋮⋮</span>
            <img src="${escapeHtml(coverUrl(c.id, 'sm'))}" alt="" style="width:40px;aspect-ratio:2/3;border-radius:6px;object-fit:cover;background:var(--panel-surface-raised);" />
            <div class="reader-lib-info">
              <div class="reader-lib-title">${escapeHtml(c.title)}</div>
              <div class="reader-lib-meta">${escapeHtml([c.series, c.issue_num ? `#${c.issue_num}` : '', c.format].filter(Boolean).join(' · '))}</div>
            </div>
            <div class="reader-lib-actions">
              <button type="button" class="panel-btn panel-btn--primary" data-list-open="${idx}">Open</button>
              <button type="button" class="tool-btn" data-list-remove="${escapeHtml(c.id)}">Remove</button>
            </div>
          </div>
        `).join('')}
      </div>
    `;

    const listEl = document.getElementById('dl-reorder-list');
    listEl?.querySelectorAll('[data-list-open]').forEach((btn) => {
      btn.addEventListener('click', () => openDesktopComic(items[parseInt(btn.getAttribute('data-list-open'), 10)]));
    });
    listEl?.querySelectorAll('[data-list-remove]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        await invoke('library_remove_from_list', { list_id: state.listId, comic_ids: [btn.getAttribute('data-list-remove')] });
        await refreshAll();
      });
    });

    listEl?.querySelectorAll('.desktop-drag-row').forEach((row) => {
      row.addEventListener('dragstart', () => {
        dragComicId = row.getAttribute('data-drag-id');
        row.classList.add('is-dragging');
      });
      row.addEventListener('dragend', () => {
        row.classList.remove('is-dragging');
        dragComicId = null;
      });
      row.addEventListener('dragover', (e) => {
        e.preventDefault();
        row.classList.add('is-drag-target');
      });
      row.addEventListener('dragleave', () => row.classList.remove('is-drag-target'));
      row.addEventListener('drop', async (e) => {
        e.preventDefault();
        row.classList.remove('is-drag-target');
        const targetId = String(row.getAttribute('data-drag-id'));
        if (!dragComicId || String(dragComicId) === targetId) return;
        const ids = items.map((x) => String(x.id));
        const from = ids.indexOf(String(dragComicId));
        const to = ids.indexOf(targetId);
        if (from < 0 || to < 0) return;
        ids.splice(to, 0, ids.splice(from, 1)[0]);
        await invoke('library_reorder_list', { list_id: state.listId, comic_ids: ids });
        await reloadComics();
        toast('Reading list order saved');
      });
    });
  }

  // Context Menu & Actions
  function showContextMenu(x, y, comic) {
    const menu = document.getElementById('desktop-context-menu');
    if (!menu) return;
    const isFinished = comic.read_status === 'finished' || comic.read_status === 'read';
    menu.innerHTML = `
      <button type="button" class="popover-menu-item" data-ctx="open">Open in Reader</button>
      <button type="button" class="popover-menu-item" data-ctx="toggle-read">${isFinished ? 'Mark Unread' : 'Mark Read'}</button>
      <button type="button" class="popover-menu-item" data-ctx="favorite">${comic.is_favorite ? 'Remove Favorite' : 'Add to Favorites'}</button>
      <button type="button" class="popover-menu-item" data-ctx="add-list">Add to Reading List...</button>
      <button type="button" class="popover-menu-item" data-ctx="edit">Edit Metadata...</button>
      <button type="button" class="popover-menu-item" data-ctx="show-folder">Show in Folder</button>
      <button type="button" class="popover-menu-item" style="color:var(--panel-accent);" data-ctx="remove">Remove from Library</button>
    `;

    const pad = 12;
    menu.classList.remove('hidden');
    const left = Math.min(x, window.innerWidth - 230 - pad);
    const top = Math.min(y, window.innerHeight - 280 - pad);
    menu.style.left = `${Math.max(pad, left)}px`;
    menu.style.top = `${Math.max(pad, top)}px`;
    menu.style.right = 'auto';

    menu.querySelectorAll('[data-ctx]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        menu.classList.add('hidden');
        const act = btn.getAttribute('data-ctx');
        const ids = state.selectedIds.size ? Array.from(state.selectedIds) : [String(comic.id)];
        if (act === 'open') {
          openDesktopComic(comic);
        } else if (act === 'toggle-read') {
          await invoke('library_update_comics', { comic_ids: ids, patch: { read_status: isFinished ? 'unread' : 'finished' } });
          reloadComics();
        } else if (act === 'favorite') {
          await invoke('library_update_comics', { comic_ids: ids, patch: { is_favorite: !comic.is_favorite } });
          reloadComics();
        } else if (act === 'add-list') {
          openListPickerModal(ids);
        } else if (act === 'edit') {
          const comics = Array.from(state.itemCache.values()).filter((c) => ids.includes(String(c.id)));
          openMetadataEditor(comics.length ? comics : [comic]);
        } else if (act === 'show-folder') {
          await invoke('library_show_in_folder', { comic_id: comic.id }).catch((err) => toast(String(err), 'warning'));
        } else if (act === 'remove') {
          await invoke('library_remove_comics', { comic_ids: ids });
          state.selectedIds.clear();
          await refreshAll();
          toast('Removed from Panel library (files kept on disk)');
        }
      });
    });
  }

  async function handleBulkAction(act) {
    const ids = Array.from(state.selectedIds);
    if (act === 'clear') {
      state.selectedIds.clear();
      updateBulkBar();
      syncCardSelectedClasses();
      return;
    }
    if (act === 'select-all') {
      for (const c of state.itemCache.values()) state.selectedIds.add(String(c.id));
      updateBulkBar();
      syncCardSelectedClasses();
      return;
    }
    if (!ids.length) return;

    if (act === 'mark-read') {
      await invoke('library_update_comics', { comic_ids: ids, patch: { read_status: 'finished' } });
      reloadComics();
    } else if (act === 'mark-unread') {
      await invoke('library_update_comics', { comic_ids: ids, patch: { read_status: 'unread', current_page: 0 } });
      reloadComics();
    } else if (act === 'favorite') {
      await invoke('library_update_comics', { comic_ids: ids, patch: { is_favorite: true } });
      reloadComics();
    } else if (act === 'add-list') {
      openListPickerModal(ids);
    } else if (act === 'edit') {
      const comics = Array.from(state.itemCache.values()).filter((c) => ids.includes(String(c.id)));
      openMetadataEditor(comics);
    } else if (act === 'remove') {
      await invoke('library_remove_comics', { comic_ids: ids });
      state.selectedIds.clear();
      await refreshAll();
      toast(`Removed ${ids.length} item(s) from library`);
    }
  }

  let editingComicIds = [];
  function openMetadataEditor(comics) {
    if (!comics || !comics.length) return;
    editingComicIds = comics.map((c) => String(c.id));
    const isBulk = comics.length > 1;
    const first = comics[0];
    document.getElementById('dl-meta-heading').textContent = isBulk ? `Bulk Edit (${comics.length} comics)` : `Edit: ${first.title}`;
    const setField = (id, val, ph = '') => {
      const el = document.getElementById(id);
      if (!el) return;
      el.value = isBulk ? '' : (val ?? '');
      el.placeholder = isBulk ? (ph || 'Leave blank to keep existing') : '';
    };
    setField('dl-meta-title', first.title);
    setField('dl-meta-series', first.series);
    setField('dl-meta-issue', first.issue_num);
    setField('dl-meta-volume', first.volume);
    setField('dl-meta-year', first.year);
    setField('dl-meta-publisher', first.publisher);
    setField('dl-meta-creators', first.creators);
    setField('dl-meta-tags', Array.isArray(first.tags) ? first.tags.join(', ') : (first.tags || ''));
    setField('dl-meta-summary', first.summary);

    document.getElementById('desktop-metadata-modal')?.classList.remove('hidden');
  }

  async function submitMetadataForm(e) {
    e.preventDefault();
    if (!editingComicIds.length) return;
    const isBulk = editingComicIds.length > 1;
    const patch = {};
    const readVal = (id) => document.getElementById(id)?.value.trim() || '';

    const title = readVal('dl-meta-title');
    const series = readVal('dl-meta-series');
    const issueNum = readVal('dl-meta-issue');
    const volume = readVal('dl-meta-volume');
    const year = readVal('dl-meta-year');
    const publisher = readVal('dl-meta-publisher');
    const creators = readVal('dl-meta-creators');
    const tagsRaw = readVal('dl-meta-tags');
    const summary = readVal('dl-meta-summary');

    if (!isBulk || title) patch.title = title;
    if (!isBulk || series) patch.series = series;
    if (!isBulk || issueNum) patch.issue_num = issueNum;
    if (!isBulk || volume) patch.volume = volume ? String(volume) : '';
    if (!isBulk || year) patch.year = year ? parseInt(year, 10) : null;
    if (!isBulk || publisher) patch.publisher = publisher;
    if (!isBulk || creators) patch.creators = creators;
    if (!isBulk || tagsRaw) patch.tags = tagsRaw ? tagsRaw.split(',').map((t) => t.trim()).filter(Boolean) : [];
    if (!isBulk || summary) patch.summary = summary;

    await invoke('library_update_comics', { comic_ids: editingComicIds, patch });
    document.getElementById('desktop-metadata-modal')?.classList.add('hidden');
    await loadSidebarData();
    await reloadComics();
    toast('Metadata updated in SQLite library', 'success');
  }

  async function openListPickerModal(comicIds) {
    const body = document.getElementById('dl-lp-body');
    const modal = document.getElementById('desktop-list-picker-modal');
    if (!body || !modal) return;
    await loadSidebarData();
    body.innerHTML = `
      <div class="a11y-stack">
        ${state.lists.map((l) => `<button type="button" class="panel-btn panel-btn--secondary" data-lp-pick="${escapeHtml(l.id)}">${escapeHtml(l.name)} (${l.item_count ?? 0})</button>`).join('') || '<p class="a11y-desc">No lists yet. Create one below.</p>'}
        <form id="dl-lp-create" style="display:flex;gap:8px;">
          <input id="dl-lp-name" type="text" class="search-input" style="padding-left:14px;" placeholder="New list name..." required />
          <button type="submit" class="panel-btn panel-btn--primary">Create &amp; Add</button>
        </form>
      </div>
    `;
    modal.classList.remove('hidden');

    body.querySelectorAll('[data-lp-pick]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        await invoke('library_add_to_list', { list_id: btn.getAttribute('data-lp-pick'), comic_ids: comicIds });
        modal.classList.add('hidden');
        await loadSidebarData();
        toast('Added to reading list', 'success');
      });
    });

    document.getElementById('dl-lp-create')?.addEventListener('submit', async (e) => {
      e.preventDefault();
      const name = document.getElementById('dl-lp-name')?.value.trim();
      if (!name) return;
      const created = await invoke('library_create_list', { name });
      if (created?.id) {
        await invoke('library_add_to_list', { list_id: created.id, comic_ids: comicIds });
      }
      modal.classList.add('hidden');
      await loadSidebarData();
      toast(`Added to "${name}"`, 'success');
    });
  }

  async function openDuplicatesDialog(mode = 'hash') {
    const modal = document.getElementById('desktop-duplicates-modal');
    const body = document.getElementById('dl-dupes-body');
    if (!modal || !body) return;
    modal.classList.remove('hidden');
    body.innerHTML = PanelSkeleton({ variant: 'row', count: 3 });

    const groups = await invoke('library_find_duplicates', { mode }).catch(() => []);
    if (!Array.isArray(groups) || !groups.length) {
      body.innerHTML = PanelEmptyState({
        title: 'No duplicates found',
        message: mode === 'hash' ? 'All indexed comic files have unique file hashes.' : 'No duplicate series + issue numbers detected.',
      });
      return;
    }

    body.innerHTML = groups.map((g) => `
      <div class="list-card">
        <div class="list-card-head">
          <div>
            <h4 class="list-card-title">${escapeHtml(g.reason || g.group_key)}</h4>
            <p class="list-card-note">${(g.items || []).length} matching files</p>
          </div>
        </div>
        <div class="list-items-wrap">
          ${(g.items || []).map((item) => `
            <div class="list-item-row">
              <div style="min-width:0;flex:1;">
                <div style="font-size:13px;font-weight:600;">${escapeHtml(item.title)}</div>
                <div class="source-item-url">${escapeHtml(item.path)} · ${formatBytes(item.file_size)}</div>
              </div>
              <div style="display:flex;gap:6px;">
                <button type="button" class="tool-btn" data-dupe-show="${escapeHtml(item.id)}">Folder</button>
                <button type="button" class="btn-danger" style="min-height:32px;padding:4px 10px;" data-dupe-rm="${escapeHtml(item.id)}">Remove</button>
              </div>
            </div>
          `).join('')}
        </div>
      </div>
    `).join('');

    body.querySelectorAll('[data-dupe-show]').forEach((btn) => {
      btn.addEventListener('click', () => invoke('library_show_in_folder', { comic_id: btn.getAttribute('data-dupe-show') }).catch(() => {}));
    });
    body.querySelectorAll('[data-dupe-rm]').forEach((btn) => {
      btn.addEventListener('click', async () => {
        await invoke('library_remove_comics', { comic_ids: [btn.getAttribute('data-dupe-rm')] });
        await openDuplicatesDialog(mode);
        await reloadComics();
      });
    });
  }

  async function addDesktopFolder() {
    const path = await invoke('pick_library_folder').catch(() => null);
    if (!path) return;
    const folder = await invoke('library_add_folder', { path }).catch((e) => { toast(String(e), 'warning'); return null; });
    if (folder?.id) {
      await invoke('library_scan', { folder_id: folder.id }).catch(() => {});
      await loadSidebarData();
      toast('Scanning folder in background...');
    }
  }

  async function rescanAll() {
    await invoke('library_scan', { folder_id: null }).catch((e) => toast(String(e), 'warning'));
    toast('Rescanning library folders...');
  }

  async function createNewListPrompt() {
    const name = window.prompt('New reading list name:');
    if (!name || !name.trim()) return;
    await invoke('library_create_list', { name: name.trim() });
    await loadSidebarData();
    toast(`Created list "${name.trim()}"`, 'success');
  }

  async function openDesktopComic(comic) {
    if (!comic || !comic.path) return;
    if (!isAllowedComicFile(comic.path)) {
      toast('Unsupported file format.', 'warning');
      return;
    }
    if (window.PanelReader && typeof window.PanelReader.openDesktopComic === 'function') {
      try {
        await window.PanelReader.openDesktopComic(comic.id);
        return;
      } catch (err) {
        toast(String(err) || 'Could not open comic.', 'warning');
        return;
      }
    }
    try {
      const bytes = await invoke('read_comic_file_bytes', { path: comic.path });
      const uint8 = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
      const ext = (comic.filename.split('.').pop() || '').toLowerCase();
      const mime = ext === 'pdf'
        ? 'application/pdf'
        : (ext === 'cbr'
          ? 'application/vnd.comicbook-rar'
          : (ext === 'zip' ? 'application/zip' : 'application/vnd.comicbook+zip'));
      const file = new File([uint8], comic.filename, { type: mime });
      const historyId = `${comic.filename}::${comic.file_size}`;
      state.activeDesktopComic = { id: comic.id, historyId };

      await invoke('library_update_comics', {
        comic_ids: [comic.id],
        patch: { last_opened_at: Math.floor(Date.now() / 1000) },
      }).catch(() => {});

      if (window.PanelReader && typeof window.PanelReader.handleFiles === 'function') {
        await window.PanelReader.handleFiles([file]);
      }
    } catch (err) {
      toast(String(err) || 'Could not open comic file.', 'warning');
    }
  }

  function syncReaderProgressToSqlite() {
    if (!state.activeDesktopComic || !store) return;
    const { id, historyId } = state.activeDesktopComic;
    const hist = store.getReaderHistory().find((h) => h.id === historyId);
    if (!hist) return;

    clearTimeout(progressSyncTimer);
    progressSyncTimer = setTimeout(() => {
      const total = hist.totalPages || 0;
      const page = hist.currentPage || 0;
      const readStatus = total > 0 && page >= total - 1 ? 'finished' : (page > 0 ? 'reading' : 'unread');
      invoke('library_update_comics', {
        comic_ids: [id],
        patch: {
          current_page: page,
          page_count: total,
          saved_zoom: hist.savedZoom || 1,
          read_status: readStatus,
        },
      }).catch(() => {});
    }, 600);
  }

  // Hook PanelReader.renderLibrary so reading progress syncs back to SQLite
  if (window.PanelReader && typeof window.PanelReader.renderLibrary === 'function') {
    const prevRenderLib = window.PanelReader.renderLibrary;
    window.PanelReader.renderLibrary = function desktopSyncedRenderLibrary() {
      prevRenderLib();
      syncReaderProgressToSqlite();
    };
  }

  async function refreshAll() {
    await loadSidebarData();
    await reloadComics();
  }

  // Wire Desktop Storage / Cache stats in Settings > Library & Storage
  async function syncDesktopCacheSettings() {
    const storagePane = document.getElementById('settings-pane-storage');
    if (!storagePane) return;
    let card = document.getElementById('desktop-cache-card');
    if (!card) {
      card = document.createElement('section');
      card.id = 'desktop-cache-card';
      card.className = 'settings-card settings-card-wide';
      card.innerHTML = `
        <div class="settings-card-head">
          <h3>Desktop Cover Cache</h3>
          <p class="a11y-desc">Thumbnails extracted in the background for fast library browsing.</p>
        </div>
        <div class="a11y-row">
          <div>
            <div class="a11y-label">Cover Thumbnail Cache</div>
            <div id="desktop-cover-cache-stats" class="a11y-desc">Loading...</div>
          </div>
          <button id="btn-dl-clear-cover-cache" type="button" class="panel-btn panel-btn--secondary">Clear Cover Cache</button>
        </div>
      `;
      storagePane.appendChild(card);
      document.getElementById('btn-dl-clear-cover-cache')?.addEventListener('click', async () => {
        await invoke('library_clear_cover_cache').catch(() => {});
        await syncDesktopCacheSettings();
        toast('Cover cache cleared');
      });
    }
    const stats = await invoke('library_get_cache_stats').catch(() => ({ cover_count: 0, total_bytes: 0 }));
    const label = document.getElementById('desktop-cover-cache-stats');
    if (label) {
      label.textContent = `${stats.cover_count || 0} cached covers · ${formatBytes(stats.total_bytes || 0)}`;
    }
  }

  // Listen to background scan & watcher events
  if (listen) {
    listen('panel://scan-progress', (ev) => {
      const p = ev?.payload;
      if (!p) return;
      const banner = document.getElementById('desktop-scan-banner');
      const titleEl = document.getElementById('desktop-scan-title');
      const fileEl = document.getElementById('desktop-scan-file');
      const barEl = document.getElementById('desktop-scan-bar');
      if (!banner) return;
      if (p.done) {
        banner.classList.add('hidden');
        return;
      }
      banner.classList.remove('hidden');
      const total = Math.max(1, Number(p.total) || 1);
      const scanned = Math.min(total, Number(p.scanned) || 0);
      if (titleEl) titleEl.textContent = `Scanning (${scanned} / ${p.total || '?'})`;
      if (fileEl) fileEl.textContent = p.current_file || '';
      if (barEl) barEl.style.width = `${Math.round((scanned / total) * 100)}%`;
    }).catch(() => {});

    listen('panel://library-updated', () => {
      clearTimeout(refreshTimer);
      refreshTimer = setTimeout(() => {
        refreshAll();
      }, 250);
    }).catch(() => {});
  }

  let progressRefreshTimer = null;
  window.addEventListener('panel-reader-progress-updated', () => {
    clearTimeout(progressRefreshTimer);
    progressRefreshTimer = setTimeout(() => {
      reloadComics();
    }, 150);
  });

  // Initialize
  buildShell();
  invoke('get_asset_origin')
    .then((origin) => { if (origin) state.assetOrigin = origin; })
    .catch(() => {})
    .finally(() => {
      refreshAll();
      syncDesktopCacheSettings();
    });

  const api = {
    rescanAll,
    findDuplicates: () => openDuplicatesDialog('hash'),
    addFolder: addDesktopFolder,
    refresh: refreshAll,
    syncDesktopCacheSettings,
  };
  window.PanelDesktopLibrary = api;
  window.PanelDesktop = Object.assign(window.PanelDesktop || {}, api);
  return api;
}
