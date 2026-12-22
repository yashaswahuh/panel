export const SYNC_VERSION = 2;

function normalizeStringArray(arr) {
  if (!Array.isArray(arr)) return [];
  return Array.from(new Set(arr.map((v) => String(v || '').trim()).filter(Boolean)));
}

function normalizeCustomSources(arr) {
  if (!Array.isArray(arr)) return [];
  return arr
    .filter((s) => s && typeof s === 'object' && !s.builtIn)
    .map((s, idx) => {
      const name = String(s.name || '').trim();
      const urlTemplate = String(s.urlTemplate || '').trim();
      if (!name || !/^https?:\/\//i.test(urlTemplate)) return null;
      return {
        id: String(s.id || `custom_${Date.now()}_${idx}`),
        name,
        urlTemplate,
        isDirectDownload: !!s.isDirectDownload,
        enabled: s.enabled !== false,
        builtIn: false,
      };
    })
    .filter(Boolean);
}

function normalizeCustomLists(arr) {
  if (!Array.isArray(arr)) return [];
  return arr
    .filter((l) => l && typeof l === 'object' && String(l.name || '').trim())
    .map((l, idx) => ({
      id: String(l.id || `list_${Date.now()}_${idx}`),
      name: String(l.name).trim(),
      note: String(l.note || l.description || '').trim(),
      items: Array.isArray(l.items)
        ? l.items
            .filter((it) => it && typeof it === 'object' && (it.refId || it.comic_id || it.id))
            .map((it) => ({
              type: it.type === 'milestone' ? 'milestone' : 'comic',
              refId: String(it.refId || it.comic_id || it.id),
              title: String(it.title || it.refId || it.comic_id || it.id),
            }))
        : [],
      createdAt: Number.isFinite(Number(l.createdAt)) ? Number(l.createdAt) : Date.now(),
    }));
}

function normalizeComicProgressEntry(item) {
  if (!item || typeof item !== 'object') return null;
  const key = String(item.key || item.id || item.filename || '').trim();
  const title = String(item.title || item.filename || key).trim();
  if (!key && !title) return null;
  const currentPage = Math.max(0, parseInt(item.currentPage ?? item.current_page, 10) || 0);
  const totalPages = Math.max(0, parseInt(item.totalPages ?? item.page_count, 10) || 0);
  const savedZoomRaw = Number(item.savedZoom ?? item.saved_zoom ?? 1);
  const savedZoom = Number.isFinite(savedZoomRaw) && savedZoomRaw > 0 ? savedZoomRaw : 1;
  return {
    key: key || title,
    id: item.id != null ? String(item.id) : (key || title),
    filename: item.filename ? String(item.filename) : (item.originalFileName ? String(item.originalFileName) : null),
    title: title || key,
    series: item.series ? String(item.series) : null,
    issue_num: item.issue_num != null ? String(item.issue_num) : (item.issueNum != null ? String(item.issueNum) : null),
    format: String(item.format || 'CBZ').toUpperCase(),
    currentPage,
    totalPages,
    savedZoom,
    readStatus: item.readStatus || item.read_status || (totalPages > 0 && currentPage >= totalPages - 1 ? 'read' : (currentPage > 0 ? 'reading' : 'unread')),
    isFavorite: !!(item.isFavorite ?? item.is_favorite),
    tags: normalizeStringArray(item.tags),
    bookmarks: Array.isArray(item.bookmarks ?? item.bookmarkedPages)
      ? Array.from(new Set((item.bookmarks ?? item.bookmarkedPages).map((n) => parseInt(n, 10)).filter((n) => Number.isInteger(n) && n >= 0)))
      : [],
    lastOpenedAt: Number.isFinite(Number(item.lastOpenedAt ?? item.last_opened_at))
      ? Number(item.lastOpenedAt ?? item.last_opened_at)
      : 0,
  };
}

function normalizeComicProgressList(arr) {
  if (!Array.isArray(arr)) return [];
  return arr.map(normalizeComicProgressEntry).filter(Boolean);
}

function normalizeTagsMap(obj) {
  if (!obj || typeof obj !== 'object' || Array.isArray(obj)) return {};
  const out = {};
  for (const [k, v] of Object.entries(obj)) {
    const key = String(k || '').trim();
    if (!key) continue;
    const tags = normalizeStringArray(v);
    if (tags.length) out[key] = tags;
  }
  return out;
}

function normalizeShortcutsMap(obj) {
  if (!obj || typeof obj !== 'object' || Array.isArray(obj)) return {};
  const out = {};
  for (const [k, v] of Object.entries(obj)) {
    const key = String(k || '').trim();
    const val = String(v || '').trim();
    if (key && val) out[key] = val;
  }
  return out;
}

function isStoreLike(input) {
  return input && typeof input === 'object' && typeof input.getReadIds === 'function';
}

export function buildSyncPayload(source) {
  const fromStore = isStoreLike(source);
  const storeSettings = fromStore
    ? {
        ...source.getTheme(),
        a11y: source.getA11y(),
        viewMode: source.getViewMode(),
        selectedGuide: source.getSelectedGuide(),
        readerPrefs: source.getReaderPrefs(),
      }
    : null;

  const state = fromStore
    ? {
        readIds: source.getReadIds(),
        bookmarks: source.getBookmarks(),
        customSources: source.getSources(),
        customLists: source.getCustomLists(),
        readerHistory: source.getReaderHistory(),
        comicProgress: source.getReaderHistory(),
        favorites: typeof source.getFavorites === 'function' ? source.getFavorites() : [],
        tags: typeof source.getComicTags === 'function' ? source.getComicTags() : {},
        readingDates: source.getReadingDates(),
        profile: source.getProfile(),
        settings: storeSettings,
        preferences: storeSettings,
        shortcuts: typeof source.getReaderShortcuts === 'function' ? source.getReaderShortcuts() : {},
      }
    : (source || {});

  const resolvedSettings =
    (state.settings && typeof state.settings === 'object' ? state.settings : null) ||
    (state.preferences && typeof state.preferences === 'object' ? state.preferences : null);

  const comicProgressSource = Array.isArray(state.comicProgress)
    ? state.comicProgress
    : (Array.isArray(state.readerHistory) ? state.readerHistory : []);

  const payload = {
    version: SYNC_VERSION,
    exportedAt: state.exportedAt || new Date().toISOString(),
    app: 'panel',
    readIds: normalizeStringArray(state.readIds).sort(),
    bookmarks: normalizeStringArray(state.bookmarks).sort(),
    customSources: normalizeCustomSources(state.customSources),
    customLists: normalizeCustomLists(state.customLists),
    comicProgress: normalizeComicProgressList(comicProgressSource),
    readerHistory: Array.isArray(state.readerHistory) ? state.readerHistory : [],
    favorites: normalizeStringArray(state.favorites).sort(),
    tags: normalizeTagsMap(state.tags),
    readingDates: normalizeStringArray(state.readingDates).filter((d) => /^\d{4}-\d{2}-\d{2}$/.test(d)).sort(),
  };

  if (state.profile && typeof state.profile === 'object') {
    payload.profile = state.profile;
  }
  if (resolvedSettings) {
    payload.settings = resolvedSettings;
    payload.preferences = resolvedSettings;
  }
  if (state.shortcuts && typeof state.shortcuts === 'object' && !Array.isArray(state.shortcuts)) {
    const cleanShortcuts = normalizeShortcutsMap(state.shortcuts);
    if (Object.keys(cleanShortcuts).length) {
      payload.shortcuts = cleanShortcuts;
    }
  }
  if (Array.isArray(state.seriesPrefs)) {
    payload.seriesPrefs = state.seriesPrefs;
  }

  return payload;
}

export function exportSyncPayload(source, { pretty = true } = {}) {
  const payload = buildSyncPayload(source);
  return JSON.stringify(payload, null, pretty ? 2 : 0);
}

const V2_KNOWN_KEYS = [
  'readIds', 'bookmarks', 'customSources', 'customLists',
  'comicProgress', 'readerHistory', 'favorites', 'tags',
  'readingDates', 'profile', 'settings', 'preferences',
  'shortcuts', 'seriesPrefs',
];

export function parseSyncPayload(raw) {
  let parsed = raw;
  if (typeof raw === 'string') {
    const trimmed = raw.trim();
    if (!trimmed) {
      return { ok: false, version: null, data: null, error: 'Empty sync payload.' };
    }
    try {
      parsed = JSON.parse(trimmed);
    } catch {
      return { ok: false, version: null, data: null, error: 'Invalid JSON format.' };
    }
  }

  // Legacy v1 bare array of read milestone IDs: ["m1", "m2"]
  if (Array.isArray(parsed)) {
    return {
      ok: true,
      version: 1,
      data: {
        readIds: normalizeStringArray(parsed),
        bookmarks: null,
        customSources: null,
        customLists: null,
        comicProgress: null,
        readerHistory: null,
        favorites: null,
        tags: null,
        readingDates: null,
        profile: null,
        settings: null,
        preferences: null,
        shortcuts: null,
        seriesPrefs: null,
      },
      error: null,
    };
  }

  if (!parsed || typeof parsed !== 'object') {
    return { ok: false, version: null, data: null, error: 'Sync payload must be a JSON array or object.' };
  }

  const version = parsed.version == null ? 1 : Number(parsed.version);
  if (!Number.isInteger(version) || version < 1 || version > SYNC_VERSION) {
    return {
      ok: false,
      version: parsed.version ?? null,
      data: null,
      error: `Unsupported sync version: ${parsed.version}.`,
    };
  }

  if (version === 1 && !Array.isArray(parsed.readIds)) {
    return { ok: false, version, data: null, error: 'Missing required "readIds" array.' };
  }

  if (version === 2) {
    if (parsed.readIds !== undefined && !Array.isArray(parsed.readIds)) {
      return { ok: false, version, data: null, error: '"readIds" must be an array.' };
    }
    const hasKnownKey = V2_KNOWN_KEYS.some((k) => parsed[k] !== undefined);
    if (!hasKnownKey) {
      return { ok: false, version, data: null, error: 'Sync payload contains no recognized fields.' };
    }
  }

  const resolvedSettings =
    (parsed.settings && typeof parsed.settings === 'object' && !Array.isArray(parsed.settings) ? parsed.settings : null) ||
    (parsed.preferences && typeof parsed.preferences === 'object' && !Array.isArray(parsed.preferences) ? parsed.preferences : null);

  return {
    ok: true,
    version,
    data: {
      readIds: Array.isArray(parsed.readIds) ? normalizeStringArray(parsed.readIds) : null,
      bookmarks: Array.isArray(parsed.bookmarks) ? normalizeStringArray(parsed.bookmarks) : null,
      customSources: Array.isArray(parsed.customSources) ? normalizeCustomSources(parsed.customSources) : null,
      customLists: Array.isArray(parsed.customLists) ? normalizeCustomLists(parsed.customLists) : null,
      comicProgress: Array.isArray(parsed.comicProgress) ? normalizeComicProgressList(parsed.comicProgress) : null,
      readerHistory: Array.isArray(parsed.readerHistory) ? parsed.readerHistory : null,
      favorites: Array.isArray(parsed.favorites) ? normalizeStringArray(parsed.favorites) : null,
      tags: parsed.tags && typeof parsed.tags === 'object' && !Array.isArray(parsed.tags)
        ? normalizeTagsMap(parsed.tags)
        : null,
      readingDates: Array.isArray(parsed.readingDates)
        ? normalizeStringArray(parsed.readingDates).filter((d) => /^\d{4}-\d{2}-\d{2}$/.test(d))
        : null,
      profile: parsed.profile && typeof parsed.profile === 'object' ? parsed.profile : null,
      settings: resolvedSettings,
      preferences: resolvedSettings,
      shortcuts: parsed.shortcuts && typeof parsed.shortcuts === 'object' && !Array.isArray(parsed.shortcuts)
        ? normalizeShortcutsMap(parsed.shortcuts)
        : null,
      seriesPrefs: Array.isArray(parsed.seriesPrefs) ? parsed.seriesPrefs : null,
    },
    error: null,
  };
}

export function applySyncToStore(raw, store) {
  const result = parseSyncPayload(raw);
  if (!result.ok || !store) return result;

  const { data } = result;
  if (data.readIds !== null) store.setReadIds(data.readIds);
  if (data.bookmarks !== null) store.setBookmarks(data.bookmarks);
  if (data.customSources !== null) store.setSources(data.customSources);
  if (data.customLists !== null) store.setCustomLists(data.customLists);

  if (data.readerHistory !== null && typeof store.setReaderHistory === 'function') {
    store.setReaderHistory(data.readerHistory);
  } else if (data.comicProgress !== null && typeof store.upsertReaderHistory === 'function') {
    for (const cp of data.comicProgress) {
      store.upsertReaderHistory({
        id: cp.id || cp.key,
        title: cp.title,
        format: cp.format || 'CBZ',
        currentPage: cp.currentPage,
        totalPages: cp.totalPages,
        lastOpenedAt: cp.lastOpenedAt || Date.now(),
        originalFileName: cp.filename || null,
        savedZoom: cp.savedZoom || 1,
        bookmarkedPages: cp.bookmarks || [],
      });
    }
  }

  if (data.favorites !== null && typeof store.setFavorites === 'function') {
    store.setFavorites(data.favorites);
  }
  if (data.tags !== null && typeof store.setComicTags === 'function') {
    store.setComicTags(data.tags);
  }
  if (data.readingDates !== null && typeof store.recordReadingDate === 'function') {
    for (const d of data.readingDates) store.recordReadingDate(d);
  }
  if (data.profile !== null && typeof store.setProfile === 'function') {
    store.setProfile(data.profile);
  }

  const s = data.settings || data.preferences;
  if (s !== null) {
    if (typeof store.setTheme === 'function') {
      store.setTheme({ themeMode: s.themeMode, amoled: s.amoled, accent: s.accent });
    }
    if (s.a11y && typeof store.setA11y === 'function') store.setA11y(s.a11y);
    if (s.viewMode && typeof store.setViewMode === 'function') store.setViewMode(s.viewMode);
    if (s.selectedGuide && typeof store.setSelectedGuide === 'function') store.setSelectedGuide(s.selectedGuide);
    if (s.readerPrefs && typeof store.setReaderPrefs === 'function') store.setReaderPrefs(s.readerPrefs);
  }

  if (data.shortcuts !== null && typeof store.setReaderShortcuts === 'function') {
    store.setReaderShortcuts(data.shortcuts);
  }

  return result;
}

const api = {
  SYNC_VERSION,
  buildSyncPayload,
  exportSyncPayload,
  parseSyncPayload,
  applySyncToStore,
};

if (typeof globalThis !== 'undefined') {
  globalThis.PanelCore = Object.assign(globalThis.PanelCore || {}, api, { sync: api });
}
