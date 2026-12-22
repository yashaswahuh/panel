export const STORAGE_KEYS = Object.freeze({
  readIds: 'marvel_roadmap_read_v1',
  bookmarks: 'marvel_roadmap_bookmarks_v1',
  theme: 'marvel_roadmap_theme_v1',
  themeMode: 'panel_theme_mode_v1',
  amoled: 'panel_amoled_v1',
  accent: 'marvel_roadmap_accent_v1',
  a11y: 'marvel_roadmap_a11y_v1',
  viewMode: 'marvel_roadmap_view_v1',
  sources: 'marvel_roadmap_sources_v1',
  dbSources: 'marvel_roadmap_db_sources_v1',
  profile: 'panel_user_profile_v1',
  recentSearches: 'panel_recent_searches_v1',
  suggestedQueries: 'panel_suggested_queries_v1',
  suggestedQueriesTs: 'panel_suggested_queries_ts_v1',
  selectedGuide: 'panel_selected_guide_v1',
  readerHistory: 'panel_reader_history_v1',
  customLists: 'panel_custom_lists_v1',
  readingDates: 'reading_activity_dates_v1',
  readerPrefs: 'panel_reader_prefs_v1',
  readerShortcuts: 'panel_reader_shortcuts_v1',
  comicFavorites: 'panel_comic_favorites_v1',
  comicTags: 'panel_comic_tags_v1',
  libraryFolders: 'panel_library_folders_v1',
});

export const DEFAULT_PROFILE = Object.freeze({
  displayName: 'Reader',
  avatarPresetId: 'spidey',
  customAvatarData: null,
  favoritePublishers: ['marvel', 'dc', 'dark_horse', 'image'],
  onboardingCompleted: false,
});

export const DEFAULT_A11Y = Object.freeze({
  fontScale: 'md',
  highContrast: false,
  dyslexia: false,
  reduceMotion: false,
});

export const DEFAULT_READER_PREFS = Object.freeze({
  mode: 'ltr',
  fit: 'fit-width',
  bg: 'black',
  dim: 0,
  tapZonesEnabled: true,
});

export function createMemoryStorage(initial = {}) {
  const map = new Map(Object.entries(initial).map(([k, v]) => [k, String(v)]));
  return {
    getItem(key) {
      return map.has(key) ? map.get(key) : null;
    },
    setItem(key, value) {
      map.set(String(key), String(value));
    },
    removeItem(key) {
      map.delete(String(key));
    },
    clear() {
      map.clear();
    },
    keys() {
      return Array.from(map.keys());
    },
  };
}

function resolveDefaultStorage() {
  try {
    if (typeof globalThis !== 'undefined' && globalThis.localStorage) {
      return globalThis.localStorage;
    }
  } catch {
    // Sandboxed environments may throw on localStorage access.
  }
  return createMemoryStorage();
}

function safeReadJson(storage, key, fallback) {
  try {
    const raw = storage.getItem(key);
    if (raw == null || raw === '') return fallback;
    return JSON.parse(raw);
  } catch {
    return fallback;
  }
}

function safeWriteJson(storage, key, value) {
  try {
    storage.setItem(key, JSON.stringify(value));
    return true;
  } catch {
    return false;
  }
}

function sanitizeCustomSource(s, index = 0) {
  if (!s || typeof s !== 'object') return null;
  if (s.builtIn) return null; // Hard constraint: no hardcoded built-in download sources.
  const name = String(s.name || '').trim();
  const urlTemplate = String(s.urlTemplate || '').trim();
  if (!name || !/^https?:\/\//i.test(urlTemplate)) return null;
  return {
    id: String(s.id || `custom_${Date.now()}_${index}`),
    name,
    urlTemplate,
    isDirectDownload: !!s.isDirectDownload,
    enabled: s.enabled !== false,
    builtIn: false,
  };
}

function sanitizeCustomList(l, index = 0) {
  if (!l || typeof l !== 'object') return null;
  const name = String(l.name || '').trim();
  if (!name) return null;
  const items = Array.isArray(l.items)
    ? l.items
        .filter((it) => it && typeof it === 'object' && it.refId)
        .map((it) => ({
          type: it.type === 'milestone' ? 'milestone' : 'comic',
          refId: String(it.refId),
          title: String(it.title || it.refId),
        }))
    : [];
  return {
    id: String(l.id || `list_${Date.now()}_${index}`),
    name,
    note: String(l.note || '').trim(),
    items,
    createdAt: Number.isFinite(Number(l.createdAt)) ? Number(l.createdAt) : Date.now(),
  };
}

function sanitizeHistoryEntry(h) {
  if (!h || typeof h !== 'object') return null;
  const id = String(h.id || '').trim();
  const title = String(h.title || '').trim();
  if (!id || !title) return null;
  return {
    id,
    title,
    format: String(h.format || 'CBZ').toUpperCase(),
    currentPage: Math.max(0, parseInt(h.currentPage, 10) || 0),
    totalPages: Math.max(0, parseInt(h.totalPages, 10) || 0),
    lastOpenedAt: Number.isFinite(Number(h.lastOpenedAt)) ? Number(h.lastOpenedAt) : Date.now(),
    fromFolder: !!h.fromFolder,
    originalFileName: h.originalFileName ? String(h.originalFileName) : null,
    coverUrl: h.coverUrl ? String(h.coverUrl) : null,
    matchedMilestoneId: h.matchedMilestoneId ? String(h.matchedMilestoneId) : null,
    savedZoom: Number.isFinite(Number(h.savedZoom)) ? Number(h.savedZoom) : 1,
    bookmarkedPages: Array.isArray(h.bookmarkedPages)
      ? Array.from(new Set(h.bookmarkedPages.map((n) => parseInt(n, 10)).filter((n) => Number.isInteger(n) && n >= 0)))
      : [],
  };
}

export function computeReadingStreak(dates, todayIso = new Date().toISOString().slice(0, 10)) {
  const valid = new Set(
    (Array.isArray(dates) ? dates : Array.from(dates || []))
      .map((d) => String(d || '').trim())
      .filter((d) => /^\d{4}-\d{2}-\d{2}$/.test(d))
  );
  if (!valid.size) return 0;

  const shiftDay = (iso, deltaDays) => {
    const dt = new Date(`${iso}T00:00:00Z`);
    dt.setUTCDate(dt.getUTCDate() + deltaDays);
    return dt.toISOString().slice(0, 10);
  };

  let cursor = valid.has(todayIso) ? todayIso : (valid.has(shiftDay(todayIso, -1)) ? shiftDay(todayIso, -1) : null);
  if (!cursor) return 0;

  let streak = 0;
  while (valid.has(cursor)) {
    streak += 1;
    cursor = shiftDay(cursor, -1);
  }
  return streak;
}

export function createProgressStore(storage = resolveDefaultStorage()) {
  return {
    keys: STORAGE_KEYS,

    getReadIds() {
      const arr = safeReadJson(storage, STORAGE_KEYS.readIds, []);
      return Array.isArray(arr) ? Array.from(new Set(arr.map(String).filter(Boolean))) : [];
    },

    setReadIds(ids) {
      const normalized = Array.from(new Set((Array.isArray(ids) ? ids : Array.from(ids || [])).map(String).filter(Boolean)));
      safeWriteJson(storage, STORAGE_KEYS.readIds, normalized);
      return normalized;
    },

    toggleReadId(id) {
      const strId = String(id || '').trim();
      if (!strId) return false;
      const set = new Set(this.getReadIds());
      const next = !set.has(strId);
      if (next) set.add(strId);
      else set.delete(strId);
      this.setReadIds(Array.from(set));
      return next;
    },

    getBookmarks() {
      const arr = safeReadJson(storage, STORAGE_KEYS.bookmarks, []);
      return Array.isArray(arr) ? Array.from(new Set(arr.map(String).filter(Boolean))) : [];
    },

    setBookmarks(ids) {
      const normalized = Array.from(new Set((Array.isArray(ids) ? ids : Array.from(ids || [])).map(String).filter(Boolean)));
      safeWriteJson(storage, STORAGE_KEYS.bookmarks, normalized);
      return normalized;
    },

    toggleBookmark(id) {
      const strId = String(id || '').trim();
      if (!strId) return false;
      const set = new Set(this.getBookmarks());
      const next = !set.has(strId);
      if (next) set.add(strId);
      else set.delete(strId);
      this.setBookmarks(Array.from(set));
      return next;
    },

    getReaderHistory() {
      const arr = safeReadJson(storage, STORAGE_KEYS.readerHistory, []);
      if (!Array.isArray(arr)) return [];
      return arr.map(sanitizeHistoryEntry).filter(Boolean);
    },

    setReaderHistory(list) {
      const normalized = (Array.isArray(list) ? list : [])
        .map(sanitizeHistoryEntry)
        .filter(Boolean)
        .slice(0, 100);
      safeWriteJson(storage, STORAGE_KEYS.readerHistory, normalized);
      return normalized;
    },

    upsertReaderHistory(entry) {
      const clean = sanitizeHistoryEntry(entry);
      if (!clean) return this.getReaderHistory();
      const rest = this.getReaderHistory().filter((h) => h.id !== clean.id);
      return this.setReaderHistory([clean, ...rest]);
    },

    getCustomLists() {
      const arr = safeReadJson(storage, STORAGE_KEYS.customLists, []);
      if (!Array.isArray(arr)) return [];
      return arr.map(sanitizeCustomList).filter(Boolean);
    },

    setCustomLists(lists) {
      const normalized = (Array.isArray(lists) ? lists : [])
        .map(sanitizeCustomList)
        .filter(Boolean);
      safeWriteJson(storage, STORAGE_KEYS.customLists, normalized);
      return normalized;
    },

    getSources() {
      const arr = safeReadJson(storage, STORAGE_KEYS.sources, []);
      if (!Array.isArray(arr)) return [];
      return arr.map(sanitizeCustomSource).filter(Boolean);
    },

    setSources(sources) {
      const normalized = (Array.isArray(sources) ? sources : [])
        .map(sanitizeCustomSource)
        .filter(Boolean);
      safeWriteJson(storage, STORAGE_KEYS.sources, normalized);
      return normalized;
    },

    getDbSources() {
      const arr = safeReadJson(storage, STORAGE_KEYS.dbSources, []);
      return Array.isArray(arr) ? arr : [];
    },

    setDbSources(list) {
      const normalized = (Array.isArray(list) ? list : [])
        .filter((s) => s && s.id)
        .map((s) => ({ id: String(s.id), enabled: s.enabled !== false }));
      safeWriteJson(storage, STORAGE_KEYS.dbSources, normalized);
      return normalized;
    },

    getProfile() {
      const raw = safeReadJson(storage, STORAGE_KEYS.profile, null);
      if (!raw || typeof raw !== 'object') {
        return { ...DEFAULT_PROFILE, favoritePublishers: [...DEFAULT_PROFILE.favoritePublishers] };
      }
      return {
        ...DEFAULT_PROFILE,
        ...raw,
        displayName: String(raw.displayName || 'Reader').trim() || 'Reader',
        favoritePublishers: Array.isArray(raw.favoritePublishers) && raw.favoritePublishers.length
          ? raw.favoritePublishers.map(String)
          : [...DEFAULT_PROFILE.favoritePublishers],
      };
    },

    setProfile(profile) {
      const merged = {
        ...DEFAULT_PROFILE,
        ...(profile || {}),
        displayName: String(profile?.displayName || 'Reader').trim() || 'Reader',
      };
      safeWriteJson(storage, STORAGE_KEYS.profile, merged);
      return merged;
    },

    getA11y() {
      const raw = safeReadJson(storage, STORAGE_KEYS.a11y, {});
      return { ...DEFAULT_A11Y, ...(raw && typeof raw === 'object' ? raw : {}) };
    },

    setA11y(a11y) {
      const merged = { ...DEFAULT_A11Y, ...(a11y || {}) };
      safeWriteJson(storage, STORAGE_KEYS.a11y, merged);
      return merged;
    },

    getTheme() {
      let themeMode = 'dark';
      let amoled = false;
      let accent = 'crimson';
      try {
        themeMode = storage.getItem(STORAGE_KEYS.themeMode) || storage.getItem(STORAGE_KEYS.theme) || 'dark';
        amoled = storage.getItem(STORAGE_KEYS.amoled) === 'true';
        const savedAccent = storage.getItem(STORAGE_KEYS.accent);
        if (['crimson', 'gold', 'cosmic', 'emerald', 'violet'].includes(savedAccent)) {
          accent = savedAccent;
        }
      } catch {
        // Ignore storage read errors.
      }
      return { themeMode, amoled, accent };
    },

    setTheme({ themeMode, amoled, accent } = {}) {
      const current = this.getTheme();
      const next = {
        themeMode: themeMode ?? current.themeMode,
        amoled: typeof amoled === 'boolean' ? amoled : current.amoled,
        accent: accent ?? current.accent,
      };
      try {
        storage.setItem(STORAGE_KEYS.themeMode, next.themeMode);
        if (next.themeMode === 'light' || next.themeMode === 'dark') {
          storage.setItem(STORAGE_KEYS.theme, next.themeMode);
        }
        storage.setItem(STORAGE_KEYS.amoled, String(!!next.amoled));
        storage.setItem(STORAGE_KEYS.accent, next.accent);
      } catch {
        // Ignore storage write errors.
      }
      return next;
    },

    getViewMode() {
      try {
        const val = storage.getItem(STORAGE_KEYS.viewMode);
        return val === 'shelf' ? 'shelf' : 'timeline';
      } catch {
        return 'timeline';
      }
    },

    setViewMode(mode) {
      const normalized = mode === 'shelf' ? 'shelf' : 'timeline';
      try {
        storage.setItem(STORAGE_KEYS.viewMode, normalized);
      } catch {}
      return normalized;
    },

    getSelectedGuide() {
      try {
        return storage.getItem(STORAGE_KEYS.selectedGuide) || null;
      } catch {
        return null;
      }
    },

    setSelectedGuide(guideId) {
      try {
        if (guideId) storage.setItem(STORAGE_KEYS.selectedGuide, String(guideId));
      } catch {}
      return guideId || null;
    },

    getRecentSearches() {
      const arr = safeReadJson(storage, STORAGE_KEYS.recentSearches, []);
      return Array.isArray(arr) ? arr.map(String).filter(Boolean) : [];
    },

    addRecentSearch(query) {
      const clean = String(query || '').trim();
      if (!clean) return this.getRecentSearches();
      const next = [clean, ...this.getRecentSearches().filter((q) => q.toLowerCase() !== clean.toLowerCase())].slice(0, 8);
      safeWriteJson(storage, STORAGE_KEYS.recentSearches, next);
      return next;
    },

    clearRecentSearches() {
      try {
        storage.removeItem(STORAGE_KEYS.recentSearches);
      } catch {}
      return [];
    },

    getReadingDates() {
      const arr = safeReadJson(storage, STORAGE_KEYS.readingDates, []);
      return Array.isArray(arr) ? Array.from(new Set(arr.map(String).filter((d) => /^\d{4}-\d{2}-\d{2}$/.test(d)))).sort() : [];
    },

    recordReadingDate(isoDate = new Date().toISOString().slice(0, 10)) {
      if (!/^\d{4}-\d{2}-\d{2}$/.test(isoDate)) return this.getReadingDates();
      const next = Array.from(new Set([...this.getReadingDates(), isoDate])).sort().slice(-400);
      safeWriteJson(storage, STORAGE_KEYS.readingDates, next);
      return next;
    },

    getReadingStreak(todayIso) {
      return computeReadingStreak(this.getReadingDates(), todayIso);
    },

    getReaderPrefs() {
      const raw = safeReadJson(storage, STORAGE_KEYS.readerPrefs, {});
      return { ...DEFAULT_READER_PREFS, ...(raw && typeof raw === 'object' ? raw : {}) };
    },

    setReaderPrefs(prefs) {
      const merged = { ...DEFAULT_READER_PREFS, ...(prefs || {}) };
      safeWriteJson(storage, STORAGE_KEYS.readerPrefs, merged);
      return merged;
    },

    getReaderShortcuts() {
      const raw = safeReadJson(storage, STORAGE_KEYS.readerShortcuts, {});
      return raw && typeof raw === 'object' && !Array.isArray(raw) ? raw : {};
    },

    setReaderShortcuts(shortcuts) {
      const clean = shortcuts && typeof shortcuts === 'object' && !Array.isArray(shortcuts) ? shortcuts : {};
      safeWriteJson(storage, STORAGE_KEYS.readerShortcuts, clean);
      return clean;
    },

    getFavorites() {
      const arr = safeReadJson(storage, STORAGE_KEYS.comicFavorites, []);
      return Array.isArray(arr) ? Array.from(new Set(arr.map(String).filter(Boolean))) : [];
    },

    setFavorites(favs) {
      const normalized = Array.from(new Set((Array.isArray(favs) ? favs : []).map(String).filter(Boolean)));
      safeWriteJson(storage, STORAGE_KEYS.comicFavorites, normalized);
      return normalized;
    },

    getComicTags() {
      const raw = safeReadJson(storage, STORAGE_KEYS.comicTags, {});
      return raw && typeof raw === 'object' && !Array.isArray(raw) ? raw : {};
    },

    setComicTags(tagsMap) {
      const clean = tagsMap && typeof tagsMap === 'object' && !Array.isArray(tagsMap) ? tagsMap : {};
      safeWriteJson(storage, STORAGE_KEYS.comicTags, clean);
      return clean;
    },

    getLibraryFolders() {
      const arr = safeReadJson(storage, STORAGE_KEYS.libraryFolders, []);
      return Array.isArray(arr) ? arr.filter((f) => f && f.name) : [];
    },

    setLibraryFolders(folders) {
      const normalized = (Array.isArray(folders) ? folders : []).filter((f) => f && f.name);
      safeWriteJson(storage, STORAGE_KEYS.libraryFolders, normalized);
      return normalized;
    },

    resetProgress() {
      this.setReadIds([]);
      this.setBookmarks([]);
    },
  };
}

const api = {
  STORAGE_KEYS,
  DEFAULT_PROFILE,
  DEFAULT_A11Y,
  DEFAULT_READER_PREFS,
  createMemoryStorage,
  computeReadingStreak,
  createProgressStore,
};

if (typeof globalThis !== 'undefined') {
  globalThis.PanelCore = Object.assign(globalThis.PanelCore || {}, api, { progress: api });
}
