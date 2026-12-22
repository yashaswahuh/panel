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
      note: String(l.note || '').trim(),
      items: Array.isArray(l.items)
        ? l.items
            .filter((it) => it && typeof it === 'object' && it.refId)
            .map((it) => ({
              type: it.type === 'milestone' ? 'milestone' : 'comic',
              refId: String(it.refId),
              title: String(it.title || it.refId),
            }))
        : [],
      createdAt: Number.isFinite(Number(l.createdAt)) ? Number(l.createdAt) : Date.now(),
    }));
}

function isStoreLike(input) {
  return input && typeof input === 'object' && typeof input.getReadIds === 'function';
}

export function buildSyncPayload(source) {
  const fromStore = isStoreLike(source);
  const state = fromStore
    ? {
        readIds: source.getReadIds(),
        bookmarks: source.getBookmarks(),
        customSources: source.getSources(),
        customLists: source.getCustomLists(),
        readerHistory: source.getReaderHistory(),
        readingDates: source.getReadingDates(),
        profile: source.getProfile(),
        preferences: {
          ...source.getTheme(),
          a11y: source.getA11y(),
          viewMode: source.getViewMode(),
          selectedGuide: source.getSelectedGuide(),
          readerPrefs: source.getReaderPrefs(),
        },
      }
    : (source || {});

  const payload = {
    version: SYNC_VERSION,
    exportedAt: state.exportedAt || new Date().toISOString(),
    app: 'panel',
    readIds: normalizeStringArray(state.readIds).sort(),
    bookmarks: normalizeStringArray(state.bookmarks).sort(),
    customSources: normalizeCustomSources(state.customSources),
    customLists: normalizeCustomLists(state.customLists),
    readerHistory: Array.isArray(state.readerHistory) ? state.readerHistory : [],
    readingDates: normalizeStringArray(state.readingDates).filter((d) => /^\d{4}-\d{2}-\d{2}$/.test(d)).sort(),
  };

  if (state.profile && typeof state.profile === 'object') {
    payload.profile = state.profile;
  }
  if (state.preferences && typeof state.preferences === 'object') {
    payload.preferences = state.preferences;
  }

  return payload;
}

export function exportSyncPayload(source, { pretty = true } = {}) {
  const payload = buildSyncPayload(source);
  return JSON.stringify(payload, null, pretty ? 2 : 0);
}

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
        readerHistory: null,
        readingDates: null,
        profile: null,
        preferences: null,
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

  if (!Array.isArray(parsed.readIds)) {
    return { ok: false, version, data: null, error: 'Missing required "readIds" array.' };
  }

  return {
    ok: true,
    version,
    data: {
      readIds: normalizeStringArray(parsed.readIds),
      bookmarks: Array.isArray(parsed.bookmarks) ? normalizeStringArray(parsed.bookmarks) : null,
      customSources: Array.isArray(parsed.customSources) ? normalizeCustomSources(parsed.customSources) : null,
      customLists: Array.isArray(parsed.customLists) ? normalizeCustomLists(parsed.customLists) : null,
      readerHistory: Array.isArray(parsed.readerHistory) ? parsed.readerHistory : null,
      readingDates: Array.isArray(parsed.readingDates)
        ? normalizeStringArray(parsed.readingDates).filter((d) => /^\d{4}-\d{2}-\d{2}$/.test(d))
        : null,
      profile: parsed.profile && typeof parsed.profile === 'object' ? parsed.profile : null,
      preferences: parsed.preferences && typeof parsed.preferences === 'object' ? parsed.preferences : null,
    },
    error: null,
  };
}

export function applySyncToStore(raw, store) {
  const result = parseSyncPayload(raw);
  if (!result.ok || !store) return result;

  const { data } = result;
  store.setReadIds(data.readIds);
  if (data.bookmarks !== null) store.setBookmarks(data.bookmarks);
  if (data.customSources !== null) store.setSources(data.customSources);
  if (data.customLists !== null) store.setCustomLists(data.customLists);
  if (data.readerHistory !== null && typeof store.setReaderHistory === 'function') {
    store.setReaderHistory(data.readerHistory);
  }
  if (data.readingDates !== null && typeof store.recordReadingDate === 'function') {
    for (const d of data.readingDates) store.recordReadingDate(d);
  }
  if (data.profile !== null && typeof store.setProfile === 'function') {
    store.setProfile(data.profile);
  }
  if (data.preferences !== null) {
    const p = data.preferences;
    if (typeof store.setTheme === 'function') {
      store.setTheme({ themeMode: p.themeMode, amoled: p.amoled, accent: p.accent });
    }
    if (p.a11y && typeof store.setA11y === 'function') store.setA11y(p.a11y);
    if (p.viewMode && typeof store.setViewMode === 'function') store.setViewMode(p.viewMode);
    if (p.selectedGuide && typeof store.setSelectedGuide === 'function') store.setSelectedGuide(p.selectedGuide);
    if (p.readerPrefs && typeof store.setReaderPrefs === 'function') store.setReaderPrefs(p.readerPrefs);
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
