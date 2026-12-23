import * as PanelCore from './core/index.js';

const {
  PanelCoverCard,
  PanelSectionHeader,
  PanelChip,
  PanelButton,
  PanelEmptyState,
  PanelErrorState,
  PanelSkeleton,
  PanelToast,
  escapeHtml,
  createProgressStore,
  STORAGE_KEYS,
  buildSyncPayload,
  exportSyncPayload,
  applySyncToStore,
  normalizeSearchText,
  getThemePalette,
} = PanelCore;

if (typeof globalThis !== 'undefined') {
  globalThis.PanelCore = Object.assign(globalThis.PanelCore || {}, PanelCore);
}

const MARVEL_CATALOG = window.MARVEL_CATALOG || {};
const READING_GUIDES = (MARVEL_CATALOG.guides && MARVEL_CATALOG.guides.length)
  ? MARVEL_CATALOG.guides
  : [{
      id: 'marvel_616',
      publisherId: 'marvel',
      title: 'Marvel: Earth-616',
      shortTitle: 'Marvel 616',
      subtitle: '~30,000 Earth-616 issues distilled into essential stops with starter tracks and skip notes.',
      eras: MARVEL_CATALOG.eras || [],
      roadmap: MARVEL_CATALOG.roadmap || [],
      tracks: MARVEL_CATALOG.tracks || [],
      searchMeta: MARVEL_CATALOG.searchMeta || {},
    }];

let ERAS = READING_GUIDES[0].eras || [];
let ROADMAP = READING_GUIDES[0].roadmap || [];
let TRACKS = READING_GUIDES[0].tracks || [];
let SEARCH_META = READING_GUIDES[0].searchMeta || {};

const store = createProgressStore();
const MONTHS = [
  'January', 'February', 'March', 'April', 'May', 'June',
  'July', 'August', 'September', 'October', 'November', 'December',
];

const COMIC_PUBLISHERS = (MARVEL_CATALOG.publishers || []).map((p) => ({
  id: p.id,
  name: p.name,
  shortName: p.shortName,
  tagline: p.tagline,
  accentHex: p.accentCss || `#${((p.accentHex || 0xFFE53935) & 0xFFFFFF).toString(16).padStart(6, '0')}`,
}));

const AVATAR_PRESETS = MARVEL_CATALOG.avatarPresets || [];
const FEATURED_COMIC_RUNS = MARVEL_CATALOG.featuredRuns || [];

function isDesktopApp() {
  return typeof window !== 'undefined' && !!window.__TAURI_INTERNALS__;
}

const DESKTOP_BUILT_IN_SOURCES = [
  {
    id: 'getcomics',
    name: 'GetComics',
    urlTemplate: 'https://getcomics.org/?s={query}',
    isDirectDownload: false,
    enabled: true,
    builtIn: true,
  },
  {
    id: 'comics_codes',
    name: 'Comics.codes',
    urlTemplate: 'https://comics.codes/?s={query}',
    isDirectDownload: false,
    enabled: true,
    builtIn: true,
  },
];

const BUILTIN_SOURCES_KEY = 'panel_desktop_builtin_sources_v1';

function loadBuiltInSources() {
  let saved = {};
  try {
    saved = JSON.parse(localStorage.getItem(BUILTIN_SOURCES_KEY) || '{}') || {};
  } catch {
    saved = {};
  }
  return DESKTOP_BUILT_IN_SOURCES.map((def) => ({
    ...def,
    enabled: Object.prototype.hasOwnProperty.call(saved, def.id) ? !!saved[def.id] : def.enabled,
  }));
}

const BUILT_IN_DB_SOURCES = [
  { id: 'marvel_db', name: 'Marvel Database', urlTemplate: 'https://marvel.fandom.com/wiki/Special:Search?query={query}', enabled: true, builtIn: true, publishers: ['marvel'] },
  { id: 'cmro', name: 'CMRO', urlTemplate: 'https://cmro.travis-starnes.com/search.php?search={query}', enabled: true, builtIn: true, publishers: ['marvel'] },
  { id: 'dc_db', name: 'DC Database', urlTemplate: 'https://dc.fandom.com/wiki/Special:Search?query={query}', enabled: true, builtIn: true, publishers: ['dc'] },
  { id: 'image_db', name: 'Image Comics Wiki', urlTemplate: 'https://imagecomics.fandom.com/wiki/Special:Search?query={query}', enabled: true, builtIn: true, publishers: ['image'] },
  { id: 'dark_horse_db', name: 'Dark Horse Wiki', urlTemplate: 'https://darkhorse.fandom.com/wiki/Special:Search?query={query}', enabled: true, builtIn: true, publishers: ['dark_horse'] },
  { id: 'idw_db', name: 'TMNT / IDW Wiki', urlTemplate: 'https://turtlepedia.fandom.com/wiki/Special:Search?query={query}', enabled: true, builtIn: true, publishers: ['idw'] },
  { id: 'locg', name: 'League of Comic Geeks', urlTemplate: 'https://leagueofcomicgeeks.com/search?keyword={query}', enabled: true, builtIn: true, publishers: [] },
  { id: 'gcd', name: 'Grand Comics Database', urlTemplate: 'https://www.comics.org/searchNew/?q={query}', enabled: true, builtIn: true, publishers: [] },
  { id: 'openlibrary', name: 'Open Library', urlTemplate: 'https://openlibrary.org/search?q={query}', enabled: true, builtIn: true, publishers: [] },
  { id: 'wikipedia', name: 'Wikipedia', urlTemplate: 'https://en.wikipedia.org/wiki/Special:Search?search={query}', enabled: true, builtIn: true, publishers: [] },
];

const SVG_CHECK = '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="20 6 9 17 4 12"/></svg>';
const SVG_CIRCLE = '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="12" cy="12" r="9"/></svg>';
const SVG_BOOKMARK = '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M19 21l-7-5-7 5V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2z"/></svg>';
const SVG_BOOKMARK_FILL = '<svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M19 21l-7-5-7 5V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2z"/></svg>';

let readIds = new Set(store.getReadIds());
let savedIds = new Set(store.getBookmarks());
let a11y = store.getA11y();
const savedTheme = store.getTheme();
let themeMode = savedTheme.themeMode || 'dark';
let amoledDark = !!savedTheme.amoled;
let accentTheme = savedTheme.accent || 'crimson';
let defaultViewMode = store.getViewMode();
let userProfile = store.getProfile();
let recentSearches = store.getRecentSearches();
let comicSources = [...loadBuiltInSources(), ...store.getSources()];

function loadDbSources() {
  const savedById = new Map(store.getDbSources().map((s) => [s.id, !!s.enabled]));
  return BUILT_IN_DB_SOURCES.map((def) => ({
    ...def,
    enabled: savedById.has(def.id) ? savedById.get(def.id) : def.enabled,
  }));
}
let dbSources = loadDbSources();

function saveSources() {
  store.setSources(comicSources.filter((s) => !s.builtIn));
  try {
    const builtInPrefs = {};
    comicSources.filter((s) => s.builtIn).forEach((s) => {
      builtInPrefs[s.id] = !!s.enabled;
    });
    localStorage.setItem(BUILTIN_SOURCES_KEY, JSON.stringify(builtInPrefs));
  } catch {}
}
function saveDbSources() {
  store.setDbSources(dbSources.map((s) => ({ id: s.id, enabled: s.enabled })));
}
function saveUserProfile() {
  userProfile = store.setProfile(userProfile);
}

function getAvatarUrl(prof = userProfile) {
  if (prof.customAvatarData) return prof.customAvatarData;
  const preset = AVATAR_PRESETS.find((p) => p.id === prof.avatarPresetId) || AVATAR_PRESETS[0];
  return preset ? preset.imageUrl : 'favicon.png';
}

function getDynamicSuggestionsForPubs(pubs, maxCount = 8) {
  const pubSet = new Set(pubs && pubs.length ? pubs : ['marvel', 'dc']);
  const fromRuns = FEATURED_COMIC_RUNS.filter((r) => pubSet.has(r.publisherId)).map((r) => r.title.split('(')[0].trim());
  const fromGuides = READING_GUIDES
    .filter((g) => pubSet.has(g.publisherId))
    .flatMap((g) => (g.roadmap || []).slice(0, 4).map((m) => m.title.split('(')[0].trim()));
  return Array.from(new Set(fromRuns.concat(fromGuides).filter(Boolean))).slice(0, maxCount);
}

let suggestedQueries = getDynamicSuggestionsForPubs(userProfile.favoritePublishers, 6);
try {
  const rawSug = JSON.parse(localStorage.getItem(STORAGE_KEYS.suggestedQueries) || '[]');
  if (Array.isArray(rawSug) && rawSug.length) suggestedQueries = rawSug;
} catch {}

function filterDbSourcesForPublisher(list, publisherId) {
  return list.filter((s) => s.enabled && (!s.publishers || !s.publishers.length || !publisherId || s.publishers.includes(publisherId)));
}

function buildSourceUrl(template, query) {
  if (!String(template || '').includes('{query}')) return template;
  return template.replace(/\{query\}/g, encodeURIComponent(query || ''));
}

const resolvedSourceUrlCache = new Map();
const inFlightSourceResolutions = new Map();
const getComicsDlsCache = new Map();
const WP_STOP_WORDS = new Set(['the', 'and', 'of', 'in', 'to', 'for', 'a', 'an', 'on', 'at', 'by', 'with', 'vol', 'from', 'part']);
const DESKTOP_DOWNLOAD_EXT_RE = /\.(?:cbz|cbr|cbt|cb7|cbs|cba|zip|rar|7z|tar|pdf|epub)(?:[?#]|$)/i;
const GETCOMICS_ANCHOR_RE = /<a\b([^>]*)>([\s\S]*?)<\/a>/gi;
const GETCOMICS_HREF_RE = /href\s*=\s*["']([^"']+)["']/i;
const GETCOMICS_TITLE_ATTR_RE = /title\s*=\s*["']([^"']+)["']/i;
const GETCOMICS_DLS_URL_RE = /^https?:\/\/(?:www\.)?getcomics\.(?:org|info)\/(?:dls\/|cat\.php|share\/uploads\/).+/i;
const GETCOMICS_THIRD_PARTY_RE = /\b(mega|mediafire|pixeldrain|terabox|userscloud|zippyshare|dropapk|ufile|gofile|1fichier|katfile|rapidgator|uploaded|turbobit|read\s*online|torrent|magnet)\b/i;
const GETCOMICS_SECTION_NUM_RE = /(?:\b(?:vol(?:ume)?|book|part|pt)\.?\s*#?\s*|#\s*)0*(\d{1,4})(?:\s*[-–]\s*0*(\d{1,4}))?\b/gi;

function isGetComicsDirectDownloadUrl(url = '') {
  return GETCOMICS_DLS_URL_RE.test(String(url || '').trim());
}

function isGetComicsPostUrl(url = '') {
  const low = String(url || '').trim().toLowerCase();
  if (
    !low.startsWith('https://getcomics.org/') &&
    !low.startsWith('http://getcomics.org/') &&
    !low.startsWith('https://www.getcomics.org/') &&
    !low.startsWith('http://www.getcomics.org/')
  ) {
    return false;
  }
  if (
    low.includes('?s=') ||
    low.includes('/?s=') ||
    low.includes('/dls/') ||
    low.includes('/cat/') ||
    low.includes('/tag/') ||
    low.includes('/how-to-download')
  ) {
    return false;
  }
  const path = (low.split('getcomics.org/')[1] || '').replace(/^\/+|\/+$/g, '');
  return path.length > 0 && !path.startsWith('page/');
}

function extractComicVolumeNumber(raw = '') {
  const cleaned = String(raw || '').replace(/\b(19|20)\d{2}\b/g, ' ');
  const fandomVolNum = cleaned.match(/\bvol\.?\s*\d+\s+#?0*(\d{1,4})\b/i);
  if (fandomVolNum) return parseInt(fandomVolNum[1], 10);
  const explicit = cleaned.match(/\b(?:vol(?:ume)?|book|part|pt)\.?\s*#?\s*0*(\d{1,3})\b/i);
  if (explicit) return parseInt(explicit[1], 10);
  const trailing = cleaned.match(/(?:collection|omnibus|tpb|hc|edition)\s+0*(\d{1,2})\b/i);
  return trailing ? parseInt(trailing[1], 10) : null;
}

function extractGetComicsDirectDownloadUrl(html, queryHint = '') {
  if (!html) return null;
  const hashMatch = String(queryHint || '').match(/#\s*0*(\d{1,4})\b/);
  const targetNum = extractComicVolumeNumber(queryHint) ?? (hashMatch ? parseInt(hashMatch[1], 10) : null);

  let bestHref = null;
  let bestScore = 0;

  GETCOMICS_ANCHOR_RE.lastIndex = 0;
  let m;
  while ((m = GETCOMICS_ANCHOR_RE.exec(html)) !== null) {
    const attrs = m[1] || '';
    const hrefMatch = attrs.match(GETCOMICS_HREF_RE);
    if (!hrefMatch) continue;
    const href = hrefMatch[1].trim().replace(/&amp;/g, '&');
    if (!GETCOMICS_DLS_URL_RE.test(href)) continue;

    const textLabel = decodeWpEntities(m[2] || '');
    const titleMatch = attrs.match(GETCOMICS_TITLE_ATTR_RE);
    const titleAttr = decodeWpEntities(titleMatch ? titleMatch[1] : '');
    const combinedLabel = `${textLabel} ${titleAttr}`.toLowerCase().trim();
    if (GETCOMICS_THIRD_PARTY_RE.test(combinedLabel)) continue;

    let score = 30;
    if (
      combinedLabel.includes('download now') ||
      combinedLabel.includes('main server') ||
      combinedLabel.includes('direct download')
    ) {
      score = 100;
    } else if (
      combinedLabel.includes('mirror download') ||
      combinedLabel.includes('mirror server') ||
      combinedLabel.includes('alternative download')
    ) {
      score = 70;
    }

    if (targetNum != null) {
      const ctxStart = Math.max(0, m.index - 340);
      const ctx = decodeWpEntities(html.slice(ctxStart, m.index));
      GETCOMICS_SECTION_NUM_RE.lastIndex = 0;
      let lastMarker = null;
      let sec;
      while ((sec = GETCOMICS_SECTION_NUM_RE.exec(ctx)) !== null) {
        lastMarker = sec;
      }
      if (lastMarker) {
        const a = parseInt(lastMarker[1], 10);
        const b = lastMarker[2] ? parseInt(lastMarker[2], 10) : a;
        if (!Number.isNaN(a) && !Number.isNaN(b)) {
          if (targetNum >= a && targetNum <= b) {
            score += a === b ? 60 : 45;
          } else {
            score -= 40;
          }
        }
      }
    }

    if (score > bestScore) {
      bestScore = score;
      bestHref = href;
    }
  }
  return bestHref;
}

async function resolveGetComicsDirectFromPost(postUrl, queryHint = '') {
  if (!isGetComicsPostUrl(postUrl) || !isDesktopApp() || !window.__TAURI__?.core?.invoke) {
    return postUrl;
  }
  const dlsKey = `${postUrl}::${String(queryHint || '').toLowerCase().trim()}`;
  const now = Date.now();
  const cached = getComicsDlsCache.get(dlsKey);
  if (cached && now - cached.ts < 15 * 60_000) {
    return cached.url;
  }
  try {
    const html = await window.__TAURI__.core.invoke('source_fetch_page_html', { url: postUrl });
    const direct = extractGetComicsDirectDownloadUrl(html, queryHint);
    if (direct) {
      getComicsDlsCache.set(dlsKey, { url: direct, ts: now });
      return direct;
    }
  } catch {}
  return postUrl;
}

function decodeWpEntities(str = '') {
  return String(str)
    .replace(/<[^>]+>/g, ' ')
    .replace(/&#x([0-9a-fA-F]+);/g, (_, hex) => String.fromCodePoint(parseInt(hex, 16)))
    .replace(/&#(\d+);/g, (_, dec) => String.fromCodePoint(parseInt(dec, 10)))
    .replace(/&amp;/g, '&')
    .replace(/&quot;/g, '"')
    .replace(/&apos;|&#039;/g, "'")
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&nbsp;/g, ' ')
    .replace(/&ndash;/g, '–')
    .replace(/&mdash;/g, '—')
    .replace(/\s+/g, ' ')
    .trim();
}

function wpTokenize(str = '') {
  return decodeWpEntities(str)
    .toLowerCase()
    .replace(/['’]/g, '')
    .replace(/[^a-z0-9]+/g, ' ')
    .trim()
    .split(/\s+/)
    .filter(Boolean);
}

function parseSourceQuery(fullTitleHint, yearHint = null) {
  const cleaned = String(fullTitleHint || '').replace(/\([^)]*\)/g, ' ').replace(/\s+/g, ' ').trim();
  const volIssue = cleaned.match(/^(.+?)\s+Vol\.?\s*(\d+)\s+(\d+)\b/i);
  const hashIssue = !volIssue ? cleaned.match(/^(.+?)\s*#(\d+)\b/) : null;
  const series = volIssue ? volIssue[1].trim() : (hashIssue ? hashIssue[1].trim() : null);
  const volNum = volIssue ? parseInt(volIssue[2], 10) : null;
  const issueNum = volIssue ? parseInt(volIssue[3], 10) : (hashIssue ? parseInt(hashIssue[2], 10) : null);
  const ym = String(yearHint || '').match(/\b(19\d\d|20\d\d)\b/) || String(fullTitleHint || '').match(/\b(19\d\d|20\d\d)\b/);
  return { series, volNum, issueNum, targetYear: ym ? parseInt(ym[1], 10) : null };
}

function scoreWpCandidate(query, fullTitleHint, candidateTitleRaw, candidateUrl, yearHint = null) {
  const candTitle = decodeWpEntities(candidateTitleRaw || '');
  const candLow = candTitle.toLowerCase();
  const qLow = String(query || '').toLowerCase();

  if (!candTitle || !candidateUrl) return -999;
  if (/^checklist\s*:/i.test(candTitle) && !qLow.includes('checklist')) return -200;
  if (/\b(weekly pack|pull list|dc week|marvel week|indie week)\b/i.test(candLow) && !qLow.includes('pack')) return -150;
  if (/\b(fan edit|fan-made|w\.i\.p|wip)\b/i.test(candLow) && !/\b(fan edit|fan-made|wip)\b/i.test(qLow)) return -60;

  const parsed = parseSourceQuery(fullTitleHint || query, yearHint);
  if (parsed.series) {
    const sLow = parsed.series.toLowerCase().replace(/^(?:the|a|an)\s+/, '').trim();
    const idx = candLow.indexOf(sLow);
    if (idx > 0) {
      const prefixIgnore = new Set(['the', 'a', 'an', 'marvel', 'dc', 'classic', 'essential']);
      const prefixTokens = wpTokenize(candLow.slice(0, idx)).filter((t) => !prefixIgnore.has(t));
      if (prefixTokens.length) return -120;
    }
  }

  if (parsed.volNum != null) {
    const volMatches = Array.from(candLow.matchAll(/\bvol\.?\s*(\d+)(?:\s*[-–]\s*(\d+))?/gi));
    if (volMatches.length) {
      const coversVol = volMatches.some((m) => {
        const a = parseInt(m[1], 10);
        const b = m[2] ? parseInt(m[2], 10) : a;
        return parsed.volNum >= a && parsed.volNum <= b;
      });
      if (!coversVol) return -120;
    }
  }

  if (parsed.issueNum != null) {
    const num = parsed.issueNum;
    const hashMatches = Array.from(candLow.matchAll(/#\s*0*(\d+)(?:\s*[-–]\s*0*(\d+))?/g));
    if (hashMatches.length) {
      const coversIssue = hashMatches.some((m) => {
        const a = parseInt(m[1], 10);
        const b = m[2] ? parseInt(m[2], 10) : a;
        return num >= a && num <= b;
      });
      if (!coversIssue) return -100;
    } else {
      const isCollected = /\b(?:tpb|hc|omnibus|vol\.?)\b/i.test(candLow);
      if (isCollected || !new RegExp(`\\b0*${num}\\b`).test(candLow)) return -100;
    }
  }

  if (parsed.targetYear != null && !candLow.includes('facsimile')) {
    const yrMatches = Array.from(candLow.matchAll(/\b(19\d\d|20\d\d)(?:\s*[-–]\s*(19\d\d|20\d\d))?\b/g));
    if (yrMatches.length) {
      const nearYear = yrMatches.some((m) => {
        const y1 = parseInt(m[1], 10);
        const y2 = m[2] ? parseInt(m[2], 10) : y1;
        return parsed.targetYear >= y1 - 5 && parsed.targetYear <= y2 + 5;
      });
      if (!nearYear) return -80;
    }
  }

  const qTokens = wpTokenize(query).filter((t) => !WP_STOP_WORDS.has(t));
  const hintTokens = wpTokenize(fullTitleHint || '').filter((t) => !WP_STOP_WORDS.has(t));
  const cTokens = new Set(wpTokenize(candTitle));
  const urlTokens = new Set(wpTokenize(candidateUrl.replace(/https?:\/\/[^/]+/, '')));

  if (!qTokens.length) return -100;

  const nonNumQueryTokens = qTokens.filter((t) => !/^\d+$/.test(t));
  const matchedNonNum = nonNumQueryTokens.filter((t) => cTokens.has(t) || urlTokens.has(t));
  if (nonNumQueryTokens.length > 0 && matchedNonNum.length === 0) return -50;
  if (nonNumQueryTokens.length >= 2 && (matchedNonNum.length / nonNumQueryTokens.length) < 0.6) {
    if (!candLow.contains?.(nonNumQueryTokens.join(' ')) && !candLow.includes(nonNumQueryTokens.join(' '))) return -20;
  }

  let score = matchedNonNum.length * 14;
  for (const t of hintTokens) {
    if (!/^\d+$/.test(t) && cTokens.has(t)) score += 6;
  }

  if (parsed.issueNum != null && new RegExp(`(?:#|\\b)0*${parsed.issueNum}\\b`).test(candLow)) score += 32;
  if (parsed.targetYear != null && candLow.includes(String(parsed.targetYear))) score += 12;
  if (candLow.includes(nonNumQueryTokens.join(' '))) score += 15;
  return score;
}

function buildSourceResolveContext(src, query, yearHint = null) {
  const parsed = parseSourceQuery(query, yearHint);
  const displayFallbackQuery = (parsed.series && parsed.issueNum != null)
    ? `${parsed.series} #${parsed.issueNum}`
    : String(query || '');
  const fallback = buildSourceUrl(src.urlTemplate, displayFallbackQuery);
  const host = src.id === 'getcomics' ? 'getcomics.org' : (src.id === 'comics_codes' ? 'comics.codes' : null);
  const cleanQuery = displayFallbackQuery
    .replace(/\([^)]*\)/g, ' ')
    .replace(/#/g, ' ')
    .replace(/[:–—]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
  const cacheKey = `${src.id}::${cleanQuery.toLowerCase()}::${parsed.targetYear || ''}`;
  return { parsed, fallback, host, cleanQuery, cacheKey };
}

async function resolveSourcePageUrl(src, query, preResolvedUrl = null, yearHint = null) {
  let pageUrl = null;
  if (preResolvedUrl && /^https?:\/\//i.test(String(preResolvedUrl).trim())) {
    pageUrl = String(preResolvedUrl).trim();
  } else {
    const { parsed, fallback, host, cleanQuery, cacheKey } = buildSourceResolveContext(src, query, yearHint);
    if (!host || !cleanQuery || !isDesktopApp() || !window.__TAURI__?.core?.invoke) {
      pageUrl = fallback;
    } else if (resolvedSourceUrlCache.has(cacheKey)) {
      pageUrl = resolvedSourceUrlCache.get(cacheKey);
    } else if (inFlightSourceResolutions.has(cacheKey)) {
      pageUrl = await inFlightSourceResolutions.get(cacheKey);
    } else {
      const words = cleanQuery.split(' ').filter(Boolean);
      const candidates = Array.from(new Set([
        parsed.targetYear ? `${cleanQuery} ${parsed.targetYear}` : null,
        cleanQuery,
        words.length > 4 ? words.slice(0, 4).join(' ') : null,
      ].filter(Boolean)));

      const promise = (async () => {
        let bestUrl = null;
        let bestScore = 34;
        for (const q of candidates) {
          let items = null;
          try {
            const raw = await window.__TAURI__.core.invoke('source_fetch_wp_search', { host, query: q });
            items = JSON.parse(raw);
          } catch {
            items = null;
          }
          if (!Array.isArray(items) || !items.length) continue;
          for (const item of items) {
            const s = scoreWpCandidate(q, query, item?.title, item?.url, yearHint);
            if (s > bestScore) {
              bestScore = s;
              bestUrl = item.url;
            }
          }
          if (bestUrl && bestScore >= 45) break;
        }
        const resolved = bestUrl || fallback;
        resolvedSourceUrlCache.set(cacheKey, resolved);
        return resolved;
      })().finally(() => {
        inFlightSourceResolutions.delete(cacheKey);
      });

      inFlightSourceResolutions.set(cacheKey, promise);
      pageUrl = await promise;
    }
  }

  if (src.id === 'getcomics') {
    return resolveGetComicsDirectFromPost(pageUrl, query);
  }
  return pageUrl;
}

async function openExternalUrl(url) {
  const safeUrl = String(url || '').trim();
  if (!/^https?:\/\//i.test(safeUrl)) return;
  if (isDesktopApp() && window.__TAURI__?.core?.invoke) {
    try {
      await window.__TAURI__.core.invoke('open_external_url', { url: safeUrl });
      return;
    } catch {}
  }
  window.open(safeUrl, '_blank', 'noopener,noreferrer');
}

function isAllowedDesktopDownloadFile(url = '') {
  return PanelCore.isAllowedComicFile(url) || DESKTOP_DOWNLOAD_EXT_RE.test(String(url || '').trim());
}

async function openOrDownloadSourceUrl(src, query, resolvedUrl) {
  const targetUrl = String(resolvedUrl || '').trim();
  if (!targetUrl) return;
  const allowExtensionless = isGetComicsDirectDownloadUrl(targetUrl);
  const isDirect = !!src.isDirectDownload || isAllowedDesktopDownloadFile(targetUrl) || allowExtensionless;

  if (isDirect) {
    if (!allowExtensionless && PanelCore.isBlockedExtension(targetUrl)) {
      showToast(PanelCore.UNSUPPORTED_FILE_MESSAGE, 'warning');
      return;
    }
    if (isDesktopApp() && window.PanelDesktop && typeof window.PanelDesktop.enqueueDownload === 'function') {
      const queued = await window.PanelDesktop.enqueueDownload(targetUrl, {
        title: query,
        allowExtensionless,
        addToLibrary: true,
      });
      if (queued) {
        showToast(`Downloading from ${src.name}…`);
      } else if (!src.isDirectDownload) {
        await openExternalUrl(targetUrl);
      } else {
        showToast('Could not start download', 'warning');
      }
      return;
    }
    const a = document.createElement('a');
    a.href = targetUrl;
    a.setAttribute('download', '');
    a.target = '_blank';
    a.rel = 'noopener noreferrer';
    document.body.appendChild(a);
    a.click();
    a.remove();
    showToast(`Downloading from ${src.name}…`);
    return;
  }

  await openExternalUrl(targetUrl);
}

async function triggerSourceAction(src, query, opts = {}) {
  if (!src || !src.urlTemplate) return;
  const preResolvedUrl = opts.preResolvedUrl ? String(opts.preResolvedUrl).trim() : '';
  const yearHint = opts.yearHint || null;

  if (src.id === 'getcomics' || (src.id === 'comics_codes' && !preResolvedUrl)) {
    showToast(src.id === 'getcomics' ? 'Finding GetComics direct download…' : `Finding ${src.name} page…`);
    const resolved = await resolveSourcePageUrl(src, query, preResolvedUrl || null, yearHint);
    await openOrDownloadSourceUrl(src, query, resolved);
    return;
  }

  if (preResolvedUrl) {
    await openOrDownloadSourceUrl(src, query, preResolvedUrl);
    return;
  }

  await openOrDownloadSourceUrl(src, query, buildSourceUrl(src.urlTemplate, query));
}

const nowDate = new Date();
const state = {
  tab: 'home',
  lastTab: 'home',
  settingsPage: 'hub',
  viewMode: defaultViewMode,
  trackId: 'all',
  eraFilter: 'all',
  verdictMode: 'all',
  statusFilter: 'all',
  guideSort: 'chronological',
  searchQuery: '',
  liveSource: 'fandom',
  releasesLoaded: false,
  releasesLoading: false,
  releasesError: null,
  relYear: nowDate.getFullYear(),
  relMonth: nowDate.getMonth(),
  relFormat: 'all',
  relPublishers: new Set(), // empty = use user's favorite publishers or all selected
  relFilter: '',
  relItems: [],
  relContinue: null,
  homeReleases: [],
  homeReleasesLoaded: false,
  homeReleasesLoading: false,
  homeReleasesError: null,
  libSort: 'recent',
  libLayout: 'list',
};

const collapsedEras = new Set();
let quizState = { exp: 'mcu', vibe: 'events', budget: 'core' };
let searchDebounceTimer = null;

function stripHtml(html) {
  const tmp = document.createElement('div');
  tmp.innerHTML = html || '';
  return tmp.textContent || tmp.innerText || '';
}

function showToast(msg, tone = 'default') {
  const el = document.getElementById('toast');
  if (!el) return;
  el.outerHTML = PanelToast({ message: msg, tone, className: '' }).replace('<div class="panel-toast', '<div id="toast" class="panel-toast');
  const nextEl = document.getElementById('toast');
  clearTimeout(window.__toastTimer);
  window.__toastTimer = setTimeout(() => {
    const t = document.getElementById('toast');
    if (t) t.classList.add('hidden');
  }, 2600);
  return nextEl;
}

let lastGlobalErrorToastAt = 0;
function reportGlobalError(errLike, fallback) {
  const now = Date.now();
  if (now - lastGlobalErrorToastAt < 2500) return;
  lastGlobalErrorToastAt = now;
  const raw = errLike?.message || (typeof errLike === 'string' ? errLike : '') || fallback;
  const clean = String(raw || fallback || 'Unexpected error').trim().slice(0, 140);
  showToast(`Something went wrong: ${clean}`, 'error');
}

window.addEventListener('error', (event) => {
  if (event?.target && event.target !== window) return;
  reportGlobalError(event?.error || event?.message, 'Unexpected application error');
});

window.addEventListener('unhandledrejection', (event) => {
  reportGlobalError(event?.reason, 'Unhandled background action error');
});

function estimateScope(issues) {
  const txt = String(issues || '');
  const ranges = [...txt.matchAll(/#(\d+)\s*[–-]\s*(\d+)/g)];
  let total = 0;
  for (const m of ranges) {
    const a = parseInt(m[1], 10);
    const b = parseInt(m[2], 10);
    if (b >= a && b - a < 400) total += (b - a + 1);
  }
  if (total === 0) {
    const singles = txt.match(/#\d+/g);
    total = singles ? singles.length : 1;
  }
  if (total <= 1) return '1 issue';
  if (total <= 18) return `~${total} issues`;
  if (total <= 45) return `~${total}-issue run`;
  return 'Long run';
}

function expandSeriesAlias(raw) {
  let s = String(raw || '').trim()
    .replace(/^plus\s+/i, '')
    .replace(/^\d+\s+/, '')
    .trim();
  s = s.replace(/^ASM$/i, 'Amazing Spider-Man');
  s = s.replace(/^Spec\.\s*Spider-Man$/i, 'Spectacular Spider-Man');
  s = s.replace(/^AvX:\s*/i, 'Avengers vs. X-Men: ');
  return s.trim();
}

function parseMilestoneIssues(issuesStr, maxTotal = 60) {
  if (!issuesStr) return [];
  const cleaned = String(issuesStr)
    .replace(/·\s*(?:Skips?|Optional\s+Parallel|Optional\s+Prior|Side\s+Tracks?):.*$/i, '')
    .replace(/\([^)]*\b(?:Skip|alternate)\b[^)]*\)/gi, '')
    .trim();
  const rawParts = cleaned.split(/[→;·&]|,(?=\s*(?:Annual\b|[A-Za-z]))|\s*,\s*(?=#)/);
  const results = [];
  let lastBaseSeries = '';
  let lastYearHint = null;

  for (const rawPart of rawParts) {
    if (results.length >= maxTotal) break;
    const part = rawPart.trim().replace(/^[()]+|[()]+$/g, '').trim();
    if (!part || /One-Shots|Minis/i.test(part)) continue;

    const yearMatch = part.match(/\((\d{4})\)/);
    let yearHint = yearMatch ? yearMatch[1] : null;
    const withoutParens = part.replace(/\([^)]*\)/g, ' ').replace(/\s+/g, ' ').trim();
    const firstToken = withoutParens.match(/#(\d+)(?:\s*[–-]\s*(\d+))?/);
    if (!firstToken) {
      const standalone = expandSeriesAlias(withoutParens);
      if (standalone && !/alternate/i.test(standalone)) {
        lastBaseSeries = standalone;
        if (yearHint) lastYearHint = yearHint;
      }
      continue;
    }

    const prefixRaw = withoutParens.slice(0, firstToken.index).trim();
    const isAnnual = /^Annual$/i.test(prefixRaw) || /\sAnnual$/i.test(prefixRaw);
    let seriesName = '';
    if (!prefixRaw) {
      seriesName = lastBaseSeries;
    } else if (/^Annual$/i.test(prefixRaw)) {
      seriesName = lastBaseSeries ? `${lastBaseSeries} Annual` : 'Annual';
    } else {
      seriesName = expandSeriesAlias(prefixRaw);
      lastBaseSeries = isAnnual ? seriesName.replace(/\s+Annual$/i, '').trim() : seriesName;
    }
    if (!seriesName) continue;

    if (!yearHint && !prefixRaw) yearHint = lastYearHint;
    else if (yearHint) lastYearHint = yearHint;
    else if (prefixRaw && !/^Annual$/i.test(prefixRaw)) lastYearHint = null;

    const tokenMatches = [...withoutParens.matchAll(/#(\d+)(?:\s*[–-]\s*(\d+))?/g)];
    for (const m of tokenMatches) {
      const start = parseInt(m[1], 10);
      const end = m[2] ? parseInt(m[2], 10) : start;
      if (isNaN(start) || isNaN(end) || end < start || end - start > 300) continue;
      for (let num = start; num <= end; num++) {
        if (results.length >= maxTotal) break;
        results.push({ series: seriesName, yearHint, number: num, isAnnual, label: `${seriesName} #${num}` });
      }
    }
  }
  return results;
}

const issueDetailCache = new Map();
const volumePrefixCache = new Map();

function extractWikiTitle(titleOrUrl) {
  const trimmed = String(titleOrUrl || '').trim();
  const idx = trimmed.indexOf('/wiki/');
  const raw = idx >= 0 ? trimmed.slice(idx + 6).split('#')[0].split('?')[0] : trimmed;
  try {
    return decodeURIComponent(raw).replace(/_/g, ' ').trim();
  } catch {
    return raw.replace(/_/g, ' ').trim();
  }
}

function fandomHostForPublisher(publisherId, titleHint = '') {
  const low = String(titleHint || '').toLowerCase();
  if (publisherId === 'marvel') return { host: 'marvel.fandom.com', label: 'Marvel DB' };
  if (publisherId === 'dc') return { host: 'dc.fandom.com', label: 'DC DB' };
  if (publisherId === 'image') return { host: 'imagecomics.fandom.com', label: 'Image Wiki' };
  if (publisherId === 'dark_horse') {
    return (low.includes('hellboy') || low.includes('b.p.r.d') || low.includes('bprd'))
      ? { host: 'hellboy.fandom.com', label: 'Hellboy Wiki' }
      : { host: 'darkhorse.fandom.com', label: 'Dark Horse Wiki' };
  }
  if (publisherId === 'idw') {
    return (low.includes('tmnt') || low.includes('turtle') || low.includes('ronin'))
      ? { host: 'turtlepedia.fandom.com', label: 'TMNT Wiki' }
      : null;
  }
  return null;
}

function inferPublisherFromUrl(url) {
  const low = String(url || '').toLowerCase();
  if (low.includes('dc.fandom.com')) return 'dc';
  if (low.includes('marvel.fandom.com')) return 'marvel';
  if (low.includes('imagecomics.fandom.com')) return 'image';
  if (low.includes('darkhorse.fandom.com') || low.includes('hellboy.fandom.com')) return 'dark_horse';
  if (low.includes('turtlepedia.fandom.com')) return 'idw';
  return null;
}

async function fetchWikipediaPlotSection(wikiTitle) {
  try {
    const secRes = await fetch(`https://en.wikipedia.org/w/api.php?action=parse&page=${encodeURIComponent(wikiTitle)}&prop=sections&redirects=1&format=json&origin=*`);
    if (!secRes.ok) return null;
    const secData = await secRes.json();
    const sections = (secData.parse && secData.parse.sections) || [];
    const plotRe = /^(?:Plot(?:\s+summary|\s+synopsis)?|Synopsis|Premise|Story(?:line)?|Setting\s+and\s+plot|Summary)$/i;
    const found = sections.find((s) => plotRe.test(stripHtml(s.line || '').trim()));
    if (!found || !found.index) return null;
    const txtRes = await fetch(`https://en.wikipedia.org/w/api.php?action=parse&page=${encodeURIComponent(wikiTitle)}&section=${encodeURIComponent(found.index)}&prop=text&redirects=1&format=json&origin=*`);
    if (!txtRes.ok) return null;
    const txtData = await txtRes.json();
    const html = (txtData.parse && txtData.parse.text && txtData.parse.text['*']) || '';
    if (!html) return null;
    const doc = new DOMParser().parseFromString(html, 'text/html');
    const paras = [];
    doc.querySelectorAll('p').forEach((p) => {
      const clean = (p.textContent || '').replace(/\[\d+\]/g, '').replace(/\[citation needed\]/gi, '').replace(/\s+/g, ' ').trim();
      if (clean.length > 35) paras.push(clean);
    });
    const joined = paras.join('\n\n');
    if (!joined) return null;
    return joined.length > 2600 ? `${joined.slice(0, 2600).trim()}...` : joined;
  } catch {
    return null;
  }
}

function parseFandomHtmlDetail(host, sourceLabel, resolvedTitle, html, fallbackUrl) {
  const doc = new DOMParser().parseFromString(html, 'text/html');

  const getInfobox = (ds) => {
    const el = doc.querySelector(`[data-source="${ds}"] .pi-data-value`);
    if (!el) return null;
    const txt = (el.textContent || '').replace(/\[\d+\]/g, '').replace(/\s+/g, ' ').trim();
    return (txt && txt !== '—' && txt !== '-') ? txt : null;
  };

  const getNavIssue = (ds) => {
    const link = doc.querySelector(`[data-source="${ds}"] a[href^="/wiki/"]`);
    if (!link) return null;
    const href = link.getAttribute('href') || '';
    const target = extractWikiTitle(href);
    const label = (link.textContent || '').replace(/\s+/g, ' ').trim() || target;
    return target ? { title: target, label } : null;
  };

  let coverUrl = null;
  const imgContainer = doc.querySelector('[data-source="Image1"]');
  if (imgContainer) {
    const thumbLink = imgContainer.querySelector('a.image-thumbnail[href*="static.wikia.nocookie.net"]');
    const imgEl = imgContainer.querySelector('img');
    const raw = (thumbLink && thumbLink.getAttribute('href')) ||
      (imgEl && (imgEl.getAttribute('data-src') || imgEl.getAttribute('src'))) || '';
    if (raw && raw.startsWith('http')) {
      coverUrl = toFullQualityCoverUrl(raw, 600);
    }
  }

  const getInfoboxByLabel = (labelText) => {
    const labels = Array.from(doc.querySelectorAll('.pi-data-label'));
    const found = labels.find((l) => (l.textContent || '').trim().toLowerCase() === labelText.toLowerCase());
    const val = found && found.parentElement ? found.parentElement.querySelector('.pi-data-value') : null;
    if (!val) return null;
    const txt = (val.textContent || '').replace(/\[\d+\]/g, '').replace(/\s+/g, ' ').trim();
    return (txt && txt !== '—' && txt !== '-') ? txt : null;
  };

  const root = doc.querySelector('.mw-parser-output') || doc.body;
  const cleanDoc = root.cloneNode(true);
  cleanDoc.querySelectorAll('script, style, aside.portable-infobox, #toc, .toc, table.mbox, table.ambox, table.messagebox').forEach((el) => el.remove());

  const findAllSections = (re) => {
    const out = [];
    const headings = Array.from(cleanDoc.querySelectorAll('h2'));
    for (const h2 of headings) {
      const hText = (h2.textContent || '').replace(/\[edit\]/gi, '').replace(/\s+/g, ' ').trim();
      const match = hText.match(re);
      if (!match) continue;
      const nodes = [];
      let sib = h2.nextElementSibling;
      while (sib && sib.tagName !== 'H2') {
        nodes.push(sib);
        sib = sib.nextElementSibling;
      }
      out.push({ heading: hText, match, nodes });
    }
    return out;
  };

  const boilerplateRe = /this section (?:is empty|needs)|is a stub|help improve this|expand this section|add a synopsis|no synopsis yet/i;
  const synRe = /^(?:Synopsis(?:\s+for\s+["“]?(.+?)["”]?)?|Solicit\s+Synopsis|Solicit|Plot(?:\s+Summary)?|Storyline|Premise|Summary)$/i;
  const synSections = findAllSections(synRe);
  const blocks = [];
  const multiStory = synSections.length > 1;
  for (const sec of synSections) {
    const secBlocks = [];
    const storyTitle = (sec.match[1] || '').trim();
    sec.nodes.forEach((node) => {
      const targets = (node.tagName === 'H3' || node.tagName === 'H4' || node.tagName === 'P')
        ? [node]
        : Array.from(node.querySelectorAll('h3, h4, p'));
      targets.forEach((sub) => {
        const t = (sub.textContent || '').replace(/\[\d+\]/g, '').replace(/\[edit\]/gi, '').replace(/\s+/g, ' ').trim();
        if (!t || t.endsWith(':') || boilerplateRe.test(t)) return;
        if (sub.tagName === 'H3' || sub.tagName === 'H4') secBlocks.push(`— ${t} —`);
        else if (t.length > 24) secBlocks.push(t);
      });
    });
    if (secBlocks.some((b) => !b.startsWith('— '))) {
      if (multiStory && storyTitle) blocks.push(`— ${storyTitle} —`);
      blocks.push(...secBlocks);
    }
  }
  let synopsis = blocks.join('\n\n') || (getInfobox('Synopsis') || '');
  if (synopsis.length > 6000) synopsis = `${synopsis.slice(0, 6000).trim()}...`;

  const cleanLiNode = (li) => {
    const clone = li.cloneNode(true);
    const subItems = [];
    clone.querySelectorAll(':scope > ul > li, :scope > ol > li').forEach((sub) => {
      const st = (sub.textContent || '').replace(/\[\d+\]/g, '').replace(/\s+/g, ' ').trim();
      if (st.length > 1) subItems.push(st);
    });
    clone.querySelectorAll('ul, ol').forEach((u) => u.remove());
    const mainText = (clone.textContent || '').replace(/\[\d+\]/g, '').replace(/\s+/g, ' ').trim();
    if (!subItems.length) return mainText;
    const joinedSubs = subItems.join('; ');
    if (!mainText) return joinedSubs;
    return mainText.endsWith(':') ? `${mainText} ${joinedSubs}` : `${mainText} — ${joinedSubs}`;
  };

  const noiseLiRe = /^(?:none|n\/a|unknown|various|none given|\?)$/i;
  const charIncludeRe = /\b(?:featured|supporting|antagonist|villain|other\s+character|minor\s+character|main\s+character|characters?|cast|hero(?:es)?|allies|enemies|residents)\b/i;
  const charExcludeRe = /\b(?:races?\s+and\s+species|species|realit(?:y|ies)|locations?|items?|vehicles?|objects?|places?|events?|organizations?|weapons?|technology|equipment)\b/i;

  const extractAppearances = (limit) => {
    const secs = findAllSections(/^(?:Appearing(?:\s+in\b.*)?|Characters|Main\s+Characters|Cast|Residents)$/i);
    const out = [];
    const seen = new Set();
    for (const sec of secs) {
      let includeGroup = true;
      for (const node of sec.nodes) {
        if (node.tagName === 'P' || node.tagName === 'H3' || node.tagName === 'H4') {
          const lbl = (node.textContent || '').replace(/\s+/g, ' ').trim();
          if (!lbl) continue;
          if (charExcludeRe.test(lbl)) includeGroup = false;
          else if (charIncludeRe.test(lbl)) includeGroup = true;
        } else if (includeGroup && (node.tagName === 'UL' || node.tagName === 'OL')) {
          const lis = Array.from(node.children).filter((el) => el.tagName === 'LI');
          for (const li of lis) {
            if (out.length >= limit) return out;
            const t = cleanLiNode(li);
            if (t.length > 1 && !noiseLiRe.test(t) && !seen.has(t)) {
              seen.add(t);
              out.push(t);
            }
          }
        }
      }
    }
    return out;
  };

  const extractSectionList = (re, limit) => {
    const secs = findAllSections(re);
    const out = [];
    const seen = new Set();
    for (const sec of secs) {
      for (const node of sec.nodes) {
        if (node.tagName === 'UL' || node.tagName === 'OL') {
          const lis = Array.from(node.children).filter((el) => el.tagName === 'LI');
          for (const li of lis) {
            if (out.length >= limit) return out;
            const t = cleanLiNode(li);
            if (t.length > 1 && !noiseLiRe.test(t) && !boilerplateRe.test(t) && !seen.has(t)) {
              seen.add(t);
              out.push(t);
            }
          }
        }
      }
      if (!out.length) {
        for (const node of sec.nodes) {
          if (out.length >= limit) return out;
          if (node.tagName === 'P') {
            const t = (node.textContent || '').replace(/\[\d+\]/g, '').replace(/\s+/g, ' ').trim();
            if (t.length > 10 && !boilerplateRe.test(t) && !seen.has(t)) {
              seen.add(t);
              out.push(t);
            }
          }
        }
      }
    }
    return out;
  };

  return {
    title: resolvedTitle,
    coverUrl,
    releaseDate: getInfobox('ReleaseDate') || getInfoboxByLabel('Release Date'),
    coverDate: getInfoboxByLabel('Cover Date') || getInfobox('CoverDate'),
    writers: getInfobox('Writers1') || getInfoboxByLabel('Writer(s)'),
    pencilers: getInfobox('Pencilers1') || getInfoboxByLabel('Penciler(s)'),
    inkers: getInfobox('Inkers1') || getInfoboxByLabel('Inker(s)'),
    colorists: getInfobox('Colorists1') || getInfoboxByLabel('Colorist(s)'),
    letterers: getInfobox('Letterers1') || getInfoboxByLabel('Letterer(s)'),
    editors: getInfobox('Editors1') || getInfobox('Editor-in-Chief'),
    coverArtists: getInfobox('CoverArtists1') || getInfoboxByLabel('Cover Artist(s)'),
    synopsis,
    appearances: extractAppearances(35),
    notes: extractSectionList(/^(?:Notes|Continuity\s+Notes|Publication\s+Notes|Chronology\s+Notes)$/i, 15),
    trivia: extractSectionList(/^Trivia$/i, 12),
    prev: getNavIssue('PreviousIssue'),
    next: getNavIssue('NextIssue'),
    url: fallbackUrl || `https://${host}/wiki/${encodeURIComponent(resolvedTitle.replace(/ /g, '_'))}`,
    sourceLabel,
  };
}

async function fetchIssueDetail(titleOrUrl, fallbackUrl, publisherId) {
  const pageTitle = extractWikiTitle(titleOrUrl);
  if (!pageTitle) return null;
  const effectivePub = publisherId || inferPublisherFromUrl(titleOrUrl) || inferPublisherFromUrl(fallbackUrl) || 'marvel';
  const cacheKey = `${effectivePub}::${pageTitle}`;
  if (issueDetailCache.has(cacheKey)) return issueDetailCache.get(cacheKey);

  const cleanedQuery = pageTitle.replace(/\bVol\s+\d+\b/gi, '').replace(/\s{2,}/g, ' ').trim();
  const hostSpec = fandomHostForPublisher(effectivePub, pageTitle);

  if (hostSpec) {
    const { host, label } = hostSpec;
    try {
      const res = await fetch(`https://${host}/api.php?action=parse&page=${encodeURIComponent(pageTitle.replace(/ /g, '_'))}&prop=text|displaytitle&redirects=1&format=json&origin=*`);
      const data = res.ok ? await res.json() : {};
      if (data.parse && data.parse.text) {
        const detail = parseFandomHtmlDetail(host, label, data.parse.title || pageTitle, data.parse.text['*'] || '', fallbackUrl);
        if (!detail.synopsis) {
          detail.synopsis = (await fetchWikipediaPlotSection(cleanedQuery)) || 'No synopsis published yet for this entry.';
        }
        issueDetailCache.set(cacheKey, detail);
        issueDetailCache.set(`${effectivePub}::${detail.title}`, detail);
        return detail;
      }
    } catch {}

    const searchCandidates = Array.from(new Set([
      !/\bVol\b/i.test(pageTitle) ? `${cleanedQuery} Vol 1 1` : null,
      (/\bVol\b/i.test(pageTitle) && !/\bVol\s+1\b/i.test(pageTitle)) ? `${cleanedQuery} Vol 1` : null,
      cleanedQuery,
    ].filter((x) => x && x !== pageTitle)));

    for (const q of searchCandidates) {
      try {
        const sRes = await fetch(`https://${host}/api.php?action=query&list=search&srsearch=${encodeURIComponent(q)}&srnamespace=0&srlimit=4&format=json&origin=*`);
        if (!sRes.ok) continue;
        const sData = await sRes.json();
        const hit = ((sData.query && sData.query.search) || []).find((x) => !/\(disambiguation\)/i.test(x.title || ''));
        if (!hit) continue;
        const pRes = await fetch(`https://${host}/api.php?action=parse&page=${encodeURIComponent(hit.title.replace(/ /g, '_'))}&prop=text|displaytitle&redirects=1&format=json&origin=*`);
        const pData = pRes.ok ? await pRes.json() : {};
        if (pData.parse && pData.parse.text) {
          const hitUrl = `https://${host}/wiki/${encodeURIComponent(hit.title.replace(/ /g, '_'))}`;
          const detail = parseFandomHtmlDetail(host, label, pData.parse.title || hit.title, pData.parse.text['*'] || '', hitUrl);
          if (!detail.synopsis) {
            detail.synopsis = (await fetchWikipediaPlotSection(cleanedQuery)) || 'No synopsis published yet for this entry.';
          }
          issueDetailCache.set(cacheKey, detail);
          issueDetailCache.set(`${effectivePub}::${detail.title}`, detail);
          return detail;
        }
      } catch {}
    }
  }

  try {
    const wUrl = `https://en.wikipedia.org/w/api.php?action=query&titles=${encodeURIComponent(cleanedQuery)}&prop=extracts|pageimages|info&piprop=original|thumbnail&pithumbsize=800&inprop=url&exintro=1&explaintext=1&pilicense=any&redirects=1&format=json&origin=*`;
    const wRes = await fetch(wUrl);
    if (wRes.ok) {
      const wData = await wRes.json();
      let p = Object.values((wData.query && wData.query.pages) || {})[0];
      if (!p || p.missing !== undefined) {
        const sr = await fetch(`https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${encodeURIComponent(cleanedQuery)}&gsrlimit=1&prop=extracts|pageimages|info&piprop=original|thumbnail&pithumbsize=800&inprop=url&exintro=1&explaintext=1&pilicense=any&format=json&origin=*`);
        if (sr.ok) {
          const sd = await sr.json();
          p = Object.values((sd.query && sd.query.pages) || {})[0];
        }
      }
      if (p && p.missing === undefined) {
        const resolvedTitle = p.title || cleanedQuery;
        const plotText = await fetchWikipediaPlotSection(resolvedTitle);
        const detail = {
          title: resolvedTitle,
          coverUrl: (p.original && p.original.source) || (p.thumbnail && p.thumbnail.source) || null,
          releaseDate: 'Wikipedia',
          coverDate: null,
          writers: null,
          pencilers: null,
          inkers: null,
          colorists: null,
          letterers: null,
          editors: null,
          coverArtists: null,
          synopsis: plotText || p.extract || 'No synopsis available.',
          appearances: [],
          notes: [],
          trivia: [],
          prev: null,
          next: null,
          url: p.fullurl || `https://en.wikipedia.org/wiki/${encodeURIComponent(resolvedTitle.replace(/ /g, '_'))}`,
          sourceLabel: 'Wikipedia',
        };
        issueDetailCache.set(cacheKey, detail);
        return detail;
      }
    }
  } catch {}
  return null;
}

function toFullQualityCoverUrl(raw, maxWidth = 360) {
  if (!raw) return null;
  let cleaned = String(raw)
    .replace(/\/scale-to-width-down\/\d+/g, '')
    .replace(/\/window-crop\/[^?]+/g, '')
    .replace(/\/smart\/width\/\d+\/height\/\d+/g, '');
  if (maxWidth && /static\.wikia\.nocookie\.net\/.+\/revision\/latest/i.test(cleaned)) {
    cleaned = cleaned.replace(/(\/revision\/latest)(?!\/scale-to-width-down)/i, `$1/scale-to-width-down/${maxWidth}`);
  }
  return cleaned;
}

async function fetchBatchOfficialCovers(titles) {
  const officialCoverMap = new Map();
  const unique = Array.from(new Set(titles.filter(Boolean)));
  for (let i = 0; i < unique.length; i += 40) {
    const titleChunk = unique.slice(i, i + 40);
    try {
      const fileTitles = titleChunk.map((t) => `File:${t.replace(/ /g, '_')}.jpg`);
      const imgApiUrl = `https://marvel.fandom.com/api.php?action=query&titles=${encodeURIComponent(fileTitles.join('|'))}&prop=imageinfo&iiprop=url&iiurlwidth=360&format=json&origin=*`;
      const res = await fetch(imgApiUrl);
      if (!res.ok) continue;
      const data = await res.json();
      const q = data.query || {};
      const normRev = new Map((q.normalized || []).map((n) => [n.to, n.from]));
      Object.values(q.pages || {}).forEach((p) => {
        const info = p.imageinfo && p.imageinfo[0];
        const url = toFullQualityCoverUrl(info && (info.thumburl || info.url), 360);
        if (!url) return;
        const clean = String(p.title || '').replace(/^File:/i, '').replace(/\.jpg$/i, '').replace(/_/g, ' ');
        officialCoverMap.set(clean, url);
        const orig = normRev.get(p.title);
        if (orig) {
          const origClean = String(orig).replace(/^File:/i, '').replace(/\.jpg$/i, '').replace(/_/g, ' ');
          officialCoverMap.set(origClean, url);
        }
      });
    } catch {}
  }
  return officialCoverMap;
}

async function resolveVolumePrefix(series, yearHint, isAnnual) {
  const cacheKey = `${series.toLowerCase()}|${yearHint || ''}|${isAnnual}`;
  if (volumePrefixCache.has(cacheKey)) return volumePrefixCache.get(cacheKey);
  const q = `${series}${yearHint ? ` ${yearHint}` : ''} Vol`;
  let resolved = `${series} Vol 1`;
  try {
    const url = `https://marvel.fandom.com/api.php?action=query&list=search&srsearch=${encodeURIComponent(q)}&srnamespace=0&srlimit=6&format=json&origin=*`;
    const res = await fetch(url);
    if (res.ok) {
      const data = await res.json();
      const arr = (data.query && data.query.search) || [];
      const targetNorm = normalizeSearchText(series);
      for (const row of arr) {
        const m = String(row.title || '').match(/^(.+?\bVol\s+\d+)\b/i);
        if (!m) continue;
        const prefix = m[1];
        const baseNorm = normalizeSearchText(prefix.split(/\bVol\b/i)[0]);
        if (baseNorm.includes(targetNorm) || targetNorm.includes(baseNorm)) {
          resolved = prefix;
          break;
        }
      }
    }
  } catch {}
  volumePrefixCache.set(cacheKey, resolved);
  return resolved;
}

async function resolveMilestoneIssues(parsedIssues, offset = 0, limit = 18) {
  const slice = parsedIssues.slice(offset, offset + limit);
  if (!slice.length) return [];

  const groupKeys = new Map();
  slice.forEach((it) => {
    const k = `${it.series}|${it.yearHint || ''}|${it.isAnnual}`;
    if (!groupKeys.has(k)) groupKeys.set(k, it);
  });

  const prefixEntries = await Promise.all(
    Array.from(groupKeys.entries()).map(async ([k, it]) => [k, await resolveVolumePrefix(it.series, it.yearHint, it.isAnnual)])
  );
  const prefixMap = Object.fromEntries(prefixEntries);

  const candidates = slice.map((it) => {
    const k = `${it.series}|${it.yearHint || ''}|${it.isAnnual}`;
    return { issue: it, cand: `${prefixMap[k] || (`${it.series} Vol 1`)} ${it.number}` };
  });

  const thumbMap = new Map();
  const urlMap = new Map();
  const titleMap = new Map();
  const uniqueCands = Array.from(new Set(candidates.map((c) => c.cand)));

  for (let i = 0; i < uniqueCands.length; i += 40) {
    const chunk = uniqueCands.slice(i, i + 40);
    try {
      const apiUrl = `https://marvel.fandom.com/api.php?action=query&titles=${encodeURIComponent(chunk.join('|'))}&prop=pageimages|info&piprop=original|thumbnail&pithumbsize=900&inprop=url&redirects=1&format=json&origin=*`;
      const res = await fetch(apiUrl);
      if (!res.ok) continue;
      const data = await res.json();
      const q = data.query || {};
      const normMap = new Map((q.normalized || []).map((n) => [n.from, n.to]));
      const redirMap = new Map((q.redirects || []).map((r) => [r.from, r.to]));
      const pagesByTitle = new Map();
      Object.values(q.pages || {}).forEach((p) => {
        if (p.missing === undefined) pagesByTitle.set(p.title, p);
      });
      chunk.forEach((cand) => {
        const s1 = normMap.get(cand) || cand;
        const finalTitle = redirMap.get(s1) || s1;
        const p = pagesByTitle.get(finalTitle);
        if (p) {
          titleMap.set(cand, p.title || finalTitle);
          const rawThumb = (p.original && p.original.source) || (p.thumbnail && p.thumbnail.source);
          if (rawThumb) thumbMap.set(cand, toFullQualityCoverUrl(rawThumb));
          urlMap.set(cand, p.fullurl || `https://marvel.fandom.com/wiki/${encodeURIComponent(finalTitle.replace(/ /g, '_'))}`);
        }
      });
    } catch {}
  }

  const resolvedTitles = Array.from(new Set(candidates.map(({ cand }) => titleMap.get(cand) || cand)));
  const officialCoverMap = await fetchBatchOfficialCovers(resolvedTitles);

  return candidates.map(({ issue, cand }) => {
    const wikiTitle = titleMap.get(cand) || cand;
    const officialCover = officialCoverMap.get(wikiTitle) || officialCoverMap.get(cand);
    return {
      displayLabel: issue.label,
      wikiTitle,
      thumb: officialCover || thumbMap.get(cand) || null,
      url: urlMap.get(cand) || `https://marvel.fandom.com/wiki/${encodeURIComponent(wikiTitle.replace(/ /g, '_'))}`,
    };
  });
}

// Guide Indexing & State
let ERA_MAP = Object.fromEntries(ERAS.map((e) => [e.id, e]));
const HAYSTACK_CACHE = new Map();

function rebuildSearchIndex() {
  HAYSTACK_CACHE.clear();
  ERA_MAP = Object.fromEntries(ERAS.map((e) => [e.id, e]));
  ROADMAP.forEach((item) => {
    const eraObj = ERA_MAP[item.era];
    const raw = [
      item.title,
      item.issues,
      item.summary,
      item.skipNote,
      item.year,
      item.verdictLabel,
      item.wiki,
      eraObj ? eraObj.title : '',
      eraObj ? eraObj.years : '',
      SEARCH_META[item.id] || '',
    ].join(' ');
    HAYSTACK_CACHE.set(item.id, normalizeSearchText(raw));
  });
}

let selectedGuideId = (() => {
  const saved = store.getSelectedGuide();
  if (saved && READING_GUIDES.some((g) => g.id === saved)) return saved;
  const favs = userProfile.favoritePublishers || [];
  const match = READING_GUIDES.find((g) => favs.includes(g.publisherId));
  return (match || READING_GUIDES[0]).id;
})();

function getActiveGuide() {
  return READING_GUIDES.find((g) => g.id === selectedGuideId) || READING_GUIDES[0];
}

function setActiveGuide(guideId, shouldRender = true) {
  const g = READING_GUIDES.find((x) => x.id === guideId) || READING_GUIDES[0];
  selectedGuideId = g.id;
  store.setSelectedGuide(g.id);
  ERAS = g.eras || [];
  ROADMAP = g.roadmap || [];
  TRACKS = g.tracks || [];
  SEARCH_META = g.searchMeta || {};
  state.trackId = 'all';
  state.eraFilter = 'all';
  rebuildSearchIndex();

  const titleEl = document.getElementById('guide-hero-title');
  const leadEl = document.getElementById('guide-hero-lead');
  if (titleEl) titleEl.textContent = g.title;
  if (leadEl) leadEl.textContent = g.subtitle;

  if (shouldRender) {
    renderGuideSwitcher();
    populateEraDropdown();
    renderTracks();
    updateStats();
    renderRoadmap();
  }
}

function renderGuideSwitcher() {
  const wrap = document.getElementById('guide-switcher');
  if (!wrap) return;
  wrap.innerHTML = READING_GUIDES.map((g) => {
    const done = (g.roadmap || []).filter((m) => readIds.has(m.id)).length;
    const total = (g.roadmap || []).length;
    const active = g.id === selectedGuideId;
    return `<button type="button" role="tab" aria-selected="${active}" class="underline-tab ${active ? 'is-active' : ''}" data-guide-pick="${escapeHtml(g.id)}">${escapeHtml(g.shortTitle)}${done > 0 ? ` (${done}/${total})` : ''}</button>`;
  }).join('');
  wrap.querySelectorAll('[data-guide-pick]').forEach((btn) => {
    btn.addEventListener('click', () => setActiveGuide(btn.getAttribute('data-guide-pick'), true));
  });
}

setActiveGuide(selectedGuideId, false);

function persistRead() {
  store.setReadIds(Array.from(readIds));
}
function persistBookmarks() {
  store.setBookmarks(Array.from(savedIds));
}

function toggleRead(id) {
  if (readIds.has(id)) {
    readIds.delete(id);
  } else {
    readIds.add(id);
    store.recordReadingDate();
  }
  persistRead();
  updateStats();
  renderGuideSwitcher();
  renderRoadmap();
  if (state.tab === 'home') renderHome();
  return readIds.has(id);
}

function toggleBookmark(id) {
  if (savedIds.has(id)) savedIds.delete(id);
  else savedIds.add(id);
  persistBookmarks();
  updateStats();
  renderRoadmap();
  return savedIds.has(id);
}

function applyA11y() {
  const root = document.documentElement;
  if (a11y.fontScale && a11y.fontScale !== 'md') root.setAttribute('data-font', a11y.fontScale);
  else root.removeAttribute('data-font');
  if (a11y.highContrast) root.setAttribute('data-contrast', 'high');
  else root.removeAttribute('data-contrast');
  if (a11y.dyslexia) root.setAttribute('data-reading', 'spaced');
  else root.removeAttribute('data-reading');
  if (a11y.reduceMotion) root.setAttribute('data-motion', 'reduced');
  else root.removeAttribute('data-motion');
  a11y = store.setA11y(a11y);

  document.querySelectorAll('[data-font-size]').forEach((btn) => {
    const active = btn.getAttribute('data-font-size') === a11y.fontScale;
    btn.classList.toggle('is-active', active);
    btn.setAttribute('aria-pressed', String(active));
  });
  const hc = document.getElementById('a11y-high-contrast');
  const dy = document.getElementById('a11y-dyslexia');
  const rm = document.getElementById('a11y-reduce-motion');
  if (hc) hc.checked = !!a11y.highContrast;
  if (dy) dy.checked = !!a11y.dyslexia;
  if (rm) rm.checked = !!a11y.reduceMotion;
}

function applyAccent() {
  const root = document.documentElement;
  if (accentTheme && accentTheme !== 'crimson') root.setAttribute('data-accent', accentTheme);
  else root.removeAttribute('data-accent');
  store.setTheme({ accent: accentTheme });
  document.querySelectorAll('[data-accent-choice]').forEach((btn) => {
    btn.classList.toggle('is-active', btn.getAttribute('data-accent-choice') === accentTheme);
  });
}

function syncThemeControls() {
  const isLight = document.documentElement.getAttribute('data-theme') === 'light';
  document.querySelectorAll('[data-theme-choice]').forEach((b) => {
    b.classList.toggle('is-active', b.getAttribute('data-theme-choice') === themeMode);
  });
  const amoledChk = document.getElementById('settings-amoled-check');
  if (amoledChk) {
    amoledChk.checked = !!amoledDark;
    amoledChk.disabled = isLight;
  }
}

function applyThemeMode(mode) {
  themeMode = mode || themeMode || 'dark';
  const prefersDark = window.matchMedia && window.matchMedia('(prefers-color-scheme: dark)').matches;
  const useLight = themeMode === 'light' || (themeMode === 'system' && !prefersDark);
  if (useLight) {
    document.documentElement.setAttribute('data-theme', 'light');
    document.documentElement.removeAttribute('data-amoled');
  } else {
    document.documentElement.removeAttribute('data-theme');
    if (amoledDark) document.documentElement.setAttribute('data-amoled', 'true');
    else document.documentElement.removeAttribute('data-amoled');
  }
  getThemePalette(useLight ? 'light' : 'dark', { amoled: amoledDark, accent: accentTheme });
  store.setTheme({ themeMode, amoled: amoledDark, accent: accentTheme });
  syncThemeControls();
  if (typeof window !== 'undefined' && window.__TAURI_INTERNALS__ && window.__TAURI__?.core?.invoke) {
    window.__TAURI__.core.invoke('set_window_theme', { theme: themeMode }).catch(() => {});
  }
}

function renderHeaderAvatar() {
  const url = getAvatarUrl();
  const name = userProfile.displayName || 'Profile';
  ['header-pfp-img', 'sidebar-pfp-img'].forEach((id) => {
    const img = document.getElementById(id);
    if (img) {
      img.src = url;
      img.alt = name;
    }
  });
  const pfpBtn = document.getElementById('btn-open-settings');
  if (pfpBtn) pfpBtn.classList.toggle('is-active', state.tab === 'settings');
  const sideSetBtn = document.getElementById('btn-tab-settings');
  if (sideSetBtn) sideSetBtn.classList.toggle('is-active', state.tab === 'settings');
}

// Home Screen (Android Redesign Parity)
async function loadHomeReleases(force = false) {
  if (state.homeReleasesLoading) return;
  if (state.homeReleasesLoaded && !force) {
    renderHomeReleasesSection();
    return;
  }
  state.homeReleasesLoading = true;
  state.homeReleasesError = null;
  renderHomeReleasesSection();

  try {
    const y = nowDate.getFullYear();
    const mName = MONTHS[nowDate.getMonth()];
    const favs = (userProfile.favoritePublishers || []).filter((p) => !!releaseCategoryForPub(p, y, mName));
    const pubs = favs.length ? favs.slice(0, 2) : ['marvel'];
    const batches = await Promise.all(pubs.map((p) => fetchPubReleases(p, y, mName, 10, null).catch(() => null)));
    const combined = batches.filter(Boolean).flatMap((b) => b.items || []);
    if (!combined.length && batches.every((b) => b === null)) {
      throw new Error('Could not load monthly pull list.');
    }
    state.homeReleases = combined.slice(0, 12);
    state.homeReleasesLoaded = true;
    state.homeReleasesError = null;
  } catch (err) {
    state.homeReleasesError = err?.message || 'Unable to fetch this month’s releases.';
  } finally {
    state.homeReleasesLoading = false;
    if (state.tab === 'home') renderHomeReleasesSection();
  }
}

function renderHomeReleasesSection() {
  const slot = document.getElementById('home-releases-slot');
  if (!slot) return;

  const headerHtml = PanelSectionHeader({
    title: 'New This Month',
    subtitle: `${MONTHS[nowDate.getMonth()]} ${nowDate.getFullYear()}`,
    actionLabel: 'All Releases',
    actionAttrs: { id: 'btn-home-all-releases' },
  });

  if (state.homeReleasesLoading) {
    slot.innerHTML = `
      ${headerHtml}
      <div class="home-rail">${PanelSkeleton({ variant: 'cover', count: 6 })}</div>
    `;
  } else if (state.homeReleasesError) {
    slot.innerHTML = `
      ${headerHtml}
      <div style="margin-top:12px;">
        ${PanelErrorState({
          title: 'Pull list unavailable',
          message: state.homeReleasesError,
          retryLabel: 'Retry',
          retryAttrs: { id: 'btn-home-rel-retry' },
        })}
      </div>
    `;
    const retryBtn = document.getElementById('btn-home-rel-retry');
    if (retryBtn) retryBtn.addEventListener('click', () => loadHomeReleases(true));
  } else if (!state.homeReleases.length) {
    slot.innerHTML = `
      ${headerHtml}
      <div style="margin-top:12px;">
        ${PanelEmptyState({
          title: 'No releases listed yet',
          message: 'Check the Releases tab to browse another month or publisher.',
          primaryLabel: 'Open Releases',
          primaryAttrs: { id: 'btn-home-open-rel-empty' },
        })}
      </div>
    `;
    const emptyBtn = document.getElementById('btn-home-open-rel-empty');
    if (emptyBtn) emptyBtn.addEventListener('click', () => switchTab('releases'));
  } else {
    slot.innerHTML = `
      ${headerHtml}
      <div class="home-rail" data-grid-nav="home-releases">
        ${state.homeReleases.map((it, idx) => PanelCoverCard({
          title: it.title,
          coverUrl: it.thumb,
          publisherId: it.publisherId,
          badgeText: it.publisherId ? it.publisherId.toUpperCase() : '',
          attrs: { 'data-home-rel-idx': idx, 'data-grid-card': '1' },
        })).join('')}
      </div>
    `;
    slot.querySelectorAll('[data-home-rel-idx]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const it = state.homeReleases[parseInt(btn.getAttribute('data-home-rel-idx'), 10)];
        if (it) openIssueDetailModal(it.title, it.thumb, it.url, null, it.publisherId);
      });
    });
  }

  const allBtn = document.getElementById('btn-home-all-releases');
  if (allBtn) allBtn.addEventListener('click', () => switchTab('releases'));
}

function renderHome() {
  const greetEl = document.getElementById('home-greeting');
  if (!greetEl) return;
  const hr = new Date().getHours();
  const g = hr < 12 ? 'Good morning' : (hr < 17 ? 'Good afternoon' : 'Good evening');
  greetEl.textContent = `${g}, ${userProfile.displayName || 'Reader'}`;

  const streak = store.getReadingStreak();
  const streakPill = document.getElementById('home-streak-pill');
  const streakText = document.getElementById('home-streak-text');
  if (streakPill && streakText) {
    streakPill.classList.toggle('is-active', streak > 0);
    streakText.textContent = streak > 0 ? `${streak} day streak` : 'Start reading streak';
  }

  // Continue Reading hero carousel (with empty state pointing to Guide & Library)
  const continueSlot = document.getElementById('home-continue-slot');
  if (continueSlot) {
    const history = store.getReaderHistory().filter((h) => !(h.totalPages > 0 && h.currentPage >= h.totalPages - 1));
    const header = PanelSectionHeader({
      title: 'Continue Reading',
      actionLabel: history.length ? 'Library' : '',
      actionAttrs: history.length ? { id: 'btn-home-go-library' } : null,
    });

    if (!history.length) {
      continueSlot.innerHTML = `
        ${header}
        <div style="margin-top:12px;">
          ${PanelEmptyState({
            title: 'Your reading shelf is ready',
            message: 'Import a local .cbz, .cbr, .zip, or .pdf comic in Library, or jump into a curated Reading Guide.',
            primaryLabel: 'Open Library',
            primaryAttrs: { id: 'btn-home-empty-lib' },
            secondaryLabel: 'Browse Guide',
            secondaryAttrs: { id: 'btn-home-empty-guide' },
          })}
        </div>
      `;
      const libBtn = document.getElementById('btn-home-empty-lib');
      if (libBtn) libBtn.addEventListener('click', () => switchTab('reader'));
      const guideBtn = document.getElementById('btn-home-empty-guide');
      if (guideBtn) guideBtn.addEventListener('click', () => switchTab('roadmap'));
    } else {
      continueSlot.innerHTML = `
        ${header}
        <div class="continue-carousel" style="margin-top:12px;">
          ${history.slice(0, 6).map((h) => {
            const pct = h.totalPages > 0 ? Math.round(((h.currentPage + 1) / h.totalPages) * 100) : 0;
            return `
              <article class="continue-hero-card">
                <div class="continue-thumb">
                  ${h.coverUrl ? `<img src="${escapeHtml(toFullQualityCoverUrl(h.coverUrl, 360))}" alt="${escapeHtml(h.title)}" referrerpolicy="no-referrer" decoding="async" />` : escapeHtml(h.format || 'CBZ')}
                </div>
                <div class="continue-body">
                  <h3 class="continue-title">${escapeHtml(h.title)}</h3>
                  <div class="continue-meta">${h.totalPages ? `Page ${h.currentPage + 1} / ${h.totalPages} · ${pct}%` : 'Ready to open'}</div>
                  ${h.totalPages ? `<div class="progress-track"><div class="progress-fill" style="width:${pct}%"></div></div>` : ''}
                  <div>
                    <button type="button" class="btn-read-toggle" data-home-resume="${escapeHtml(h.id)}">Resume</button>
                  </div>
                </div>
              </article>
            `;
          }).join('')}
        </div>
      `;
      const goLib = document.getElementById('btn-home-go-library');
      if (goLib) goLib.addEventListener('click', () => switchTab('reader'));
      continueSlot.querySelectorAll('[data-home-resume]').forEach((btn) => {
        btn.addEventListener('click', () => {
          const id = btn.getAttribute('data-home-resume');
          if (id && window.PanelReader && typeof window.PanelReader.openComicById === 'function') {
            window.PanelReader.openComicById(id);
          } else {
            switchTab('reader');
          }
        });
      });
    }
  }

  // Compact Next in Guide card
  const guideSlot = document.getElementById('home-guide-slot');
  if (guideSlot) {
    const activeGuide = getActiveGuide();
    const nextItem = ROADMAP.find((m) => !readIds.has(m.id)) || ROADMAP[0];
    const doneCount = ROADMAP.filter((m) => readIds.has(m.id)).length;
    const header = PanelSectionHeader({
      title: 'Next in Guide',
      subtitle: `${activeGuide.shortTitle} · ${doneCount} / ${ROADMAP.length} read`,
      actionLabel: 'Full Guide',
      actionAttrs: { id: 'btn-home-full-guide' },
    });

    if (nextItem) {
      guideSlot.innerHTML = `
        ${header}
        <div class="next-guide-card" style="margin-top:12px;">
          <div class="next-guide-cover">
            ${nextItem.cover ? `<img src="${escapeHtml(toFullQualityCoverUrl(nextItem.cover, 360))}" alt="${escapeHtml(nextItem.title)}" referrerpolicy="no-referrer" decoding="async" />` : coverFallbackHtml(nextItem)}
          </div>
          <div class="next-guide-info">
            <span class="next-guide-kicker">${escapeHtml(nextItem.year)} · ${escapeHtml(nextItem.verdictLabel || 'Essential')}</span>
            <h3 class="next-guide-title">${escapeHtml(nextItem.title)}</h3>
            <p class="next-guide-sub">${escapeHtml(nextItem.issues || nextItem.summary || '')}</p>
          </div>
          <div class="next-guide-actions">
            <button type="button" class="panel-btn panel-btn--primary" id="btn-home-next-open">Details</button>
            <button type="button" class="panel-btn panel-btn--secondary" id="btn-home-next-mark">${readIds.has(nextItem.id) ? 'Completed' : 'Mark Read'}</button>
          </div>
        </div>
      `;
      const openBtn = document.getElementById('btn-home-next-open');
      if (openBtn) openBtn.addEventListener('click', () => openWikiModal(nextItem));
      const markBtn = document.getElementById('btn-home-next-mark');
      if (markBtn) markBtn.addEventListener('click', () => toggleRead(nextItem.id));
    } else {
      guideSlot.innerHTML = header;
    }

    const fullBtn = document.getElementById('btn-home-full-guide');
    if (fullBtn) fullBtn.addEventListener('click', () => switchTab('roadmap'));
  }

  // New This Month row
  loadHomeReleases(false);

  // Essential Series row
  const featuredSlot = document.getElementById('home-featured-slot');
  if (featuredSlot) {
    const favSet = new Set(userProfile.favoritePublishers || []);
    const sorted = FEATURED_COMIC_RUNS
      .slice()
      .sort((a, b) => (favSet.has(b.publisherId) ? 1 : 0) - (favSet.has(a.publisherId) ? 1 : 0))
      .slice(0, 14);
    const header = PanelSectionHeader({
      title: 'Essential Series',
      actionLabel: 'Explore Search',
      actionAttrs: { id: 'btn-home-explore-search' },
    });
    featuredSlot.innerHTML = `
      ${header}
      <div class="home-rail" data-grid-nav="home-featured">
        ${sorted.map((run) => PanelCoverCard({
          title: run.title,
          coverUrl: run.coverUrl,
          subtitle: run.year,
          publisherId: run.publisherId,
          badgeText: run.year,
          attrs: { 'data-run-id': run.id, 'data-grid-card': '1' },
        })).join('')}
      </div>
    `;
    featuredSlot.querySelectorAll('[data-run-id]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const r = FEATURED_COMIC_RUNS.find((x) => x.id === btn.getAttribute('data-run-id'));
        if (r) openIssueDetailModal(r.wikiQuery, r.coverUrl, null, null, r.publisherId, r.links || null, r.year || null);
      });
    });
    const expBtn = document.getElementById('btn-home-explore-search');
    if (expBtn) expBtn.addEventListener('click', () => switchTab('live'));
  }
}

// Guide Screen
function renderTracks() {
  const selectEl = document.getElementById('track-select');
  const banner = document.getElementById('track-banner');
  if (selectEl) {
    selectEl.innerHTML = TRACKS.map((t) => {
      const count = t.ids ? `${t.ids.length} stops` : `${ROADMAP.length} stops`;
      return `<option value="${escapeHtml(t.id)}">${escapeHtml(t.label)} (${count})</option>`;
    }).join('');
    selectEl.value = state.trackId;
  }

  const activeTrack = TRACKS.find((t) => t.id === state.trackId);
  if (banner) {
    if (activeTrack && activeTrack.id !== 'all') {
      banner.innerHTML = `<strong>Start Here — ${escapeHtml(activeTrack.label)}:</strong> ${escapeHtml(activeTrack.note)}`;
      banner.classList.remove('hidden');
    } else {
      banner.classList.add('hidden');
    }
  }
}

function populateEraDropdown() {
  const sel = document.getElementById('era-select');
  if (!sel) return;
  sel.innerHTML = '<option value="all">All Eras</option>';
  ERAS.forEach((era) => {
    const opt = document.createElement('option');
    opt.value = era.id;
    opt.textContent = `${era.num}: ${era.title} (${era.years})`;
    sel.appendChild(opt);
  });
}

function updateStats() {
  const total = ROADMAP.length;
  const done = ROADMAP.filter((i) => readIds.has(i.id)).length;
  const mustTotal = ROADMAP.filter((i) => i.verdict === 'must').length;
  const mustDone = ROADMAP.filter((i) => i.verdict === 'must' && readIds.has(i.id)).length;
  const pct = total > 0 ? Math.round((done / total) * 100) : 0;

  const pctEl = document.getElementById('stat-percent');
  const barEl = document.getElementById('progress-bar');
  const totalEl = document.getElementById('stat-total');
  const mustEl = document.getElementById('stat-must');
  const savedEl = document.getElementById('stat-saved');
  const ringEl = document.getElementById('guide-ring-circle');

  if (pctEl) pctEl.textContent = `${pct}%`;
  if (barEl) barEl.style.width = `${pct}%`;
  if (totalEl) totalEl.textContent = `${done} / ${total}`;
  if (mustEl) mustEl.textContent = `${mustDone} / ${mustTotal}`;
  if (savedEl) savedEl.textContent = String(savedIds.size);
  if (ringEl) {
    const circ = 219.91;
    ringEl.style.strokeDashoffset = String(circ - (circ * pct) / 100);
  }
}

function renderEraRail(visibleEras) {
  const rail = document.getElementById('era-rail');
  if (!rail) return;
  rail.innerHTML = ERAS.filter((e) => visibleEras.has(e.id)).map((era) => {
    const num = String(ERAS.indexOf(era) + 1).padStart(2, '0');
    return `<a href="#${era.id}" class="era-chip">${num} · ${escapeHtml(era.years.split('–')[0])}</a>`;
  }).join('');
}

function verdictClass(v) {
  if (v === 'must') return 'v-must';
  if (v === 'rec') return 'v-rec';
  return 'v-skip';
}

function coverFallbackHtml(item) {
  return `<div class="cover-fallback">
    <span class="cover-fallback-badge">${escapeHtml(item.issueBadge || item.year || '')}</span>
    <span class="cover-fallback-title">${escapeHtml(item.title)}</span>
    <span class="cover-fallback-hint">Open details</span>
  </div>`;
}

function getFilteredRoadmap() {
  const track = TRACKS.find((t) => t.id === state.trackId);
  const trackSet = track && track.ids ? new Set(track.ids) : null;
  const normQuery = normalizeSearchText(state.searchQuery);
  const tokens = normQuery ? normQuery.split(' ') : [];

  const filtered = ROADMAP.filter((item) => {
    if (trackSet && !trackSet.has(item.id)) return false;
    if (state.eraFilter !== 'all' && item.era !== state.eraFilter) return false;
    if (state.verdictMode === 'must' && item.verdict !== 'must') return false;
    if (state.verdictMode === 'rec' && item.verdict !== 'rec') return false;
    if (state.verdictMode === 'no-skip' && item.verdict === 'skip') return false;
    if (state.statusFilter === 'unread' && readIds.has(item.id)) return false;
    if (state.statusFilter === 'done' && !readIds.has(item.id)) return false;
    if (state.statusFilter === 'saved' && !savedIds.has(item.id)) return false;
    if (tokens.length) {
      const hay = HAYSTACK_CACHE.get(item.id) || '';
      for (let i = 0; i < tokens.length; i++) {
        if (!hay.includes(tokens[i])) return false;
      }
    }
    return true;
  });

  if (state.guideSort === 'unread') {
    return filtered.slice().sort((a, b) => (readIds.has(a.id) ? 1 : 0) - (readIds.has(b.id) ? 1 : 0));
  }
  if (state.guideSort === 'must') {
    const rank = { must: 0, rec: 1, skip: 2 };
    return filtered.slice().sort((a, b) => (rank[a.verdict] ?? 3) - (rank[b.verdict] ?? 3));
  }
  return filtered;
}

function syncGuideFilterIndicators() {
  let count = 0;
  if (state.verdictMode !== 'all') count++;
  if (state.statusFilter !== 'all') count++;
  if (state.eraFilter !== 'all') count++;
  if (state.guideSort !== 'chronological') count++;

  const badge = document.getElementById('guide-filter-badge');
  if (badge) {
    badge.textContent = String(count);
    badge.classList.toggle('hidden', count === 0);
  }
  const hasAny = count > 0 || state.trackId !== 'all' || state.searchQuery.trim().length > 0;
  const clearBtn = document.getElementById('btn-clear-filters');
  if (clearBtn) clearBtn.classList.toggle('hidden', !hasAny);
}

function jumpToLiveSearch(query) {
  switchTab('live');
  runLiveSearch(query);
}

function renderGuideUpNext() {
  const slot = document.getElementById('guide-up-next');
  if (!slot) return;
  const visible = getFilteredRoadmap();
  const next = visible.find((i) => !readIds.has(i.id)) || ROADMAP.find((i) => !readIds.has(i.id));
  if (!next) {
    slot.innerHTML = '';
    return;
  }
  slot.innerHTML = `
    <div class="next-guide-card" style="margin-bottom:16px;">
      <div class="next-guide-cover">
        ${next.cover ? `<img src="${escapeHtml(toFullQualityCoverUrl(next.cover, 360))}" alt="${escapeHtml(next.title)}" referrerpolicy="no-referrer" decoding="async" />` : coverFallbackHtml(next)}
      </div>
      <div class="next-guide-info">
        <span class="next-guide-kicker">Up Next · ${escapeHtml(next.year)}</span>
        <h3 class="next-guide-title">${escapeHtml(next.title)}</h3>
        <p class="next-guide-sub">${escapeHtml(next.issues)}</p>
      </div>
      <div class="next-guide-actions">
        <button type="button" class="panel-btn panel-btn--primary" id="btn-upnext-open">Open</button>
        <button type="button" class="panel-btn panel-btn--secondary" id="btn-upnext-done">Mark Read</button>
      </div>
    </div>
  `;
  const openBtn = document.getElementById('btn-upnext-open');
  if (openBtn) openBtn.addEventListener('click', () => openWikiModal(next));
  const doneBtn = document.getElementById('btn-upnext-done');
  if (doneBtn) doneBtn.addEventListener('click', () => toggleRead(next.id));
}

function renderRoadmap() {
  const container = document.getElementById('roadmap-container');
  if (!container) return;
  const qRaw = state.searchQuery.trim();
  const filtered = getFilteredRoadmap();
  const visibleEras = new Set(filtered.map((i) => i.era));

  syncGuideFilterIndicators();
  renderGuideUpNext();

  const statusEl = document.getElementById('filter-status');
  if (statusEl) {
    let statusHtml = `<strong>${filtered.length}</strong> of ${ROADMAP.length} milestones · ${visibleEras.size} era${visibleEras.size === 1 ? '' : 's'}`;
    if (qRaw) {
      statusHtml += `<button type="button" id="btn-inline-live" class="inline-live-link">Search "${escapeHtml(qRaw)}" in Live DB →</button>`;
    }
    statusEl.innerHTML = statusHtml;
    const inlineBtn = document.getElementById('btn-inline-live');
    if (inlineBtn) inlineBtn.addEventListener('click', () => jumpToLiveSearch(qRaw));
  }

  renderEraRail(visibleEras);

  if (filtered.length === 0) {
    container.innerHTML = PanelEmptyState({
      title: 'No milestones match those filters',
      message: 'Try clearing filters or searching the live comic database.',
      primaryLabel: qRaw ? `Search "${qRaw}"` : 'Reset Filters',
      primaryAttrs: { id: qRaw ? 'btn-empty-live' : 'btn-empty-reset' },
      secondaryLabel: qRaw ? 'Reset Filters' : '',
      secondaryAttrs: qRaw ? { id: 'btn-empty-reset' } : null,
    });
    const emptyLive = document.getElementById('btn-empty-live');
    if (emptyLive) emptyLive.addEventListener('click', () => jumpToLiveSearch(qRaw));
    const emptyReset = document.getElementById('btn-empty-reset');
    if (emptyReset) emptyReset.addEventListener('click', () => document.getElementById('btn-clear-filters')?.click());
    return;
  }

  const activePub = getActiveGuide().publisherId;
  const html = ERAS.filter((e) => visibleEras.has(e.id)).map((era) => {
    const items = filtered.filter((i) => i.era === era.id);
    const eraAll = ROADMAP.filter((i) => i.era === era.id);
    const eraDone = eraAll.filter((i) => readIds.has(i.id)).length;
    const eraPct = eraAll.length ? Math.round((eraDone / eraAll.length) * 100) : 0;
    const eraNum = String(ERAS.indexOf(era) + 1).padStart(2, '0');
    const isOpen = !collapsedEras.has(era.id);

    let bodyHtml = '';
    if (state.viewMode === 'shelf') {
      const posters = items.map((item) => {
        const isDone = readIds.has(item.id);
        const vCls = verdictClass(item.verdict);
        return PanelCoverCard({
          title: item.title,
          coverUrl: item.cover,
          subtitle: item.verdictLabel,
          badgeText: item.year,
          publisherId: activePub,
          progress: isDone ? 1 : 0,
          topEndHtml: isDone ? `<span class="shelf-badge-done" title="Completed">${SVG_CHECK}</span>` : '',
          attrs: { id: `milestone-${item.id}`, 'data-open-modal': item.id, 'data-grid-card': '1' },
        });
      }).join('');
      bodyHtml = `<div class="shelf-grid" data-grid-nav="guide-shelf">${posters}</div>`;
    } else {
      const cards = items.map((item) => {
        const isDone = readIds.has(item.id);
        const isSaved = savedIds.has(item.id);
        const vCls = verdictClass(item.verdict);
        const scope = estimateScope(item.issues);
        const cmroUrl = `https://cmro.travis-starnes.com/search.php?search=${encodeURIComponent(item.title.split('(')[0].trim())}`;
        const coverHtml = item.cover
          ? `<img src="${escapeHtml(toFullQualityCoverUrl(item.cover, 360))}" alt="${escapeHtml(item.title)} cover art" loading="lazy" referrerpolicy="no-referrer" decoding="async" />`
          : coverFallbackHtml(item);

        return `
          <article id="milestone-${escapeHtml(item.id)}" class="milestone-card ${vCls} ${isDone ? 'is-done' : ''}">
            <button type="button" class="cover-trigger" data-open-modal="${escapeHtml(item.id)}" aria-label="Open details for ${escapeHtml(item.title)}">
              ${coverHtml}
            </button>
            <div class="card-main">
              <div class="card-meta-top">
                <span class="m-year">${escapeHtml(item.year)}</span>
                <span class="verdict-pill ${vCls}">${escapeHtml(item.verdictLabel)}</span>
                <span class="scope-pill">${escapeHtml(scope)}</span>
              </div>
              <h3 class="m-title">${escapeHtml(item.title)}</h3>
              <p class="m-issues">${escapeHtml(item.issues)}</p>
              <p class="m-summary">${escapeHtml(item.summary)}</p>
              <div class="skip-callout ${vCls}"><strong>Guide note:</strong> ${escapeHtml(item.skipNote)}</div>
              <div class="card-toolbar">
                <button type="button" data-read-id="${escapeHtml(item.id)}" aria-pressed="${isDone}" class="btn-read-toggle ${isDone ? 'is-done' : ''}">
                  ${isDone ? SVG_CHECK : SVG_CIRCLE}
                  <span>${isDone ? 'Completed' : 'Mark Read'}</span>
                </button>
                <button type="button" data-save-id="${escapeHtml(item.id)}" aria-pressed="${isSaved}" class="btn-bookmark ${isSaved ? 'is-saved' : ''}">
                  ${isSaved ? SVG_BOOKMARK_FILL : SVG_BOOKMARK}
                  <span>${isSaved ? 'Saved' : 'Save'}</span>
                </button>
                <button type="button" data-open-modal="${escapeHtml(item.id)}" class="tool-btn">Details &amp; Wiki</button>
                <a href="${cmroUrl}" target="_blank" rel="noopener noreferrer" class="tool-link">CMRO ↗</a>
              </div>
            </div>
          </article>
        `;
      }).join('');
      bodyHtml = `<div class="cards-stack">${cards}</div>`;
    }

    return `
      <details id="${escapeHtml(era.id)}" class="era-section" data-era-details="${escapeHtml(era.id)}" ${isOpen ? 'open' : ''}>
        <summary class="era-details-summary">
          <div class="era-header">
            <div class="era-header-left">
              <span class="era-index">${eraNum}</span>
              <div>
                <div class="era-years">${escapeHtml(era.years)}</div>
                <h2 class="era-title">${escapeHtml(era.title)}</h2>
              </div>
            </div>
            <div class="era-header-right">
              <span class="era-progress">${eraDone} / ${eraAll.length}</span>
              <div class="era-progress-bar-wrap">
                <div class="panel-progress-bar"><div class="panel-progress-fill" style="width:${eraPct}%;"></div></div>
              </div>
              <svg class="era-chevron" width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" aria-hidden="true"><polyline points="6 9 12 15 18 9"/></svg>
            </div>
          </div>
        </summary>
        <p class="era-overview">${escapeHtml(era.overview)}</p>
        ${bodyHtml}
      </details>
    `;
  }).join('');

  container.innerHTML = html;

  container.querySelectorAll('[data-era-details]').forEach((det) => {
    det.addEventListener('toggle', () => {
      const id = det.getAttribute('data-era-details');
      if (det.open) collapsedEras.delete(id);
      else collapsedEras.add(id);
    });
  });
  container.querySelectorAll('[data-read-id]').forEach((btn) => {
    btn.addEventListener('click', () => toggleRead(btn.getAttribute('data-read-id')));
  });
  container.querySelectorAll('[data-save-id]').forEach((btn) => {
    btn.addEventListener('click', () => toggleBookmark(btn.getAttribute('data-save-id')));
  });
  container.querySelectorAll('[data-open-modal]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const item = ROADMAP.find((r) => r.id === btn.getAttribute('data-open-modal'));
      if (item) openWikiModal(item);
    });
  });
}

// Modals & Slide-Over Panels
function openModal(id) {
  document.getElementById(id)?.classList.remove('hidden');
}
function closeModal(id) {
  document.getElementById(id)?.classList.add('hidden');
}
function closeAllPopovers() {
  document.getElementById('rel-filter-popover')?.classList.add('hidden');
  document.getElementById('guide-filter-popover')?.classList.add('hidden');
  document.getElementById('lib-add-menu')?.classList.add('hidden');
  document.getElementById('btn-rel-filters')?.setAttribute('aria-expanded', 'false');
  document.getElementById('btn-guide-filters')?.setAttribute('aria-expanded', 'false');
  document.getElementById('btn-lib-add')?.setAttribute('aria-expanded', 'false');
}
function closeAllModals() {
  closeAllPopovers();
  closeModal('wiki-modal');
  closeModal('quiz-modal');
  closeModal('source-help-modal');
  closeModal('command-palette-modal');
}

function setModalBackdrop(imageUrl) {
  const bg = document.getElementById('modal-hero-backdrop');
  if (bg) {
    bg.style.backgroundImage = imageUrl ? `url("${imageUrl.replace(/"/g, '%22')}")` : 'none';
  }
}

function renderSourcesActionBox(query, publisherId, entryLinks = []) {
  const enabled = comicSources.filter((s) => s.enabled);
  const isDesktop = typeof window !== 'undefined' && !!window.__TAURI_INTERNALS__;
  const validEntryLinks = (Array.isArray(entryLinks) ? entryLinks : [])
    .filter((l) => l && l.url && l.label);

  const chips = enabled.map((s) => `
    <button type="button" class="release-action-chip" data-src-id="${escapeHtml(s.id)}">
      ⬇ ${escapeHtml(s.name)} ↗
    </button>
  `).join('');

  const dbChips = validEntryLinks.map((l) => `
    <a href="${escapeHtml(l.url)}" target="_blank" rel="noopener noreferrer" class="release-action-chip">
      ${escapeHtml(l.label)} ↗
    </a>
  `).join('');

  return `
    <div class="sources-action-box">
      <div class="sources-action-title">Download</div>
      <div style="display:flex;flex-wrap:wrap;gap:8px;align-items:center;">
        ${chips}
        ${isDesktop ? `<button type="button" class="release-action-chip" data-open-dl-mgr="1">⬇ Download URL</button>` : ''}
        <button type="button" class="release-action-chip" data-go-settings="1">${enabled.length ? 'Manage Sources' : '+ Add Download Source'}</button>
      </div>
      ${dbChips ? `
        <div class="sources-action-title" style="margin-top:8px;">Database &amp; Reference</div>
        <div style="display:flex;flex-wrap:wrap;gap:8px;align-items:center;">${dbChips}</div>
      ` : ''}
    </div>
  `;
}

function bindSourcesActionBox(container, query, { preResolvedLinks = null, yearHint = null } = {}) {
  container.querySelectorAll('[data-src-id]').forEach((btn) => {
    const srcId = btn.getAttribute('data-src-id');
    const src = comicSources.find((s) => s.id === srcId);
    const preUrl = (preResolvedLinks && srcId && preResolvedLinks[srcId]) ? preResolvedLinks[srcId] : null;
    if (preUrl) {
      btn.title = preUrl;
    }
    btn.addEventListener('click', () => {
      if (src) triggerSourceAction(src, query, { preResolvedUrl: preUrl, yearHint });
    });
  });
  container.querySelectorAll('[data-open-dl-mgr]').forEach((btn) => {
    btn.addEventListener('click', () => {
      closeAllModals();
      if (window.PanelDesktop && typeof window.PanelDesktop.openDownloadsPanel === 'function') {
        window.PanelDesktop.openDownloadsPanel();
      }
    });
  });
  container.querySelectorAll('[data-go-settings]').forEach((btn) => {
    btn.addEventListener('click', () => {
      closeAllModals();
      switchTab('settings');
      openSettingsPage('sources');
    });
  });
}

async function openIssueDetailModal(titleOrUrl, thumbHint, fallbackUrl, parentMilestone, publisherId, preResolvedLinks = null, yearHint = null) {
  const backWrap = document.getElementById('modal-back-wrap');
  const backBtn = document.getElementById('btn-modal-back');
  if (parentMilestone) {
    backWrap.classList.remove('hidden');
    backBtn.onclick = () => openWikiModal(parentMilestone);
  } else {
    backWrap.classList.add('hidden');
    backBtn.onclick = null;
  }

  const displayTitle = extractWikiTitle(titleOrUrl);
  const effectivePub = publisherId || inferPublisherFromUrl(fallbackUrl || titleOrUrl) || 'marvel';
  const hostInfo = fandomHostForPublisher(effectivePub, displayTitle);
  const initialSourceLabel = (hostInfo && hostInfo.label) || 'Reference';
  document.getElementById('modal-era').textContent = `${initialSourceLabel.toUpperCase()} · ISSUE DETAILS`;
  document.getElementById('modal-title').textContent = displayTitle;
  setModalBackdrop(thumbHint);

  const body = document.getElementById('modal-body');
  const renderIssueBody = (detail, loading, errorMsg) => {
    const cover = (detail && detail.coverUrl) || thumbHint;
    setModalBackdrop(cover);
    const title = (detail && detail.title) || displayTitle;
    document.getElementById('modal-title').textContent = title;
    const targetUrl = (detail && detail.url) || fallbackUrl || `https://${(hostInfo && hostInfo.host) || 'marvel.fandom.com'}/wiki/${encodeURIComponent(title.replace(/ /g, '_'))}`;
    const openLabel = (detail && detail.sourceLabel) || initialSourceLabel;

    const credits = detail ? [
      ['Release Date', detail.releaseDate],
      ['Cover Date', detail.coverDate],
      ['Writers', detail.writers],
      ['Pencilers', detail.pencilers],
      ['Inkers', detail.inkers],
      ['Colorists', detail.colorists],
      ['Letterers', detail.letterers],
      ['Cover Artists', detail.coverArtists],
      ['Editors', detail.editors],
    ].filter(([, val]) => !!val) : [];

    const renderCollapsible = (titleText, itemsArr, openByDefault) => {
      if (!itemsArr || !itemsArr.length) return '';
      return `
        <details class="issue-section-box" ${openByDefault ? 'open' : ''}>
          <summary>${escapeHtml(titleText)} (${itemsArr.length})</summary>
          <ul>${itemsArr.map((x) => `<li>${escapeHtml(x)}</li>`).join('')}</ul>
        </details>
      `;
    };

    body.innerHTML = `
      <div class="wiki-detail">
        <div class="wiki-poster">
          ${cover
            ? `<img src="${escapeHtml(toFullQualityCoverUrl(cover, 600))}" alt="${escapeHtml(title)} cover" referrerpolicy="no-referrer" decoding="async" />`
            : `<div class="cover-fallback"><span class="cover-fallback-badge">Issue</span><span class="cover-fallback-title">${escapeHtml(title)}</span></div>`}
        </div>
        <div style="flex:1;min-width:0;display:flex;flex-direction:column;gap:12px;">
          ${loading ? PanelSkeleton({ variant: 'box', height: '54px' }) : ''}
          ${errorMsg ? `<p style="margin:0;font-size:12px;color:var(--panel-warning);">${escapeHtml(errorMsg)}</p>` : ''}
          ${credits.length ? `
            <div class="credits-grid">
              ${credits.map(([role, names]) => `
                <div class="credit-chip">
                  <div class="credit-role">${escapeHtml(role)}</div>
                  <div class="credit-names">${escapeHtml(names)}</div>
                </div>
              `).join('')}
            </div>
          ` : ''}
          ${detail ? `
            <div style="display:flex;flex-direction:column;gap:6px;">
              <span class="sources-action-title">Synopsis</span>
              <p style="margin:0;font-size:14px;color:var(--panel-text-secondary);line-height:1.65;white-space:pre-line;">${escapeHtml(detail.synopsis)}</p>
            </div>
            ${renderCollapsible('Characters & Appearances', detail.appearances, true)}
            ${renderCollapsible('Continuity & Notes', detail.notes, false)}
            ${renderCollapsible('Trivia', detail.trivia, false)}
          ` : ''}
          ${renderSourcesActionBox(title, effectivePub, [{ label: openLabel, url: targetUrl }])}
          <div class="card-toolbar">
            <a href="${escapeHtml(targetUrl)}" target="_blank" rel="noopener noreferrer" class="tool-btn">Open on ${escapeHtml(openLabel)} ↗</a>
            <button type="button" id="btn-issue-copy-title" class="tool-btn">Copy Title</button>
          </div>
        </div>
      </div>
      ${detail && (detail.prev || detail.next) ? `
        <div class="issue-nav-row">
          <div>${detail.prev ? `<button type="button" id="btn-issue-prev" class="tool-btn">← ${escapeHtml(detail.prev.label)}</button>` : ''}</div>
          <div>${detail.next ? `<button type="button" id="btn-issue-next" class="tool-btn">${escapeHtml(detail.next.label)} →</button>` : ''}</div>
        </div>
      ` : ''}
    `;

    const effectiveYear = (detail && (detail.releaseDate || detail.coverDate)) || yearHint || null;
    bindSourcesActionBox(body, title, { preResolvedLinks, yearHint: effectiveYear });
    document.getElementById('btn-issue-copy-title')?.addEventListener('click', () => {
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(title).then(() => showToast('Issue title copied!'));
      }
    });
    if (detail && detail.prev) {
      document.getElementById('btn-issue-prev')?.addEventListener('click', () => openIssueDetailModal(detail.prev.title, null, null, parentMilestone, effectivePub));
    }
    if (detail && detail.next) {
      document.getElementById('btn-issue-next')?.addEventListener('click', () => openIssueDetailModal(detail.next.title, null, null, parentMilestone, effectivePub));
    }
  };

  renderIssueBody(null, true, null);
  openModal('wiki-modal');

  try {
    const detail = await fetchIssueDetail(titleOrUrl, fallbackUrl, effectivePub);
    if (!detail) {
      renderIssueBody(null, false, `Could not parse detailed issue data. You can open the page on ${initialSourceLabel}.`);
    } else {
      renderIssueBody(detail, false, null);
    }
  } catch {
    renderIssueBody(null, false, `${initialSourceLabel} unavailable right now.`);
  }
}

async function openWikiModal(item) {
  document.getElementById('modal-back-wrap').classList.add('hidden');
  document.getElementById('btn-modal-back').onclick = null;
  const eraObj = ERA_MAP[item.era];
  document.getElementById('modal-era').textContent = `${eraObj ? eraObj.num : ''} · ${item.year}`;
  document.getElementById('modal-title').textContent = item.title;
  setModalBackdrop(item.cover);
  const body = document.getElementById('modal-body');

  const parsedIssues = parseMilestoneIssues(item.issues);
  let resolvedIssues = [];
  let issuesOffset = 0;
  let issuesLoading = parsedIssues.length > 1;

  const renderIssuesStrip = () => {
    const stripWrap = document.getElementById('milestone-issues-strip-wrap');
    if (!stripWrap || parsedIssues.length <= 1) return;
    if (issuesLoading && !resolvedIssues.length) {
      stripWrap.innerHTML = `
        <div class="issues-strip-section">
          <div class="issues-strip-head">
            <h4 class="issues-strip-title">Issues in This Run (${parsedIssues.length})</h4>
            <span style="font-size:11px;color:var(--panel-text-muted);">Loading covers...</span>
          </div>
        </div>
      `;
      return;
    }

    const hasMore = resolvedIssues.length < parsedIssues.length;
    stripWrap.innerHTML = `
      <div class="issues-strip-section">
        <div class="issues-strip-head">
          <h4 class="issues-strip-title">Issues in This Run (${parsedIssues.length})</h4>
          <span style="font-size:11px;color:var(--panel-text-muted);">Tap any issue for credits</span>
        </div>
        <div class="issues-strip">
          ${resolvedIssues.map((iss, idx) => `
            <button type="button" class="issue-mini-card" data-run-issue-idx="${idx}">
              <div class="issue-mini-poster">
                ${iss.thumb
                  ? `<img src="${escapeHtml(toFullQualityCoverUrl(iss.thumb, 360))}" alt="${escapeHtml(iss.displayLabel)}" loading="lazy" referrerpolicy="no-referrer" decoding="async" />`
                  : `<div class="cover-fallback"><span class="cover-fallback-badge">#</span><span class="cover-fallback-title" style="font-size:11px;">${escapeHtml(iss.displayLabel)}</span></div>`}
              </div>
              <span class="issue-mini-label">${escapeHtml(iss.displayLabel)}</span>
            </button>
          `).join('')}
          ${hasMore ? `<button type="button" id="btn-load-more-run-issues" class="issue-load-more-card">${issuesLoading ? 'Loading...' : `+ Load More (${parsedIssues.length - resolvedIssues.length})`}</button>` : ''}
        </div>
      </div>
    `;

    const activePub = getActiveGuide().publisherId;
    stripWrap.querySelectorAll('[data-run-issue-idx]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const iss = resolvedIssues[parseInt(btn.getAttribute('data-run-issue-idx'), 10)];
        if (iss) openIssueDetailModal(iss.wikiTitle, iss.thumb, iss.url, item, activePub);
      });
    });

    const moreBtn = document.getElementById('btn-load-more-run-issues');
    if (moreBtn) {
      moreBtn.addEventListener('click', async () => {
        if (issuesLoading) return;
        issuesLoading = true;
        renderIssuesStrip();
        const nextBatch = await resolveMilestoneIssues(parsedIssues, issuesOffset, 18);
        issuesOffset += nextBatch.length;
        resolvedIssues = resolvedIssues.concat(nextBatch);
        issuesLoading = false;
        renderIssuesStrip();
      });
    }
  };

  const renderModalContent = (thumb, extract, fullUrl, note) => {
    const isDone = readIds.has(item.id);
    const isSaved = savedIds.has(item.id);
    const baseTitle = item.title.split('(')[0].trim();
    const vCls = verdictClass(item.verdict);
    setModalBackdrop(thumb || item.cover);

    body.innerHTML = `
      <div class="wiki-detail">
        ${thumb ? `<div class="wiki-poster"><img src="${escapeHtml(toFullQualityCoverUrl(thumb, 600))}" alt="${escapeHtml(item.title)}" referrerpolicy="no-referrer" decoding="async" /></div>` : ''}
        <div style="flex:1;min-width:0;display:flex;flex-direction:column;gap:10px;">
          <div style="display:flex;flex-wrap:wrap;gap:6px;align-items:center;">
            <span class="verdict-pill ${vCls}">${escapeHtml(item.verdictLabel)}</span>
            <span class="scope-pill">${escapeHtml(estimateScope(item.issues))}</span>
          </div>
          <div class="m-issues">${escapeHtml(item.issues)}</div>
          ${note ? `<p style="margin:0;font-size:12px;color:var(--panel-text-muted);">${escapeHtml(note)}</p>` : ''}
          <p style="margin:0;font-size:14px;color:var(--panel-text-secondary);line-height:1.6;">${escapeHtml(extract.slice(0, 900))}${extract.length > 900 ? '...' : ''}</p>
          <div class="skip-callout ${vCls}"><strong>Skip guidance:</strong> ${escapeHtml(item.skipNote)}</div>
          <div class="card-toolbar" style="margin-top:6px;">
            <button type="button" id="modal-read-btn" aria-pressed="${isDone}" class="btn-read-toggle ${isDone ? 'is-done' : ''}">
              ${isDone ? SVG_CHECK : SVG_CIRCLE}
              <span>${isDone ? 'Completed' : 'Mark Read'}</span>
            </button>
            <button type="button" id="modal-save-btn" aria-pressed="${isSaved}" class="btn-bookmark ${isSaved ? 'is-saved' : ''}">
              ${isSaved ? SVG_BOOKMARK_FILL : SVG_BOOKMARK}
              <span>${isSaved ? 'Saved' : 'Save'}</span>
            </button>
            <button type="button" id="modal-add-list-btn" class="tool-btn">+ Add to List</button>
            <a href="${escapeHtml(fullUrl)}" target="_blank" rel="noopener noreferrer" class="tool-btn">Wikipedia ↗</a>
          </div>
          <div id="modal-list-picker" class="hidden"></div>
          ${renderSourcesActionBox(baseTitle, getActiveGuide().publisherId, [{ label: 'Wikipedia', url: fullUrl }])}
        </div>
      </div>
      <div id="milestone-issues-strip-wrap"></div>
    `;

    bindSourcesActionBox(body, baseTitle, { preResolvedLinks: item.links || null, yearHint: item.year || null });
    renderIssuesStrip();

    document.getElementById('modal-read-btn')?.addEventListener('click', (e) => {
      const nowDone = toggleRead(item.id);
      const btn = e.currentTarget;
      btn.classList.toggle('is-done', nowDone);
      btn.setAttribute('aria-pressed', String(nowDone));
      btn.innerHTML = `${nowDone ? SVG_CHECK : SVG_CIRCLE}<span>${nowDone ? 'Completed' : 'Mark Read'}</span>`;
    });

    document.getElementById('modal-save-btn')?.addEventListener('click', (e) => {
      const nowSaved = toggleBookmark(item.id);
      const btn = e.currentTarget;
      btn.classList.toggle('is-saved', nowSaved);
      btn.setAttribute('aria-pressed', String(nowSaved));
      btn.innerHTML = `${nowSaved ? SVG_BOOKMARK_FILL : SVG_BOOKMARK}<span>${nowSaved ? 'Saved' : 'Save'}</span>`;
    });

    const addListBtn = document.getElementById('modal-add-list-btn');
    const pickerEl = document.getElementById('modal-list-picker');
    if (addListBtn && pickerEl && window.PanelReader) {
      addListBtn.addEventListener('click', () => {
        pickerEl.classList.toggle('hidden');
        if (!pickerEl.classList.contains('hidden')) {
          window.PanelReader.renderInlineListPicker(pickerEl, {
            type: 'milestone',
            refId: item.id,
            title: item.title,
          }, (msg) => showToast(msg));
        }
      });
    }
  };

  renderModalContent(item.cover, item.summary, `https://en.wikipedia.org/wiki/${encodeURIComponent(item.wiki)}`, 'Loading live Wikipedia details...');
  openModal('wiki-modal');

  if (parsedIssues.length > 1) {
    resolveMilestoneIssues(parsedIssues, 0, 18).then((batch) => {
      resolvedIssues = batch;
      issuesOffset = batch.length;
      issuesLoading = false;
      renderIssuesStrip();
    }).catch(() => {
      issuesLoading = false;
      renderIssuesStrip();
    });
  }

  try {
    const apiUrl = `https://en.wikipedia.org/w/api.php?action=query&titles=${encodeURIComponent(item.wiki)}&prop=extracts|pageimages|info&inprop=url&exintro=1&explaintext=1&pilicense=any&pithumbsize=320&redirects=1&format=json&origin=*`;
    const res = await fetch(apiUrl);
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const data = await res.json();
    const pages = Object.values((data.query && data.query.pages) || {});
    const page = pages[0];
    if (!page || page.missing !== undefined) throw new Error('Article not found');

    const resolvedWikiTitle = page.title || item.wiki;
    const plotText = await fetchWikipediaPlotSection(resolvedWikiTitle);
    const thumb = page.thumbnail ? page.thumbnail.source : item.cover;
    const extract = plotText || item.summary;
    const fullUrl = page.fullurl || `https://en.wikipedia.org/wiki/${encodeURIComponent(resolvedWikiTitle)}`;
    renderModalContent(thumb, extract, fullUrl, null);
  } catch {
    renderModalContent(item.cover, item.summary, `https://en.wikipedia.org/wiki/${encodeURIComponent(item.wiki)}`, 'Live Wikipedia unavailable; showing local archive summary.');
  }
}

// Quiz Modal
function computeQuizResult() {
  let trackId = 'mcu';
  if (quizState.vibe === 'xmen') trackId = 'xmen';
  else if (quizState.vibe === 'spidey') trackId = 'spidey';
  else if (quizState.vibe === 'cosmic') trackId = 'cosmic';
  else if (quizState.vibe === 'current') trackId = 'current';
  else if (quizState.exp === 'new') trackId = 'beginner';
  else if (quizState.exp === 'all') trackId = 'all';

  let verdictMode = 'all';
  if (quizState.budget === 'quick') verdictMode = 'must';
  else if (quizState.budget === 'core') verdictMode = 'no-skip';

  const track = TRACKS.find((t) => t.id === trackId) || TRACKS[0];
  const firstId = track.ids ? track.ids[0] : 'm3';
  const firstItem = ROADMAP.find((r) => r.id === firstId) || ROADMAP[0];
  return { track, verdictMode, firstItem };
}

function renderQuiz() {
  const body = document.getElementById('quiz-body');
  if (!body) return;
  const rec = computeQuizResult();
  const optBtn = (group, val, label) =>
    `<button type="button" data-qgroup="${group}" data-qval="${val}" class="quiz-opt ${quizState[group] === val ? 'is-selected' : ''}">${label}</button>`;

  body.innerHTML = `
    <div class="quiz-q">
      <p class="quiz-q-title">1. How familiar are you with comics?</p>
      <div class="quiz-opts">
        ${optBtn('exp', 'new', 'Brand New Reader')}
        ${optBtn('exp', 'mcu', 'Watched the Movies')}
        ${optBtn('exp', 'casual', 'Read Some Runs')}
        ${optBtn('exp', 'all', 'Full History Buff')}
      </div>
    </div>
    <div class="quiz-q">
      <p class="quiz-q-title">2. What sounds most exciting right now?</p>
      <div class="quiz-opts">
        ${optBtn('vibe', 'events', 'Big Team Events')}
        ${optBtn('vibe', 'spidey', 'Street-Level & Noir')}
        ${optBtn('vibe', 'xmen', 'X-Men & Mutants')}
        ${optBtn('vibe', 'cosmic', 'Cosmic & Sci-Fi')}
        ${optBtn('vibe', 'current', 'Jump Into 2024–2026')}
      </div>
    </div>
    <div class="quiz-q">
      <p class="quiz-q-title">3. How much time do you want to spend?</p>
      <div class="quiz-opts">
        ${optBtn('budget', 'quick', 'Only Must-Reads')}
        ${optBtn('budget', 'core', 'Skip Filler')}
        ${optBtn('budget', 'deep', 'Everything in Track')}
      </div>
    </div>
    <div class="quiz-result">
      <h4>Recommended: ${escapeHtml(rec.track.label)}</h4>
      <p>Start at <strong>${escapeHtml(rec.firstItem.title)} (${escapeHtml(rec.firstItem.year)})</strong>. ${escapeHtml(rec.track.note)}</p>
      <button type="button" id="btn-apply-quiz" class="panel-btn panel-btn--primary">Start This Path →</button>
    </div>
  `;

  body.querySelectorAll('[data-qgroup]').forEach((btn) => {
    btn.addEventListener('click', () => {
      quizState[btn.getAttribute('data-qgroup')] = btn.getAttribute('data-qval');
      renderQuiz();
    });
  });

  document.getElementById('btn-apply-quiz')?.addEventListener('click', () => {
    state.trackId = rec.track.id;
    state.verdictMode = rec.verdictMode;
    state.eraFilter = 'all';
    state.statusFilter = 'all';
    const eraSel = document.getElementById('era-select');
    const stSel = document.getElementById('status-select');
    if (eraSel) eraSel.value = 'all';
    if (stSel) stSel.value = 'all';
    document.getElementById('verdict-pills')?.querySelectorAll('[data-verdict]').forEach((b) => {
      b.classList.toggle('is-active', b.getAttribute('data-verdict') === rec.verdictMode);
    });
    closeModal('quiz-modal');
    switchTab('roadmap');
    renderTracks();
    renderRoadmap();
    const target = document.getElementById(`milestone-${rec.firstItem.id}`);
    if (target) target.scrollIntoView({ behavior: a11y.reduceMotion ? 'auto' : 'smooth', block: 'center' });
    showToast(`Track set: ${rec.track.label}`);
  });
}

// Monthly Releases
function populateReleaseSelectors() {
  const mSel = document.getElementById('rel-month');
  const ySel = document.getElementById('rel-year');
  if (!mSel || !ySel) return;
  mSel.innerHTML = MONTHS.map((m, idx) => `<option value="${idx}">${m}</option>`).join('');
  const maxY = nowDate.getFullYear() + 1;
  const years = [];
  for (let y = maxY; y >= 2020; y--) years.push(`<option value="${y}">${y}</option>`);
  ySel.innerHTML = years.join('');
  mSel.value = String(state.relMonth);
  ySel.value = String(state.relYear);

  renderReleasePublisherPills();
}

function renderReleasePublisherPills() {
  const wrap = document.getElementById('rel-pub-pills');
  if (!wrap) return;
  const pubOptions = [
    { id: 'marvel', label: 'Marvel' },
    { id: 'dc', label: 'DC' },
    { id: 'image', label: 'Image' },
    { id: 'dark_horse', label: 'Dark Horse' },
  ];
  wrap.innerHTML = pubOptions.map((p) => PanelChip({
    label: p.label,
    selected: state.relPublishers.has(p.id),
    publisherId: p.id,
    attrs: { 'data-rel-pub': p.id },
  })).join('');

  wrap.querySelectorAll('[data-rel-pub]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const id = btn.getAttribute('data-rel-pub');
      if (state.relPublishers.has(id)) state.relPublishers.delete(id);
      else state.relPublishers.add(id);
      renderReleasePublisherPills();
      loadMonthlyReleases(false);
    });
  });
  syncReleaseFilterBadge();
}

function syncReleaseFilterBadge() {
  let activeCount = 0;
  if (state.relFormat !== 'all') activeCount++;
  activeCount += state.relPublishers.size;
  const badge = document.getElementById('rel-filter-badge');
  if (badge) {
    badge.textContent = String(activeCount);
    badge.classList.toggle('hidden', activeCount === 0);
  }
}

function renderReleasesGrid() {
  const grid = document.getElementById('releases-grid');
  const status = document.getElementById('rel-status');
  const moreWrap = document.getElementById('rel-more-wrap');
  const heading = document.getElementById('rel-heading');
  if (!grid || !status || !moreWrap || !heading) return;

  const monthName = MONTHS[state.relMonth];
  heading.textContent = `${monthName} ${state.relYear} Pull List`;
  syncReleaseFilterBadge();

  if (state.releasesLoading && !state.relItems.length) {
    status.textContent = `Loading ${monthName} ${state.relYear}...`;
    grid.innerHTML = PanelSkeleton({ variant: 'cover', count: 12 });
    moreWrap.classList.add('hidden');
    return;
  }

  if (state.releasesError && !state.relItems.length) {
    status.textContent = 'Pull list: offline';
    grid.innerHTML = `
      <div style="grid-column:1 / -1;">
        ${PanelErrorState({
          title: 'Could not reach comic database',
          message: state.releasesError,
          retryLabel: 'Retry',
          retryAttrs: { id: 'btn-rel-retry' },
        })}
      </div>
    `;
    document.getElementById('btn-rel-retry')?.addEventListener('click', () => loadMonthlyReleases(false));
    moreWrap.classList.add('hidden');
    return;
  }

  const q = state.relFilter.trim().toLowerCase();
  const list = state.relItems.filter((it) => {
    const isCol = /\b(TPB|HC|Omnibus|Epic Collection|Compendium)\b/i.test(it.title);
    if (state.relFormat === 'single' && isCol) return false;
    if (state.relFormat === 'collection' && !isCol) return false;
    if (q && !it.title.toLowerCase().includes(q)) return false;
    return true;
  });

  status.innerHTML = `Pull list: <strong>${list.length}</strong> title${list.length === 1 ? '' : 's'}`;

  if (!list.length) {
    grid.innerHTML = `
      <div style="grid-column: 1 / -1;">
        ${PanelEmptyState({
          title: `No releases matched for ${monthName} ${state.relYear}`,
          message: 'Switch type/publisher filters or try another month.',
          primaryLabel: 'Jump to Today',
          primaryAttrs: { id: 'btn-rel-empty-today' },
        })}
      </div>
    `;
    document.getElementById('btn-rel-empty-today')?.addEventListener('click', () => document.getElementById('btn-rel-today')?.click());
  } else {
    grid.innerHTML = list.map((it, idx) => {
      const isCollection = /\b(TPB|HC|Omnibus|Epic Collection|Compendium)\b/i.test(it.title);
      return PanelCoverCard({
        title: it.title,
        coverUrl: it.thumb,
        badgeText: isCollection ? 'Collection' : 'Single',
        publisherId: it.publisherId,
        attrs: { 'data-open-rel-idx': idx, 'data-grid-card': '1' },
      });
    }).join('');

    grid.querySelectorAll('[data-open-rel-idx]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const item = list[parseInt(btn.getAttribute('data-open-rel-idx'), 10)];
        if (item) openIssueDetailModal(item.title, item.thumb, item.url, null, item.publisherId);
      });
    });
  }

  moreWrap.classList.toggle('hidden', !(state.relContinue && !q));
}

function releaseCategoryForPub(pub, y, mName) {
  if (pub === 'marvel') return { host: 'marvel.fandom.com', cats: [`Category:${y},_${mName}_Cover_Date`] };
  if (pub === 'dc') return { host: 'dc.fandom.com', cats: [`Category:${y},_${mName}`, `Category:${y},_${mName}_(Publication)`] };
  if (pub === 'image') return { host: 'imagecomics.fandom.com', cats: [`Category:${y},_${mName}_Cover_Date`, `Category:${y},_${mName}`] };
  if (pub === 'dark_horse') return { host: 'darkhorse.fandom.com', cats: [`Category:${y},_${mName}`] };
  return null;
}

async function fetchPubReleases(pub, y, mName, limit, continueToken) {
  const spec = releaseCategoryForPub(pub, y, mName);
  if (!spec) return { items: [], next: null };
  for (const cat of spec.cats) {
    let url = `https://${spec.host}/api.php?action=query&generator=categorymembers&gcmtitle=${encodeURIComponent(cat)}&gcmnamespace=0&gcmlimit=${limit}&prop=pageimages|info&piprop=thumbnail&pithumbsize=360&inprop=url&format=json&origin=*`;
    if (continueToken) url += `&gcmcontinue=${encodeURIComponent(continueToken)}`;
    const res = await fetch(url).catch(() => null);
    if (!res || !res.ok) continue;
    const data = await res.json();
    const rawPages = Object.values((data.query && data.query.pages) || {})
      .sort((a, b) => a.title.localeCompare(b.title))
      .map((p) => ({
        title: p.title,
        thumb: toFullQualityCoverUrl(p.thumbnail && p.thumbnail.source, 360),
        url: p.fullurl || `https://${spec.host}/wiki/${encodeURIComponent(p.title.replace(/ /g, '_'))}`,
        publisherId: pub,
      }));
    if (!rawPages.length) continue;
    if (spec.host === 'marvel.fandom.com') {
      const officialCovers = await fetchBatchOfficialCovers(rawPages.map((p) => p.title));
      rawPages.forEach((p) => { p.thumb = officialCovers.get(p.title) || p.thumb; });
    }
    return {
      items: rawPages,
      next: (data.continue && data.continue.gcmcontinue) ? data.continue.gcmcontinue : null,
    };
  }
  return { items: [], next: null };
}

async function loadMonthlyReleases(append) {
  const monthName = MONTHS[state.relMonth];
  if (!append) {
    state.relItems = [];
    state.relContinue = null;
    state.releasesError = null;
    state.releasesLoading = true;
    renderReleasesGrid();
  }

  try {
    const selectedPubs = Array.from(state.relPublishers).filter((p) => !!releaseCategoryForPub(p, state.relYear, monthName));
    const favs = (userProfile.favoritePublishers || []).filter((p) => !!releaseCategoryForPub(p, state.relYear, monthName));
    const pubs = selectedPubs.length ? selectedPubs : (favs.length ? favs : ['marvel']);

    if (pubs.length === 1) {
      const res = await fetchPubReleases(pubs[0], state.relYear, monthName, 24, append ? state.relContinue : null);
      state.relItems = append ? state.relItems.concat(res.items) : res.items;
      state.relContinue = res.next;
    } else {
      const perPub = Math.max(8, Math.floor(24 / pubs.length));
      const batches = await Promise.all(pubs.map((p) => fetchPubReleases(p, state.relYear, monthName, perPub, null).catch(() => null)));
      if (batches.every((b) => b === null)) throw new Error('Network error reaching comic databases.');
      const validBatches = batches.filter(Boolean);
      const interleaved = [];
      const maxLen = Math.max(0, ...validBatches.map((b) => b.items.length));
      for (let i = 0; i < maxLen; i++) {
        validBatches.forEach((b) => { if (i < b.items.length) interleaved.push(b.items[i]); });
      }
      state.relItems = interleaved;
      state.relContinue = null;
    }
    state.releasesLoaded = true;
    state.releasesError = null;
  } catch (err) {
    state.releasesError = err?.message || 'Could not reach live pull list feed.';
  } finally {
    state.releasesLoading = false;
    renderReleasesGrid();
  }
}

// Search Screen (Debounced 300ms + Source Dropdown + Strictly Filtered Explore Grid)
function renderSuggestedChips() {
  const wrap = document.getElementById('suggested-chips');
  if (!wrap) return;
  wrap.innerHTML = suggestedQueries.map((q) =>
    `<button type="button" data-quick="${escapeHtml(q)}" class="quick-chip">${escapeHtml(q)}</button>`
  ).join('');
  wrap.querySelectorAll('[data-quick]').forEach((chip) => {
    chip.addEventListener('click', () => runLiveSearch(chip.getAttribute('data-quick')));
  });
}

function setLiveSource(source) {
  state.liveSource = source || 'fandom';
  const sel = document.getElementById('live-source-select');
  if (sel && sel.value !== state.liveSource) sel.value = state.liveSource;
  renderSearchDiscover();
}

function getExploreRunsForSource(source) {
  const map = {
    fandom: 'marvel',
    dc: 'dc',
    image: 'image',
    dark_horse: 'dark_horse',
  };
  const pub = map[source];
  if (!pub) return FEATURED_COMIC_RUNS.slice(0, 12);
  return FEATURED_COMIC_RUNS.filter((r) => r.publisherId === pub);
}

function renderSearchDiscover() {
  const recWrap = document.getElementById('recent-searches-wrap');
  if (recWrap) {
    if (recentSearches.length) {
      recWrap.classList.remove('hidden');
      recWrap.innerHTML = `
        <div class="panel-section-header" style="margin-bottom:8px;">
          <h3 class="panel-section-title">Recent Searches</h3>
          <button type="button" id="btn-clear-recent" class="panel-section-action">Clear All</button>
        </div>
        <div style="display:flex;flex-wrap:wrap;gap:6px;">
          ${recentSearches.map((r) => `<button type="button" data-rec-q="${escapeHtml(r)}" class="quick-chip">${escapeHtml(r)}</button>`).join('')}
        </div>
      `;
      recWrap.querySelectorAll('[data-rec-q]').forEach((btn) => {
        btn.addEventListener('click', () => runLiveSearch(btn.getAttribute('data-rec-q')));
      });
      document.getElementById('btn-clear-recent')?.addEventListener('click', () => {
        recentSearches = store.clearRecentSearches();
        renderSearchDiscover();
      });
    } else {
      recWrap.classList.add('hidden');
      recWrap.innerHTML = '';
    }
  }

  const expWrap = document.getElementById('explore-runs-wrap');
  const resEl = document.getElementById('live-results');
  const queryVal = document.getElementById('live-query-input')?.value.trim() || '';
  const hasResults = resEl && resEl.children.length > 0 && queryVal.length > 0;
  if (expWrap) {
    if (hasResults) {
      expWrap.classList.add('hidden');
    } else {
      expWrap.classList.remove('hidden');
      const explore = getExploreRunsForSource(state.liveSource);
      const sourceNames = {
        fandom: 'Marvel',
        dc: 'DC Comics',
        image: 'Image Comics',
        dark_horse: 'Dark Horse',
        wiki: 'All Publishers',
      };
      expWrap.innerHTML = `
        ${PanelSectionHeader({
          title: `Explore Iconic Runs · ${sourceNames[state.liveSource] || 'Comics'}`,
        })}
        <div class="cover-grid" data-grid-nav="search-explore" style="margin-top:12px;">
          ${explore.map((r) => PanelCoverCard({
            title: r.title,
            coverUrl: r.coverUrl,
            subtitle: r.year,
            publisherId: r.publisherId,
            badgeText: r.year,
            attrs: { 'data-explore-run': r.id, 'data-grid-card': '1' },
          })).join('')}
        </div>
      `;
      expWrap.querySelectorAll('[data-explore-run]').forEach((btn) => {
        btn.addEventListener('click', () => {
          const run = FEATURED_COMIC_RUNS.find((x) => x.id === btn.getAttribute('data-explore-run'));
          if (run) openIssueDetailModal(run.wikiQuery, run.coverUrl, null, null, run.publisherId, run.links || null, run.year || null);
        });
      });
    }
  }
}

async function runLiveSearch(query) {
  const out = document.getElementById('live-results');
  const inputEl = document.getElementById('live-query-input');
  const clearBtn = document.getElementById('btn-clear-live-search');
  if (!out || !inputEl) return;

  const q = String(query || '').trim();
  inputEl.value = q;
  if (clearBtn) clearBtn.classList.toggle('hidden', !q);

  if (!q) {
    out.innerHTML = '';
    renderSearchDiscover();
    return;
  }

  recentSearches = store.addRecentSearch(q);
  renderSearchDiscover();

  const sourceLabels = {
    fandom: 'Marvel Database',
    dc: 'DC Database',
    image: 'Image Comics Wiki',
    dark_horse: 'Dark Horse Wiki',
    wiki: 'Wikipedia',
  };
  const sourceLabel = sourceLabels[state.liveSource] || 'Marvel Database';
  out.innerHTML = PanelSkeleton({ variant: 'row', count: 6 });
  document.getElementById('explore-runs-wrap')?.classList.add('hidden');

  try {
    let items = [];
    if (state.liveSource !== 'wiki') {
      const hostMap = {
        fandom: { host: 'marvel.fandom.com', name: 'Marvel DB', pub: 'marvel' },
        dc: { host: 'dc.fandom.com', name: 'DC DB', pub: 'dc' },
        image: { host: 'imagecomics.fandom.com', name: 'Image Wiki', pub: 'image' },
        dark_horse: { host: 'darkhorse.fandom.com', name: 'Dark Horse Wiki', pub: 'dark_horse' },
      };
      const spec = hostMap[state.liveSource] || hostMap.fandom;
      const imgUrl = `https://${spec.host}/api.php?action=query&generator=search&gsrsearch=${encodeURIComponent(q)}&gsrnamespace=0&gsrlimit=10&prop=pageimages|info&piprop=thumbnail&pithumbsize=360&inprop=url&format=json&origin=*`;
      const snipUrl = `https://${spec.host}/api.php?action=query&list=search&srsearch=${encodeURIComponent(q)}&srnamespace=0&srlimit=10&format=json&origin=*`;
      const [r1, r2] = await Promise.all([fetch(imgUrl), fetch(snipUrl)]);
      if (!r1.ok) throw new Error(`HTTP ${r1.status}`);
      const [d1, d2] = await Promise.all([r1.json(), r2.ok ? r2.json() : Promise.resolve({})]);
      const snippets = new Map(((d2.query && d2.query.search) || []).map((s) => [s.pageid, stripHtml(s.snippet)]));
      const rawItems = Object.values((d1.query && d1.query.pages) || {})
        .sort((a, b) => (a.index || 99) - (b.index || 99))
        .map((p) => ({
          title: p.title,
          thumb: toFullQualityCoverUrl(p.thumbnail && p.thumbnail.source, 360),
          extract: snippets.get(p.pageid) || `${spec.name} entry.`,
          url: p.fullurl || `https://${spec.host}/wiki/${encodeURIComponent(p.title.replace(/ /g, '_'))}`,
          sourceName: spec.name,
          publisherId: spec.pub,
        }));
      if (state.liveSource === 'fandom') {
        const officialCovers = await fetchBatchOfficialCovers(rawItems.map((it) => it.title));
        items = rawItems.map((it) => ({ ...it, thumb: officialCovers.get(it.title) || it.thumb }));
      } else {
        items = rawItems;
      }
    } else {
      const searchUrl = `https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${encodeURIComponent(q)}&gsrlimit=8&prop=extracts|pageimages|info&piprop=original|thumbnail&pithumbsize=800&inprop=url&exintro=1&explaintext=1&exchars=260&pilicense=any&format=json&origin=*`;
      const res = await fetch(searchUrl);
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const data = await res.json();
      items = Object.values((data.query && data.query.pages) || {})
        .sort((a, b) => (a.index || 99) - (b.index || 99))
        .map((p) => ({
          title: p.title,
          thumb: (p.original && p.original.source) || (p.thumbnail && p.thumbnail.source) || null,
          extract: p.extract || 'No summary snippet available.',
          url: p.fullurl,
          sourceName: 'Wikipedia',
        }));
    }

    if (!items.length) {
      out.innerHTML = `
        <div style="grid-column:1 / -1;">
          ${PanelEmptyState({
            title: `No results for "${q}"`,
            message: `No matches found in ${sourceLabel}. Try switching the source dropdown or adjusting your query.`,
            primaryLabel: 'Clear Search',
            primaryAttrs: { id: 'btn-search-nores-clear' },
          })}
        </div>
      `;
      document.getElementById('btn-search-nores-clear')?.addEventListener('click', () => runLiveSearch(''));
      return;
    }

    out.innerHTML = items.map((p, idx) => `
      <article class="lookup-card">
        <div class="lookup-poster">
          ${p.thumb
            ? `<img src="${escapeHtml(toFullQualityCoverUrl(p.thumb, 360))}" alt="${escapeHtml(p.title)}" loading="lazy" referrerpolicy="no-referrer" decoding="async" />`
            : `<div class="cover-fallback"><span class="cover-fallback-badge">${escapeHtml(p.sourceName)}</span><span class="cover-fallback-title">${escapeHtml(p.title)}</span></div>`}
        </div>
        <div class="lookup-body">
          <h3 class="lookup-title">${escapeHtml(p.title)}</h3>
          <p class="lookup-snippet">${escapeHtml(p.extract)}</p>
          <div class="release-links">
            ${p.sourceName !== 'Wikipedia' ? `<button type="button" class="release-action-chip" data-open-lookup-idx="${idx}">Details</button>` : ''}
            <a href="${escapeHtml(p.url)}" target="_blank" rel="noopener noreferrer" class="release-action-chip">${escapeHtml(p.sourceName)} ↗</a>
          </div>
        </div>
      </article>
    `).join('');

    out.querySelectorAll('[data-open-lookup-idx]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const item = items[parseInt(btn.getAttribute('data-open-lookup-idx'), 10)];
        if (item) openIssueDetailModal(item.title, item.thumb, item.url, null, item.publisherId);
      });
    });
  } catch (err) {
    out.innerHTML = `
      <div style="grid-column:1 / -1;">
        ${PanelErrorState({
          title: `Could not reach ${sourceLabel}`,
          message: err?.message || 'Check your connection and retry.',
          retryLabel: 'Retry',
          retryAttrs: { id: 'btn-search-retry' },
        })}
      </div>
    `;
    document.getElementById('btn-search-retry')?.addEventListener('click', () => runLiveSearch(q));
  }
}

// Library Content-First Enhancements (preserving reader.js hooks)
function syncLibraryEnhancements() {
  const history = store.getReaderHistory();
  const total = history.length;
  const finished = history.filter((h) => h.totalPages > 0 && h.currentPage >= h.totalPages - 1).length;
  const reading = history.filter((h) => h.currentPage > 0 && !(h.totalPages > 0 && h.currentPage >= h.totalPages - 1)).length;

  const tEl = document.getElementById('lib-stat-total');
  const rEl = document.getElementById('lib-stat-reading');
  const fEl = document.getElementById('lib-stat-finished');
  if (tEl) tEl.textContent = String(total);
  if (rEl) rEl.textContent = String(reading);
  if (fEl) fEl.textContent = String(finished);

  const contSlot = document.getElementById('lib-continue-card');
  if (contSlot) {
    const latest = history.find((h) => !(h.totalPages > 0 && h.currentPage >= h.totalPages - 1));
    if (!latest) {
      contSlot.innerHTML = '';
    } else {
      const pct = latest.totalPages > 0 ? Math.round(((latest.currentPage + 1) / latest.totalPages) * 100) : 0;
      contSlot.innerHTML = `
        <div class="continue-hero-card" style="margin-bottom:14px;">
          <div class="continue-thumb">${escapeHtml(latest.format || 'CBZ')}</div>
          <div class="continue-body">
            <span class="next-guide-kicker">Continue Reading</span>
            <h3 class="continue-title">${escapeHtml(latest.title)}</h3>
            <div class="continue-meta">${latest.totalPages ? `Page ${latest.currentPage + 1} / ${latest.totalPages} (${pct}%)` : 'Ready to resume'}</div>
            ${latest.totalPages ? `<div class="progress-track"><div class="progress-fill" style="width:${pct}%"></div></div>` : ''}
          </div>
          <button type="button" class="panel-btn panel-btn--primary" id="btn-lib-continue-open">Resume</button>
        </div>
      `;
      document.getElementById('btn-lib-continue-open')?.addEventListener('click', () => {
        const matchBtn = document.querySelector(`#reader-history-list [data-reader-open="${CSS.escape(latest.id)}"]`);
        if (matchBtn) matchBtn.click();
        else document.getElementById('reader-file-input')?.click();
      });
    }
  }

  const listEl = document.getElementById('reader-history-list');
  if (listEl) {
    listEl.classList.toggle('is-grid', state.libLayout === 'grid');
  }
}

// Settings & Sync
async function buildFullSyncJson() {
  const payload = buildSyncPayload(store);
  if (window.PanelReader && typeof window.PanelReader.getShortcuts === 'function') {
    const sc = window.PanelReader.getShortcuts();
    if (sc && typeof sc === 'object' && Object.keys(sc).length) {
      payload.shortcuts = sc;
    }
  }
  if (typeof window !== 'undefined' && window.__TAURI_INTERNALS__ && window.__TAURI__?.core?.invoke) {
    try {
      const desk = await window.__TAURI__.core.invoke('sync_export_library_state');
      if (desk && typeof desk === 'object') {
        if (Array.isArray(desk.comic_progress) && desk.comic_progress.length) {
          const byKey = new Map((payload.comicProgress || []).map((c) => [c.key, c]));
          for (const dc of desk.comic_progress) {
            const key = dc.key || (dc.filename && dc.file_size ? `${dc.filename}::${dc.file_size}` : dc.filename) || dc.title;
            byKey.set(key, {
              key,
              id: key,
              filename: dc.filename || null,
              title: dc.title || dc.filename || key,
              series: dc.series || null,
              issue_num: dc.issue_num != null ? String(dc.issue_num) : null,
              format: (dc.filename?.split('.').pop() || 'CBZ').toUpperCase(),
              currentPage: dc.current_page || 0,
              totalPages: dc.page_count || 0,
              savedZoom: dc.saved_zoom || 1,
              readStatus: dc.read_status || 'unread',
              isFavorite: !!dc.is_favorite,
              tags: Array.isArray(dc.tags) ? dc.tags : [],
              bookmarks: Array.isArray(dc.bookmarks) ? dc.bookmarks : [],
              lastOpenedAt: dc.last_opened_at || 0,
            });
          }
          payload.comicProgress = Array.from(byKey.values());
        }
        if (Array.isArray(desk.favorites) && desk.favorites.length) {
          payload.favorites = Array.from(new Set([...(payload.favorites || []), ...desk.favorites])).sort();
        }
        if (desk.tags && typeof desk.tags === 'object') {
          payload.tags = { ...(payload.tags || {}), ...desk.tags };
        }
        if (Array.isArray(desk.custom_lists) && desk.custom_lists.length) {
          const existingNames = new Set((payload.customLists || []).map((l) => l.name.toLowerCase()));
          const mergedLists = [...(payload.customLists || [])];
          for (const dl of desk.custom_lists) {
            if (!dl?.name || existingNames.has(dl.name.toLowerCase())) continue;
            mergedLists.push({
              id: `desk_${dl.name.toLowerCase().replace(/[^a-z0-9]+/g, '_')}`,
              name: dl.name,
              note: dl.description || '',
              items: Array.isArray(dl.items) ? dl.items : [],
              createdAt: Date.now(),
            });
          }
          payload.customLists = mergedLists;
        }
        if (Array.isArray(desk.series_prefs) && desk.series_prefs.length) {
          payload.seriesPrefs = desk.series_prefs;
        }
      }
    } catch {}
  }
  return JSON.stringify(payload, null, 2);
}

function refreshExportTextarea() {
  const ta = document.getElementById('export-textarea');
  if (!ta) return;
  ta.value = exportSyncPayload(store, { pretty: true });
  if (typeof window !== 'undefined' && window.__TAURI_INTERNALS__) {
    buildFullSyncJson().then((full) => {
      if (ta && document.activeElement !== ta) ta.value = full;
    }).catch(() => {});
  }
}

function renderStorageSettings() {
  const el = document.getElementById('settings-storage-usage');
  if (!el) return;
  let bytes = 0;
  try {
    for (let i = 0; i < localStorage.length; i++) {
      const k = localStorage.key(i);
      const v = localStorage.getItem(k) || '';
      bytes += (k.length + v.length) * 2;
    }
  } catch {}
  const kb = (bytes / 1024).toFixed(1);
  el.textContent = `${kb} KB stored locally · ${issueDetailCache.size} cached wiki entries`;
  const sub = document.getElementById('settings-hub-storage-sub');
  if (sub) sub.textContent = `${kb} KB local storage · Folder & metadata cache`;
}

function renderSourcesSettings() {
  const listEl = document.getElementById('sources-list');
  if (listEl) {
    if (!comicSources.length) {
      listEl.innerHTML = PanelEmptyState({
        title: 'No custom sources configured',
        message: 'Panel includes zero hardcoded download sites. Add your own personal library server or OPDS URL template below.',
        primaryLabel: 'How to add a source',
        primaryAttrs: { id: 'btn-sources-empty-help' },
      });
      document.getElementById('btn-sources-empty-help')?.addEventListener('click', () => openModal('source-help-modal'));
    } else {
      listEl.innerHTML = comicSources.map((s) => `
        <div class="source-item">
          <div class="source-item-info">
            <div class="source-item-title">
              <span>${escapeHtml(s.name)}</span>
              <span class="source-badge ${s.isDirectDownload ? 'is-dl' : ''}">${s.builtIn ? 'Default' : (s.isDirectDownload ? 'Direct File' : 'Web Template')}</span>
            </div>
            <div class="source-item-url">${escapeHtml(s.urlTemplate)}</div>
          </div>
          <div class="source-item-controls">
            <label class="inline-check-label">
              <input type="checkbox" class="a11y-check" data-toggle-source="${escapeHtml(s.id)}" ${s.enabled ? 'checked' : ''} />
              <span>Enabled</span>
            </label>
            ${s.builtIn ? '' : `<button type="button" class="btn-danger" style="min-height:32px;padding:4px 10px;" data-delete-source="${escapeHtml(s.id)}">Remove</button>`}
          </div>
        </div>
      `).join('');

      listEl.querySelectorAll('[data-toggle-source]').forEach((chk) => {
        chk.addEventListener('change', () => {
          const id = chk.getAttribute('data-toggle-source');
          comicSources = comicSources.map((s) => (s.id === id ? { ...s, enabled: chk.checked } : s));
          saveSources();
          showToast('Sources updated');
        });
      });

      listEl.querySelectorAll('[data-delete-source]').forEach((btn) => {
        btn.addEventListener('click', () => {
          const id = btn.getAttribute('data-delete-source');
          comicSources = comicSources.filter((s) => s.id !== id);
          saveSources();
          renderSourcesSettings();
          refreshExportTextarea();
          showToast('Custom source removed');
        });
      });
    }
  }

  const dbListEl = document.getElementById('db-sources-list');
  if (dbListEl) {
    dbListEl.innerHTML = dbSources.map((s) => `
      <div class="source-item">
        <div class="source-item-info">
          <div class="source-item-title">
            <span>${escapeHtml(s.name)}</span>
            <span class="source-badge">Reference</span>
          </div>
          <div class="source-item-url">${escapeHtml(s.urlTemplate)}</div>
        </div>
        <div class="source-item-controls">
          <label class="inline-check-label">
            <input type="checkbox" class="a11y-check" data-toggle-db-source="${escapeHtml(s.id)}" ${s.enabled ? 'checked' : ''} />
            <span>Enabled</span>
          </label>
        </div>
      </div>
    `).join('');
    dbListEl.querySelectorAll('[data-toggle-db-source]').forEach((chk) => {
      chk.addEventListener('change', () => {
        const id = chk.getAttribute('data-toggle-db-source');
        dbSources = dbSources.map((s) => (s.id === id ? { ...s, enabled: chk.checked } : s));
        saveDbSources();
        showToast('Reference databases updated');
      });
    });
  }
}

const SETTINGS_TITLES = {
  hub: 'Settings',
  profile: 'Profile & Avatar',
  appearance: 'Appearance',
  reading: 'Reading & Accessibility',
  storage: 'Library & Storage',
  sources: 'Sources & Databases',
  data: 'Data & Sync',
  desktop: 'Desktop & System Tray',
  updates: 'Updates',
  about: 'About Panel',
};

function renderSettingsProfilePane() {
  const av = document.getElementById('settings-profile-avatar');
  if (av) av.src = getAvatarUrl();
  const hubAv = document.getElementById('settings-hub-avatar');
  if (hubAv) hubAv.src = getAvatarUrl();
  const hubName = document.getElementById('settings-hub-name');
  if (hubName) hubName.textContent = userProfile.displayName || 'Reader';
  const hubPubSub = document.getElementById('settings-hub-pub-sub');
  if (hubPubSub) hubPubSub.textContent = `${(userProfile.favoritePublishers || []).length} favorite publishers · Edit profile & avatar`;
  const rmBtn = document.getElementById('btn-remove-avatar');
  if (rmBtn) rmBtn.classList.toggle('hidden', !userProfile.customAvatarData);
  const nameIn = document.getElementById('profile-name-input');
  if (nameIn && nameIn.value !== userProfile.displayName) nameIn.value = userProfile.displayName || '';

  const avGrid = document.getElementById('settings-avatar-grid');
  if (avGrid) {
    avGrid.innerHTML = AVATAR_PRESETS.map((p) => {
      const sel = !userProfile.customAvatarData && userProfile.avatarPresetId === p.id;
      return `
        <button type="button" data-pick-avatar="${escapeHtml(p.id)}" class="avatar-option ${sel ? 'is-selected' : ''}">
          <img src="${escapeHtml(p.imageUrl)}" alt="${escapeHtml(p.label)}" />
          <span>${escapeHtml(p.label)}</span>
        </button>
      `;
    }).join('');
    avGrid.querySelectorAll('[data-pick-avatar]').forEach((btn) => {
      btn.addEventListener('click', () => {
        userProfile.avatarPresetId = btn.getAttribute('data-pick-avatar');
        userProfile.customAvatarData = null;
        saveUserProfile();
        renderHeaderAvatar();
        renderSettingsProfilePane();
      });
    });
  }

  const pubGrid = document.getElementById('settings-fav-pubs');
  if (pubGrid) {
    const favs = new Set(userProfile.favoritePublishers || []);
    pubGrid.innerHTML = COMIC_PUBLISHERS.map((p) => `
      <button type="button" data-toggle-fav-pub="${escapeHtml(p.id)}" class="pub-select-card ${favs.has(p.id) ? 'is-selected' : ''}">
        <span class="pub-dot" style="background:${escapeHtml(p.accentHex)};"></span>
        <span style="font-size:13px;font-weight:600;">${escapeHtml(p.name)}</span>
      </button>
    `).join('');
    pubGrid.querySelectorAll('[data-toggle-fav-pub]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const id = btn.getAttribute('data-toggle-fav-pub');
        const cur = new Set(userProfile.favoritePublishers || []);
        if (cur.has(id) && cur.size > 1) cur.delete(id);
        else cur.add(id);
        userProfile.favoritePublishers = Array.from(cur);
        saveUserProfile();
        renderSettingsProfilePane();
        if (state.tab === 'home') renderHome();
      });
    });
  }
}

function openSettingsPage(pageId) {
  state.settingsPage = pageId || 'hub';
  const titleEl = document.getElementById('settings-page-title');
  if (titleEl) titleEl.textContent = SETTINGS_TITLES[state.settingsPage] || 'Settings';
  const panes = {
    hub: document.getElementById('settings-hub'),
    profile: document.getElementById('settings-pane-profile'),
    appearance: document.getElementById('settings-pane-appearance'),
    reading: document.getElementById('settings-pane-reading'),
    storage: document.getElementById('settings-pane-storage'),
    sources: document.getElementById('settings-pane-sources'),
    data: document.getElementById('settings-pane-data'),
    desktop: document.getElementById('settings-pane-desktop'),
    updates: document.getElementById('settings-pane-updates'),
    about: document.getElementById('settings-pane-about'),
  };
  Object.keys(panes).forEach((k) => {
    if (panes[k]) panes[k].classList.toggle('hidden', k !== state.settingsPage);
  });
  const aboutVerEl = document.getElementById('about-version-label');
  if (aboutVerEl) {
    aboutVerEl.textContent = isDesktopApp()
      ? 'Version 0.3.2 Preview · Windows Desktop Reader & Library'
      : 'Version 1.0.0 · Comic browser, downloader, and reader';
  }
  const aboutSub = document.getElementById('settings-hub-about-sub');
  if (aboutSub) {
    aboutSub.textContent = isDesktopApp()
      ? 'v0.3.2 Preview · Android, Web & GitHub'
      : 'v1.0.0 · Download Windows & Android, GitHub';
  }
  const appSub = document.getElementById('settings-hub-app-sub');
  if (appSub) appSub.textContent = `${themeMode} · ${accentTheme}${amoledDark ? ' · AMOLED' : ''}`;
  const readSub = document.getElementById('settings-hub-read-sub');
  if (readSub) {
    const pct = a11y.fontScale === 'xl' ? '130%' : (a11y.fontScale === 'lg' ? '115%' : '100%');
    readSub.textContent = `Text ${pct}${a11y.highContrast ? ' · High contrast' : ''}`;
  }
  renderStorageSettings();
  if (window.PanelDesktop && typeof window.PanelDesktop.syncDesktopCacheSettings === 'function' && state.settingsPage === 'storage') {
    window.PanelDesktop.syncDesktopCacheSettings();
  }
}

function renderSettings() {
  syncThemeControls();
  applyAccent();
  document.querySelectorAll('[data-default-view]').forEach((b) => {
    b.classList.toggle('is-active', b.getAttribute('data-default-view') === defaultViewMode);
  });
  renderSettingsProfilePane();
  renderSourcesSettings();
  renderStorageSettings();
  renderReaderPrefsSettings();
  renderReaderShortcutsSettings();
  refreshExportTextarea();
  openSettingsPage(state.settingsPage || 'hub');
}

function renderReaderPrefsSettings() {
  const prefs = store.getReaderPrefs();
  const modeSel = document.getElementById('settings-reader-mode');
  const fitSel = document.getElementById('settings-reader-fit');
  const bgSel = document.getElementById('settings-reader-bg');
  if (modeSel) modeSel.value = prefs.mode || 'ltr';
  if (fitSel) fitSel.value = prefs.fit || 'fit-width';
  if (bgSel) bgSel.value = prefs.bg || 'black';
}

['settings-reader-mode', 'settings-reader-fit', 'settings-reader-bg'].forEach((id) => {
  document.getElementById(id)?.addEventListener('change', () => {
    const mode = document.getElementById('settings-reader-mode')?.value || 'ltr';
    const fit = document.getElementById('settings-reader-fit')?.value || 'fit-width';
    const bg = document.getElementById('settings-reader-bg')?.value || 'black';
    store.setReaderPrefs({ mode, fit, bg });
    showToast('Default reader preferences saved');
  });
});

const DEFAULT_READER_SHORTCUTS = {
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
};

const SHORTCUT_LABELS = {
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
};

function getReaderShortcutsMap() {
  if (window.PanelReader && typeof window.PanelReader.getShortcuts === 'function') {
    return { ...DEFAULT_READER_SHORTCUTS, ...window.PanelReader.getShortcuts() };
  }
  try {
    const raw = JSON.parse(localStorage.getItem('panel_reader_shortcuts_v1') || '{}');
    if (raw && typeof raw === 'object') return { ...DEFAULT_READER_SHORTCUTS, ...raw };
  } catch {}
  return { ...DEFAULT_READER_SHORTCUTS };
}

function saveReaderShortcutsMap(map) {
  if (window.PanelReader && typeof window.PanelReader.setShortcuts === 'function') {
    window.PanelReader.setShortcuts(map);
  } else {
    try { localStorage.setItem('panel_reader_shortcuts_v1', JSON.stringify(map)); } catch {}
  }
}

let listeningShortcutAction = null;

function renderReaderShortcutsSettings() {
  const wrap = document.getElementById('reader-shortcuts-settings');
  if (!wrap) return;
  const shortcuts = getReaderShortcutsMap();
  wrap.innerHTML = Object.keys(DEFAULT_READER_SHORTCUTS).map((act) => {
    const isListening = listeningShortcutAction === act;
    return `
      <div class="shortcut-row">
        <span class="a11y-label" style="font-size:13px;">${escapeHtml(SHORTCUT_LABELS[act] || act)}</span>
        <button type="button" class="shortcut-key-btn ${isListening ? 'is-listening' : ''}" data-rebind-shortcut="${escapeHtml(act)}">
          ${escapeHtml(isListening ? 'Press key...' : (shortcuts[act] === ' ' ? 'Space' : (shortcuts[act] || 'Unbound')))}
        </button>
      </div>
    `;
  }).join('');

  wrap.querySelectorAll('[data-rebind-shortcut]').forEach((btn) => {
    btn.addEventListener('click', () => {
      listeningShortcutAction = btn.getAttribute('data-rebind-shortcut');
      renderReaderShortcutsSettings();
    });
  });
}

document.getElementById('btn-reset-reader-shortcuts')?.addEventListener('click', () => {
  listeningShortcutAction = null;
  if (window.PanelReader && typeof window.PanelReader.resetShortcuts === 'function') {
    window.PanelReader.resetShortcuts();
  } else {
    try { localStorage.removeItem('panel_reader_shortcuts_v1'); } catch {}
  }
  renderReaderShortcutsSettings();
  showToast('Reader shortcuts reset to defaults');
});

document.addEventListener('keydown', (e) => {
  if (!listeningShortcutAction) return;
  e.preventDefault();
  e.stopPropagation();
  if (e.key === 'Escape') {
    listeningShortcutAction = null;
    renderReaderShortcutsSettings();
    return;
  }
  if (['Shift', 'Control', 'Alt', 'Meta'].includes(e.key)) return;
  const map = getReaderShortcutsMap();
  map[listeningShortcutAction] = e.key.length === 1 ? e.key.toLowerCase() : e.key;
  saveReaderShortcutsMap(map);
  listeningShortcutAction = null;
  renderReaderShortcutsSettings();
  showToast('Shortcut updated', 'success');
}, true);

function openOnboarding() {
  let step = 0;
  let pickedFolderText = '';
  let importStatusText = '';
  const modal = document.getElementById('onboarding-modal');
  const dotsEl = document.getElementById('onb-dots');
  const bodyEl = document.getElementById('onb-body');
  const backBtn = document.getElementById('btn-onb-back');
  const nextBtn = document.getElementById('btn-onb-next');
  const skipBtn = document.getElementById('btn-onb-skip');
  if (!modal || !bodyEl) return;

  const isDesktop = typeof window !== 'undefined' && !!window.__TAURI_INTERNALS__ && !!window.__TAURI__?.core?.invoke;

  const onKeyDown = (e) => {
    if (e.key === 'Escape' && !modal.classList.contains('hidden')) {
      e.preventDefault();
      finish();
    }
  };

  const finish = () => {
    window.removeEventListener('keydown', onKeyDown);
    userProfile.onboardingCompleted = true;
    saveUserProfile();
    modal.classList.add('hidden');
    renderHeaderAvatar();
    renderHome();
    renderSettingsProfilePane();
    renderSearchDiscover();
    state.releasesLoaded = false;
  };

  const renderStep = () => {
    if (backBtn) backBtn.style.visibility = step > 0 ? 'visible' : 'hidden';
    if (nextBtn) nextBtn.textContent = step === 2 ? 'Enter Panel' : 'Continue';
    if (dotsEl) {
      dotsEl.innerHTML = [0, 1, 2]
        .map((i) => `<span class="onboarding-dot ${i === step ? 'is-active' : ''}" aria-current="${i === step ? 'step' : 'false'}"></span>`)
        .join('');
    }

    if (step === 0) {
      const isLight = document.documentElement.getAttribute('data-theme') === 'light';
      bodyEl.innerHTML = `
        <img src="favicon.png" width="64" height="64" style="border-radius:16px;" alt="" aria-hidden="true" />
        <h2 id="onb-title" style="margin:0;font-size:var(--panel-text-title);font-weight:700;">Choose Your Theme</h2>
        <p style="margin:0;color:var(--panel-text-secondary);max-width:42ch;">Pick light, dark, AMOLED black, and an accent color to start.</p>
        <div class="verdict-pills" role="group" aria-label="Theme mode" style="margin:4px 0;">
          ${['dark', 'light', 'system'].map((m) => `<button type="button" data-onb-theme="${m}" class="pill-btn ${themeMode === m ? 'is-active' : ''}" aria-pressed="${themeMode === m}">${m[0].toUpperCase() + m.slice(1)}</button>`).join('')}
        </div>
        <label class="onb-card" style="flex-direction:row;align-items:center;justify-content:space-between;cursor:pointer;">
          <span>
            <strong style="display:block;font-size:var(--panel-text-body);">AMOLED Pure Black</strong>
            <span style="font-size:var(--panel-text-caption);color:var(--panel-text-secondary);">True #000000 backdrop when dark mode is active</span>
          </span>
          <input id="onb-amoled-check" type="checkbox" class="a11y-check" ${amoledDark ? 'checked' : ''} ${isLight ? 'disabled' : ''} aria-label="AMOLED Pure Black" />
        </label>
        <div class="accent-swatches" role="group" aria-label="Accent palette" style="justify-content:center;">
          ${[['crimson', '#E53935'], ['gold', '#E5A93B'], ['cosmic', '#4C9BFF'], ['emerald', '#34C77B'], ['violet', '#9F77F5']].map(([k, hex]) => `
            <button type="button" data-onb-acc="${k}" class="swatch-btn ${accentTheme === k ? 'is-active' : ''}" aria-pressed="${accentTheme === k}"><span class="swatch-dot" style="background:${hex};"></span>${k[0].toUpperCase() + k.slice(1)}</button>
          `).join('')}
        </div>
      `;
      bodyEl.querySelectorAll('[data-onb-theme]').forEach((btn) => {
        btn.addEventListener('click', () => { applyThemeMode(btn.getAttribute('data-onb-theme')); renderStep(); });
      });
      document.getElementById('onb-amoled-check')?.addEventListener('change', (e) => {
        amoledDark = !!e.target.checked;
        applyThemeMode(themeMode);
        renderStep();
      });
      bodyEl.querySelectorAll('[data-onb-acc]').forEach((btn) => {
        btn.addEventListener('click', () => { accentTheme = btn.getAttribute('data-onb-acc'); applyAccent(); renderStep(); });
      });
    } else if (step === 1) {
      const currentLabel = pickedFolderText || document.getElementById('reader-folder-label')?.textContent || 'No folder linked yet (you can skip and add one later).';
      bodyEl.innerHTML = `
        <h2 id="onb-title" style="margin:0;font-size:var(--panel-text-title);font-weight:700;">Pick a Comics Folder</h2>
        <p style="margin:0;color:var(--panel-text-secondary);max-width:44ch;">Scan local <code>.cbz</code>, <code>.cbr</code>, <code>.zip</code>, and <code>.pdf</code> files directly from your device. Zero external sources are built in.</p>
        <div class="onb-card">
          <button type="button" id="btn-onb-pick-folder" class="panel-btn panel-btn--primary" style="width:100%;">
            ${isDesktop ? 'Choose Comics Folder…' : 'Select Comics Folder…'}
          </button>
          <p id="onb-folder-status" class="onb-status">${escapeHtml(currentLabel)}</p>
        </div>
      `;
      document.getElementById('btn-onb-pick-folder')?.addEventListener('click', async () => {
        if (isDesktop) {
          try {
            const path = await window.__TAURI__.core.invoke('pick_library_folder');
            if (!path) return;
            const folder = await window.__TAURI__.core.invoke('library_add_folder', { path });
            pickedFolderText = `Linked: ${path}`;
            const statusEl = document.getElementById('onb-folder-status');
            if (statusEl) statusEl.textContent = pickedFolderText;
            if (folder?.id) {
              window.__TAURI__.core.invoke('library_scan', { folder_id: folder.id }).catch(() => {});
            }
            window.PanelDesktopLibrary?.refresh?.();
            showToast('Comics folder added to Library', 'success');
          } catch (err) {
            showToast(err?.message || String(err) || 'Could not link folder.', 'warning');
          }
          return;
        }
        const pickBtn = document.getElementById('btn-pick-folder');
        if (pickBtn) {
          pickBtn.click();
          setTimeout(() => {
            const lbl = document.getElementById('reader-folder-label')?.textContent;
            if (lbl) {
              pickedFolderText = lbl;
              const statusEl = document.getElementById('onb-folder-status');
              if (statusEl) statusEl.textContent = lbl;
            }
          }, 600);
        }
      });
    } else {
      bodyEl.innerHTML = `
        <h2 id="onb-title" style="margin:0;font-size:var(--panel-text-title);font-weight:700;">Import Progress Backup</h2>
        <p style="margin:0;color:var(--panel-text-secondary);max-width:44ch;">Optional: restore reading progress, lists, themes, and shortcuts from a Panel v1/v2 <code>.json</code> export.</p>
        <div class="onb-card">
          <input id="onb-sync-file" type="file" accept=".json,application/json" class="sr-only" />
          <div style="display:flex;gap:8px;flex-wrap:wrap;">
            <button type="button" id="btn-onb-import-file" class="panel-btn panel-btn--secondary" style="flex:1;">Choose .json File</button>
            <button type="button" id="btn-onb-import-json" class="panel-btn panel-btn--primary" style="flex:1;">Import Pasted JSON</button>
          </div>
          <textarea id="onb-sync-json" class="onb-textarea" aria-label="Paste Panel JSON backup" placeholder="Or paste Panel sync JSON here…"></textarea>
          <p id="onb-sync-status" class="onb-status">${escapeHtml(importStatusText || 'Nothing imported yet — skip anytime.')}</p>
        </div>
      `;
      document.getElementById('btn-onb-import-file')?.addEventListener('click', () => {
        document.getElementById('onb-sync-file')?.click();
      });
      document.getElementById('onb-sync-file')?.addEventListener('change', async (e) => {
        const f = e.target.files && e.target.files[0];
        if (!f) return;
        try {
          const text = await f.text();
          const ta = document.getElementById('onb-sync-json');
          if (ta) ta.value = text;
          const ok = await runSyncImport(text);
          importStatusText = ok ? `Imported "${f.name}" successfully.` : 'Invalid Panel sync JSON file.';
          const statusEl = document.getElementById('onb-sync-status');
          if (statusEl) statusEl.textContent = importStatusText;
        } catch {
          showToast('Could not read JSON file.', 'warning');
        } finally {
          e.target.value = '';
        }
      });
      document.getElementById('btn-onb-import-json')?.addEventListener('click', async () => {
        const raw = document.getElementById('onb-sync-json')?.value || '';
        const ok = await runSyncImport(raw);
        importStatusText = ok ? 'Backup JSON imported successfully.' : 'Invalid or empty JSON payload.';
        const statusEl = document.getElementById('onb-sync-status');
        if (statusEl) statusEl.textContent = importStatusText;
      });
    }
  };

  window.addEventListener('keydown', onKeyDown);
  if (backBtn) backBtn.onclick = () => { if (step > 0) { step--; renderStep(); } };
  if (skipBtn) skipBtn.onclick = finish;
  if (nextBtn) nextBtn.onclick = () => { if (step < 2) { step++; renderStep(); } else finish(); };
  renderStep();
  modal.classList.remove('hidden');
}

function switchTab(tab) {
  closeAllPopovers();
  if (tab !== 'settings') state.lastTab = state.tab !== 'settings' ? state.tab : (state.lastTab || 'home');
  state.tab = tab;

  const views = {
    home: document.getElementById('view-home'),
    roadmap: document.getElementById('view-roadmap'),
    releases: document.getElementById('view-releases'),
    reader: document.getElementById('view-reader'),
    live: document.getElementById('view-live'),
    settings: document.getElementById('view-settings'),
  };
  const btns = {
    home: document.getElementById('btn-tab-home'),
    roadmap: document.getElementById('btn-tab-roadmap'),
    releases: document.getElementById('btn-tab-releases'),
    reader: document.getElementById('btn-tab-reader'),
    live: document.getElementById('btn-tab-live'),
    settings: document.getElementById('btn-tab-settings'),
  };

  Object.keys(views).forEach((k) => {
    const view = views[k];
    if (!view) return;
    const active = k === tab;
    view.classList.toggle('hidden', !active);
    if (active && !a11y.reduceMotion) {
      view.classList.remove('is-view-enter');
      void view.offsetWidth;
      view.classList.add('is-view-enter');
    }
    if (btns[k]) {
      btns[k].classList.toggle('is-active', active);
      if (btns[k].getAttribute('role') === 'tab') {
        btns[k].setAttribute('aria-selected', String(active));
      }
    }
  });

  renderHeaderAvatar();

  if (tab === 'home') {
    renderHome();
  } else if (tab === 'releases' && !state.releasesLoaded) {
    loadMonthlyReleases(false);
  } else if (tab === 'live') {
    renderSuggestedChips();
    renderSearchDiscover();
  } else if (tab === 'settings') {
    state.settingsPage = state.settingsPage || 'hub';
    renderSettings();
  } else if (tab === 'reader') {
    if (window.PanelReader) window.PanelReader.renderLibrary();
    syncLibraryEnhancements();
  }
}

// Grid Keyboard Arrow Navigation
function handleGridArrowNav(e) {
  const active = document.activeElement;
  if (!active || !active.hasAttribute('data-grid-card')) return;
  const grid = active.closest('[data-grid-nav]');
  if (!grid) return;
  const cards = Array.from(grid.querySelectorAll('[data-grid-card]'));
  const idx = cards.indexOf(active);
  if (idx < 0) return;

  if (e.key === 'Enter') {
    e.preventDefault();
    active.click();
    return;
  }

  const cols = (() => {
    if (grid.classList.contains('home-rail')) return cards.length;
    const style = window.getComputedStyle(grid);
    const tpl = style.gridTemplateColumns.split(' ').filter(Boolean).length;
    return Math.max(1, tpl);
  })();

  let nextIdx = idx;
  if (e.key === 'ArrowRight') nextIdx = Math.min(cards.length - 1, idx + 1);
  else if (e.key === 'ArrowLeft') nextIdx = Math.max(0, idx - 1);
  else if (e.key === 'ArrowDown') nextIdx = Math.min(cards.length - 1, idx + cols);
  else if (e.key === 'ArrowUp') nextIdx = Math.max(0, idx - cols);
  else return;

  if (nextIdx !== idx) {
    e.preventDefault();
    cards[nextIdx].focus();
  }
}

// Event Listeners
document.getElementById('btn-tab-home')?.addEventListener('click', () => switchTab('home'));
document.getElementById('btn-tab-roadmap')?.addEventListener('click', () => switchTab('roadmap'));
document.getElementById('btn-tab-releases')?.addEventListener('click', () => switchTab('releases'));
document.getElementById('btn-tab-reader')?.addEventListener('click', () => switchTab('reader'));
document.getElementById('btn-tab-live')?.addEventListener('click', () => switchTab('live'));
document.getElementById('btn-tab-settings')?.addEventListener('click', () => {
  state.settingsPage = 'hub';
  switchTab('settings');
});
document.getElementById('btn-open-settings')?.addEventListener('click', () => {
  if (state.tab === 'settings') switchTab(state.lastTab || 'home');
  else {
    state.settingsPage = 'hub';
    switchTab('settings');
  }
});
document.getElementById('brand-home')?.addEventListener('click', () => switchTab('home'));
document.getElementById('sidebar-brand-home')?.addEventListener('click', () => switchTab('home'));

document.getElementById('btn-settings-back')?.addEventListener('click', () => {
  if (state.settingsPage !== 'hub') openSettingsPage('hub');
  else switchTab(state.lastTab || 'home');
});
document.querySelectorAll('[data-settings-nav]').forEach((btn) => {
  btn.addEventListener('click', () => openSettingsPage(btn.getAttribute('data-settings-nav')));
});
document.getElementById('settings-pane-about')?.addEventListener('click', (e) => {
  const link = e.target.closest('a[href^="http"]');
  if (link && isDesktopApp()) {
    e.preventDefault();
    openExternalUrl(link.getAttribute('href'));
  }
});

document.getElementById('btn-upload-avatar')?.addEventListener('click', () => document.getElementById('profile-avatar-upload')?.click());
document.getElementById('profile-avatar-upload')?.addEventListener('change', (e) => {
  const f = e.target.files && e.target.files[0];
  if (!f) return;
  const reader = new FileReader();
  reader.onload = () => {
    userProfile.customAvatarData = reader.result;
    saveUserProfile();
    renderHeaderAvatar();
    renderSettingsProfilePane();
  };
  reader.readAsDataURL(f);
});
document.getElementById('btn-remove-avatar')?.addEventListener('click', () => {
  userProfile.customAvatarData = null;
  saveUserProfile();
  renderHeaderAvatar();
  renderSettingsProfilePane();
});
document.getElementById('profile-name-input')?.addEventListener('input', (e) => {
  userProfile.displayName = e.target.value.trim() || 'Reader';
  saveUserProfile();
  renderHeaderAvatar();
});
document.getElementById('btn-replay-onboarding')?.addEventListener('click', () => openOnboarding());

document.getElementById('settings-amoled-check')?.addEventListener('change', (e) => {
  amoledDark = e.target.checked;
  applyThemeMode(themeMode);
});
document.querySelectorAll('[data-theme-choice]').forEach((btn) => {
  btn.addEventListener('click', () => applyThemeMode(btn.getAttribute('data-theme-choice')));
});
document.querySelectorAll('[data-accent-choice]').forEach((btn) => {
  btn.addEventListener('click', () => {
    accentTheme = btn.getAttribute('data-accent-choice');
    applyAccent();
    showToast('Accent updated');
  });
});
document.querySelectorAll('[data-default-view]').forEach((btn) => {
  btn.addEventListener('click', () => {
    defaultViewMode = btn.getAttribute('data-default-view');
    state.viewMode = defaultViewMode;
    store.setViewMode(defaultViewMode);
    document.querySelectorAll('[data-default-view]').forEach((b) => b.classList.toggle('is-active', b === btn));
    document.querySelectorAll('[data-view]').forEach((b) => b.classList.toggle('is-active', b.getAttribute('data-view') === state.viewMode));
    renderRoadmap();
    showToast(`Default view set to ${defaultViewMode}`);
  });
});

document.getElementById('btn-sources-help')?.addEventListener('click', () => openModal('source-help-modal'));
document.getElementById('btn-close-source-help')?.addEventListener('click', () => closeModal('source-help-modal'));
document.getElementById('source-help-modal')?.addEventListener('click', (e) => {
  if (e.target.id === 'source-help-modal') closeModal('source-help-modal');
});

document.getElementById('add-source-form')?.addEventListener('submit', (e) => {
  e.preventDefault();
  const nameInput = document.getElementById('source-name-input');
  const urlInput = document.getElementById('source-url-input');
  const directCheck = document.getElementById('source-direct-check');
  const name = nameInput.value.trim();
  const urlTemplate = urlInput.value.trim();
  if (!name || !urlTemplate) return;
  if (!/^https?:\/\//i.test(urlTemplate)) {
    showToast('URL must start with http:// or https://', 'warning');
    return;
  }
  comicSources.push({
    id: `custom_${Date.now()}`,
    name,
    urlTemplate,
    isDirectDownload: !!directCheck.checked,
    enabled: true,
    builtIn: false,
  });
  saveSources();
  nameInput.value = '';
  urlInput.value = '';
  directCheck.checked = false;
  renderSourcesSettings();
  refreshExportTextarea();
  showToast(`Added source: ${name}`, 'success');
});

document.getElementById('btn-clear-cache')?.addEventListener('click', () => {
  issueDetailCache.clear();
  volumePrefixCache.clear();
  renderStorageSettings();
  showToast('Metadata cache cleared.');
});

document.querySelectorAll('[data-font-size]').forEach((btn) => {
  btn.addEventListener('click', () => {
    a11y.fontScale = btn.getAttribute('data-font-size');
    applyA11y();
  });
});
document.getElementById('a11y-high-contrast')?.addEventListener('change', (e) => {
  a11y.highContrast = e.target.checked;
  applyA11y();
});
document.getElementById('a11y-dyslexia')?.addEventListener('change', (e) => {
  a11y.dyslexia = e.target.checked;
  applyA11y();
});
document.getElementById('a11y-reduce-motion')?.addEventListener('change', (e) => {
  a11y.reduceMotion = e.target.checked;
  applyA11y();
});

// Guide Controls
document.getElementById('track-select')?.addEventListener('change', (e) => {
  state.trackId = e.target.value;
  renderTracks();
  renderRoadmap();
});
document.getElementById('btn-next-unread')?.addEventListener('click', () => {
  if (state.tab !== 'roadmap') switchTab('roadmap');
  const visible = getFilteredRoadmap();
  const next = visible.find((i) => !readIds.has(i.id)) || ROADMAP.find((i) => !readIds.has(i.id));
  if (!next) {
    showToast('All milestones are marked read!');
    return;
  }
  const el = document.getElementById(`milestone-${next.id}`);
  if (el) el.scrollIntoView({ behavior: a11y.reduceMotion ? 'auto' : 'smooth', block: 'center' });
  else showToast(`Next unread: ${next.title}`);
});
document.getElementById('btn-open-quiz')?.addEventListener('click', () => {
  renderQuiz();
  openModal('quiz-modal');
});
document.getElementById('btn-close-quiz-modal')?.addEventListener('click', () => closeModal('quiz-modal'));
document.getElementById('quiz-modal')?.addEventListener('click', (e) => {
  if (e.target.id === 'quiz-modal') closeModal('quiz-modal');
});

const searchInput = document.getElementById('search-input');
const clearSearchBtn = document.getElementById('btn-clear-search');
searchInput?.addEventListener('input', (e) => {
  state.searchQuery = e.target.value;
  clearSearchBtn?.classList.toggle('hidden', !state.searchQuery.length);
  renderRoadmap();
});
clearSearchBtn?.addEventListener('click', () => {
  state.searchQuery = '';
  if (searchInput) searchInput.value = '';
  clearSearchBtn.classList.add('hidden');
  searchInput?.focus();
  renderRoadmap();
});

document.getElementById('btn-guide-filters')?.addEventListener('click', (e) => {
  e.stopPropagation();
  const pop = document.getElementById('guide-filter-popover');
  const open = pop?.classList.toggle('hidden') === false;
  e.currentTarget.setAttribute('aria-expanded', String(open));
});

document.getElementById('verdict-pills')?.querySelectorAll('[data-verdict]').forEach((btn) => {
  btn.addEventListener('click', () => {
    state.verdictMode = btn.getAttribute('data-verdict');
    document.getElementById('verdict-pills')?.querySelectorAll('[data-verdict]').forEach((b) => b.classList.toggle('is-active', b === btn));
    renderRoadmap();
  });
});
document.getElementById('status-select')?.addEventListener('change', (e) => {
  state.statusFilter = e.target.value;
  renderRoadmap();
});
document.getElementById('era-select')?.addEventListener('change', (e) => {
  state.eraFilter = e.target.value;
  renderRoadmap();
});
document.getElementById('guide-sort-select')?.addEventListener('change', (e) => {
  state.guideSort = e.target.value;
  renderRoadmap();
});
document.querySelectorAll('[data-view]').forEach((btn) => {
  btn.addEventListener('click', () => {
    state.viewMode = btn.getAttribute('data-view');
    document.querySelectorAll('[data-view]').forEach((b) => b.classList.toggle('is-active', b === btn));
    renderRoadmap();
  });
});
document.getElementById('btn-clear-filters')?.addEventListener('click', () => {
  state.trackId = 'all';
  state.eraFilter = 'all';
  state.verdictMode = 'all';
  state.statusFilter = 'all';
  state.guideSort = 'chronological';
  state.searchQuery = '';
  if (searchInput) searchInput.value = '';
  clearSearchBtn?.classList.add('hidden');
  const eraSel = document.getElementById('era-select');
  const stSel = document.getElementById('status-select');
  const sortSel = document.getElementById('guide-sort-select');
  if (eraSel) eraSel.value = 'all';
  if (stSel) stSel.value = 'all';
  if (sortSel) sortSel.value = 'chronological';
  document.getElementById('verdict-pills')?.querySelectorAll('[data-verdict]').forEach((b) => {
    b.classList.toggle('is-active', b.getAttribute('data-verdict') === 'all');
  });
  renderTracks();
  renderRoadmap();
});

// Releases Controls
document.getElementById('rel-month')?.addEventListener('change', (e) => {
  state.relMonth = parseInt(e.target.value, 10);
  loadMonthlyReleases(false);
});
document.getElementById('rel-year')?.addEventListener('change', (e) => {
  state.relYear = parseInt(e.target.value, 10);
  loadMonthlyReleases(false);
});
document.getElementById('btn-rel-prev')?.addEventListener('click', () => {
  if (state.relMonth === 0) { state.relMonth = 11; state.relYear -= 1; }
  else { state.relMonth -= 1; }
  document.getElementById('rel-month').value = String(state.relMonth);
  document.getElementById('rel-year').value = String(state.relYear);
  loadMonthlyReleases(false);
});
document.getElementById('btn-rel-next')?.addEventListener('click', () => {
  if (state.relMonth === 11) { state.relMonth = 0; state.relYear += 1; }
  else { state.relMonth += 1; }
  document.getElementById('rel-month').value = String(state.relMonth);
  document.getElementById('rel-year').value = String(state.relYear);
  loadMonthlyReleases(false);
});
document.getElementById('btn-rel-today')?.addEventListener('click', () => {
  state.relMonth = nowDate.getMonth();
  state.relYear = nowDate.getFullYear();
  document.getElementById('rel-month').value = String(state.relMonth);
  document.getElementById('rel-year').value = String(state.relYear);
  loadMonthlyReleases(false);
});
document.getElementById('btn-rel-search-toggle')?.addEventListener('click', (e) => {
  const wrap = document.getElementById('rel-search-wrap');
  const open = wrap?.classList.toggle('hidden') === false;
  e.currentTarget.setAttribute('aria-expanded', String(open));
  if (open) document.getElementById('rel-filter')?.focus();
});
document.getElementById('btn-rel-filters')?.addEventListener('click', (e) => {
  e.stopPropagation();
  const pop = document.getElementById('rel-filter-popover');
  const open = pop?.classList.toggle('hidden') === false;
  e.currentTarget.setAttribute('aria-expanded', String(open));
});
document.getElementById('rel-format-pills')?.querySelectorAll('[data-rel-fmt]').forEach((btn) => {
  btn.addEventListener('click', () => {
    state.relFormat = btn.getAttribute('data-rel-fmt');
    document.getElementById('rel-format-pills')?.querySelectorAll('[data-rel-fmt]').forEach((b) => b.classList.toggle('is-active', b === btn));
    renderReleasesGrid();
  });
});
document.getElementById('rel-filter')?.addEventListener('input', (e) => {
  state.relFilter = e.target.value;
  renderReleasesGrid();
});
document.getElementById('btn-rel-more')?.addEventListener('click', () => loadMonthlyReleases(true));

// Search Controls (300ms Debounce + Source Dropdown)
document.getElementById('live-search-form')?.addEventListener('submit', (e) => {
  e.preventDefault();
  clearTimeout(searchDebounceTimer);
  runLiveSearch(document.getElementById('live-query-input')?.value || '');
});
document.getElementById('live-query-input')?.addEventListener('input', (e) => {
  const val = e.target.value;
  document.getElementById('btn-clear-live-search')?.classList.toggle('hidden', !val.trim());
  clearTimeout(searchDebounceTimer);
  searchDebounceTimer = setTimeout(() => {
    runLiveSearch(val);
  }, 300);
});
document.getElementById('btn-clear-live-search')?.addEventListener('click', () => {
  clearTimeout(searchDebounceTimer);
  runLiveSearch('');
  document.getElementById('live-query-input')?.focus();
});
document.getElementById('live-source-select')?.addEventListener('change', (e) => {
  setLiveSource(e.target.value);
  const q = document.getElementById('live-query-input')?.value.trim();
  if (q) runLiveSearch(q);
});

// Library Toolbar & Add Menu
document.getElementById('btn-lib-add')?.addEventListener('click', (e) => {
  e.stopPropagation();
  const menu = document.getElementById('lib-add-menu');
  const open = menu?.classList.toggle('hidden') === false;
  e.currentTarget.setAttribute('aria-expanded', String(open));
});
document.getElementById('btn-menu-import-file')?.addEventListener('click', () => {
  closeAllPopovers();
  document.getElementById('reader-file-input')?.click();
});
document.getElementById('btn-menu-pick-folder')?.addEventListener('click', () => {
  closeAllPopovers();
  document.getElementById('reader-folder-input')?.click();
});
document.getElementById('btn-menu-new-list')?.addEventListener('click', () => {
  closeAllPopovers();
  document.querySelector('[data-lib-tab="lists"]')?.click();
  document.getElementById('new-list-name')?.focus();
});
document.getElementById('lib-view-toggle')?.querySelectorAll('[data-lib-layout]').forEach((btn) => {
  btn.addEventListener('click', () => {
    state.libLayout = btn.getAttribute('data-lib-layout');
    document.getElementById('lib-view-toggle')?.querySelectorAll('[data-lib-layout]').forEach((b) => b.classList.toggle('is-active', b === btn));
    syncLibraryEnhancements();
  });
});
document.getElementById('lib-sort-select')?.addEventListener('change', (e) => {
  state.libSort = e.target.value;
  if (window.PanelReader) window.PanelReader.renderLibrary();
  syncLibraryEnhancements();
});

// Close popovers on outside click
document.addEventListener('click', (e) => {
  if (!e.target.closest('.popover-anchor')) closeAllPopovers();
});

// Modals & Global Keyboard Shortcuts
document.getElementById('btn-close-wiki-modal')?.addEventListener('click', () => closeModal('wiki-modal'));
document.getElementById('wiki-modal')?.addEventListener('pointerdown', (e) => {
  if (!e.target.closest('.modal-dialog')) closeModal('wiki-modal');
});

document.addEventListener('keydown', (e) => {
  if ((e.ctrlKey || e.metaKey) && e.key.toLowerCase() === 'k') {
    e.preventDefault();
    const pal = document.getElementById('command-palette-modal');
    if (pal && !pal.classList.contains('hidden')) closeModal('command-palette-modal');
    else openCommandPalette();
    return;
  }
  if (e.key === 'Escape') {
    closeAllModals();
    return;
  }
  handleGridArrowNav(e);

  const tag = (e.target && e.target.tagName) ? e.target.tagName.toLowerCase() : '';
  if (tag === 'input' || tag === 'textarea' || tag === 'select' || e.metaKey || e.ctrlKey || e.altKey) return;

  if (e.key === '/') {
    e.preventDefault();
    if (state.tab === 'live') {
      document.getElementById('live-query-input')?.focus();
    } else if (state.tab === 'releases') {
      document.getElementById('rel-search-wrap')?.classList.remove('hidden');
      document.getElementById('rel-filter')?.focus();
    } else if (state.tab === 'reader') {
      document.getElementById('reader-search-input')?.focus();
    } else {
      switchTab('roadmap');
      searchInput?.focus();
    }
  } else if (e.key === '1') {
    switchTab('home');
  } else if (e.key === '2') {
    switchTab('releases');
  } else if (e.key === '3') {
    switchTab('live');
  } else if (e.key === '4') {
    switchTab('roadmap');
  } else if (e.key === '5') {
    switchTab('reader');
  }
});

// Data & Sync Buttons
document.getElementById('btn-copy-json')?.addEventListener('click', () => {
  const ta = document.getElementById('export-textarea');
  if (!ta) return;
  ta.select();
  if (navigator.clipboard && navigator.clipboard.writeText) {
    navigator.clipboard.writeText(ta.value).then(() => showToast('Sync v2 JSON copied!', 'success')).catch(() => {
      document.execCommand('copy');
      showToast('Sync v2 JSON copied!', 'success');
    });
  } else {
    document.execCommand('copy');
    showToast('Sync v2 JSON copied!', 'success');
  }
});

async function runSyncImport(raw) {
  const res = applySyncToStore(raw, store);
  if (!res.ok) {
    showToast(res.error || 'Invalid JSON format.', 'warning');
    return false;
  }
  readIds = new Set(store.getReadIds());
  savedIds = new Set(store.getBookmarks());
  comicSources = [...loadBuiltInSources(), ...store.getSources()];
  if (window.PanelReader) {
    if (typeof window.PanelReader.setCustomLists === 'function' && res.data.customLists) {
      window.PanelReader.setCustomLists(res.data.customLists);
    }
    if (typeof window.PanelReader.setShortcuts === 'function' && res.data.shortcuts) {
      window.PanelReader.setShortcuts(res.data.shortcuts);
    }
    if (typeof window.PanelReader.renderLibrary === 'function') window.PanelReader.renderLibrary();
    if (typeof window.PanelReader.renderLists === 'function') window.PanelReader.renderLists();
  }
  userProfile = store.getProfile();
  a11y = store.getA11y();
  const th = store.getTheme();
  themeMode = th.themeMode;
  amoledDark = th.amoled;
  accentTheme = th.accent;

  applyA11y();
  applyAccent();
  applyThemeMode(themeMode);
  renderHeaderAvatar();
  renderSourcesSettings();
  renderReaderPrefsSettings();
  renderReaderShortcutsSettings();
  updateStats();
  renderGuideSwitcher();
  renderRoadmap();
  if (state.tab === 'home') renderHome();

  let deskMergedText = '';
  if (typeof window !== 'undefined' && window.__TAURI_INTERNALS__ && window.__TAURI__?.core?.invoke) {
    try {
      let parsedPayload = JSON.parse(raw);
      if (Array.isArray(parsedPayload)) parsedPayload = { readIds: res.data.readIds };
      const deskRes = await window.__TAURI__.core.invoke('sync_import_library_state', { payload: parsedPayload });
      if (window.PanelDesktopLibrary && typeof window.PanelDesktopLibrary.refresh === 'function') {
        await window.PanelDesktopLibrary.refresh();
      } else if (window.PanelDesktop && typeof window.PanelDesktop.refresh === 'function') {
        await window.PanelDesktop.refresh();
      }
      if (deskRes && (deskRes.updated_comics || deskRes.updated_lists)) {
        deskMergedText = ` · ${deskRes.updated_comics || 0} desktop comics`;
      }
    } catch {}
  }

  refreshExportTextarea();
  showToast(`Imported v${res.version} sync (${readIds.size} read, ${savedIds.size} saved${deskMergedText})`, 'success');
  return true;
}

document.getElementById('btn-download-json')?.addEventListener('click', async () => {
  const json = await buildFullSyncJson();
  const blob = new Blob([json], { type: 'application/json' });
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = `panel-sync-${new Date().toISOString().slice(0, 10)}.json`;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
  showToast('Sync JSON file exported', 'success');
});

document.getElementById('btn-import-json')?.addEventListener('click', () => {
  const raw = document.getElementById('export-textarea')?.value || '';
  runSyncImport(raw);
});

document.getElementById('btn-import-json-file')?.addEventListener('click', () => {
  document.getElementById('import-json-file')?.click();
});

document.getElementById('import-json-file')?.addEventListener('change', async (e) => {
  const file = e.target.files && e.target.files[0];
  if (!file) return;
  try {
    const text = await file.text();
    const ta = document.getElementById('export-textarea');
    if (ta) ta.value = text;
    await runSyncImport(text);
  } catch {
    showToast('Could not read JSON file.', 'warning');
  } finally {
    e.target.value = '';
  }
});

document.getElementById('btn-reset-progress')?.addEventListener('click', () => {
  readIds.clear();
  savedIds.clear();
  store.resetProgress();
  updateStats();
  renderGuideSwitcher();
  renderRoadmap();
  refreshExportTextarea();
  showToast('All checkmarks & bookmarks cleared.');
});

window.PanelApp = {
  openMilestoneById(id) {
    const item = ROADMAP.find((r) => r.id === id);
    if (item) openWikiModal(item);
  },
  isMilestoneDone(id) {
    return readIds.has(id);
  },
  selectTrack(trackId) {
    state.trackId = trackId;
    switchTab('roadmap');
    renderTracks();
    renderRoadmap();
  },
  refreshSync: refreshExportTextarea,
  switchTab,
  showToast,
};

// Init
applyA11y();
applyAccent();
applyThemeMode(themeMode);
renderHeaderAvatar();
document.querySelectorAll('[data-view]').forEach((b) => b.classList.toggle('is-active', b.getAttribute('data-view') === state.viewMode));
renderGuideSwitcher();
populateEraDropdown();
populateReleaseSelectors();
renderTracks();
updateStats();
renderRoadmap();
renderHome();
renderSuggestedChips();
renderSearchDiscover();
renderSettings();

if (window.PanelReader) {
  const origRenderLib = window.PanelReader.renderLibrary;
  window.PanelReader.renderLibrary = function wrappedRenderLibrary() {
    origRenderLib();
    syncLibraryEnhancements();
  };
  window.PanelReader.init();
  syncLibraryEnhancements();
}

if (!userProfile.onboardingCompleted) openOnboarding();

// --- Command Palette (Ctrl+K / Cmd+K) ---
let paletteItems = [];
let paletteSelectedIdx = 0;

function buildCommandPaletteItems(query) {
  const q = String(query || '').trim().toLowerCase();
  const baseActions = [
    { label: 'Go to Home', meta: '1', run: () => switchTab('home') },
    { label: 'Go to Releases', meta: '2', run: () => switchTab('releases') },
    { label: 'Go to Search', meta: '3', run: () => switchTab('live') },
    { label: 'Go to Guide', meta: '4', run: () => switchTab('roadmap') },
    { label: 'Go to Library', meta: '5', run: () => switchTab('reader') },
    { label: 'Go to Settings', meta: 'Settings', run: () => { state.settingsPage = 'hub'; switchTab('settings'); } },
    { label: 'Open Comic File (.cbz, .cbr, .zip, .pdf)', meta: 'File', run: () => document.getElementById('reader-file-input')?.click() },
    { label: 'Add Comics Folder', meta: 'Folder', run: () => document.getElementById('reader-folder-input')?.click() },
    { label: 'Rescan Library', meta: 'Library', run: () => runDesktopAction('rescan-library') },
    ...(window.__TAURI_INTERNALS__ ? [{ label: 'Open Downloads Manager', meta: 'Desktop', run: () => window.PanelDesktop?.openDownloadsPanel?.() }] : []),
    { label: 'Theme: Dark Mode', meta: 'Theme', run: () => { applyThemeMode('dark'); showToast('Theme: Dark'); } },
    { label: 'Theme: Light Mode', meta: 'Theme', run: () => { applyThemeMode('light'); showToast('Theme: Light'); } },
    { label: 'Theme: System Default', meta: 'Theme', run: () => { applyThemeMode('system'); showToast('Theme: System'); } },
    { label: 'Manage Library & Storage', meta: 'Settings', run: () => { state.settingsPage = 'storage'; switchTab('settings'); } },
    { label: 'Export / Import Sync JSON', meta: 'Sync', run: () => { state.settingsPage = 'data'; switchTab('settings'); } },
  ];

  const recentComics = store.getReaderHistory().slice(0, 8).map((h) => ({
    label: `Resume: ${h.title}`,
    meta: h.format || 'Comic',
    run: () => {
      if (window.PanelReader && typeof window.PanelReader.openComicById === 'function') {
        window.PanelReader.openComicById(h.id);
      } else {
        switchTab('reader');
      }
    },
  }));

  const milestones = ROADMAP.map((m) => ({
    label: `${m.title} (${m.year})`,
    meta: 'Guide',
    run: () => openWikiModal(m),
  }));

  const all = [...baseActions, ...recentComics, ...milestones];
  if (!q) return all.slice(0, 14);
  return all.filter((it) => it.label.toLowerCase().includes(q) || it.meta.toLowerCase().includes(q)).slice(0, 18);
}

function renderCommandPaletteList() {
  const input = document.getElementById('palette-input');
  const listEl = document.getElementById('palette-results');
  if (!input || !listEl) return;

  paletteItems = buildCommandPaletteItems(input.value);
  paletteSelectedIdx = Math.max(0, Math.min(paletteSelectedIdx, Math.max(0, paletteItems.length - 1)));

  if (!paletteItems.length) {
    listEl.innerHTML = '<div style="padding:18px;text-align:center;color:var(--panel-text-muted);font-size:13px;">No matching commands, comics, or milestones.</div>';
    return;
  }

  listEl.innerHTML = paletteItems.map((it, idx) => `
    <button type="button" role="option" aria-selected="${idx === paletteSelectedIdx}" class="palette-item ${idx === paletteSelectedIdx ? 'is-selected' : ''}" data-pal-idx="${idx}">
      <span style="min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${escapeHtml(it.label)}</span>
      <span class="palette-item-meta">${escapeHtml(it.meta)}</span>
    </button>
  `).join('');

  listEl.querySelectorAll('[data-pal-idx]').forEach((btn) => {
    btn.addEventListener('click', () => {
      const idx = parseInt(btn.getAttribute('data-pal-idx'), 10);
      const item = paletteItems[idx];
      closeModal('command-palette-modal');
      if (item) item.run();
    });
  });
}

function openCommandPalette() {
  const input = document.getElementById('palette-input');
  paletteSelectedIdx = 0;
  openModal('command-palette-modal');
  if (input) {
    input.value = '';
    renderCommandPaletteList();
    requestAnimationFrame(() => input.focus());
  }
}

document.getElementById('command-palette-modal')?.addEventListener('click', (e) => {
  if (e.target.id === 'command-palette-modal') closeModal('command-palette-modal');
});
document.getElementById('palette-input')?.addEventListener('input', () => {
  paletteSelectedIdx = 0;
  renderCommandPaletteList();
});
document.getElementById('palette-input')?.addEventListener('keydown', (e) => {
  if (e.key === 'ArrowDown') {
    e.preventDefault();
    if (paletteItems.length) {
      paletteSelectedIdx = (paletteSelectedIdx + 1) % paletteItems.length;
      renderCommandPaletteList();
      document.querySelector('#palette-results .palette-item.is-selected')?.scrollIntoView({ block: 'nearest' });
    }
  } else if (e.key === 'ArrowUp') {
    e.preventDefault();
    if (paletteItems.length) {
      paletteSelectedIdx = (paletteSelectedIdx - 1 + paletteItems.length) % paletteItems.length;
      renderCommandPaletteList();
      document.querySelector('#palette-results .palette-item.is-selected')?.scrollIntoView({ block: 'nearest' });
    }
  } else if (e.key === 'Enter') {
    e.preventDefault();
    const item = paletteItems[paletteSelectedIdx];
    closeModal('command-palette-modal');
    if (item) item.run();
  }
});

// --- Desktop / Tauri Bridge (no-op on Web) ---
function runDesktopAction(actionId) {
  switch (actionId) {
    case 'open-comic':
      document.getElementById('reader-file-input')?.click();
      break;
    case 'add-folder':
      if (window.PanelDesktop && typeof window.PanelDesktop.addFolder === 'function') {
        window.PanelDesktop.addFolder();
      } else {
        document.getElementById('reader-folder-input')?.click();
      }
      break;
    case 'command-palette':
      openCommandPalette();
      break;
    case 'toggle-fullscreen':
      if (!document.fullscreenElement) {
        document.documentElement.requestFullscreen?.().catch(() => {});
      } else {
        document.exitFullscreen?.().catch(() => {});
      }
      break;
    case 'toggle-sidebar':
      document.querySelector('.app-shell')?.classList.toggle('is-sidebar-collapsed');
      break;
    case 'rescan-library':
      if (window.PanelDesktop && typeof window.PanelDesktop.rescanAll === 'function') {
        window.PanelDesktop.rescanAll();
      } else {
        switchTab('reader');
        showToast('Use Settings → Library & Storage to pick or refresh your comics folder.');
      }
      break;
    case 'find-duplicates': {
      if (window.PanelDesktop && typeof window.PanelDesktop.findDuplicates === 'function') {
        window.PanelDesktop.findDuplicates();
        break;
      }
      const counts = new Map();
      for (const h of store.getReaderHistory()) {
        const key = PanelCore.cleanComicFileName(h.title || '').toLowerCase();
        if (key) counts.set(key, (counts.get(key) || 0) + 1);
      }
      const dupes = Array.from(counts.values()).filter((c) => c > 1).length;
      showToast(dupes ? `Found ${dupes} potential duplicate title(s) in Library.` : 'No duplicate comics found.');
      break;
    }
    case 'manage-folders':
      state.settingsPage = 'storage';
      switchTab('settings');
      break;
    case 'export-sync':
      state.settingsPage = 'data';
      switchTab('settings');
      break;
    case 'reader-prev':
      document.getElementById('btn-reader-prev')?.click();
      break;
    case 'reader-next':
      document.getElementById('btn-reader-next')?.click();
      break;
    case 'reader-mode': {
      const sel = document.getElementById('reader-mode-select');
      if (sel) {
        sel.selectedIndex = (sel.selectedIndex + 1) % sel.options.length;
        sel.dispatchEvent(new Event('change'));
      }
      break;
    }
    case 'reader-info': {
      if (window.PanelReader && typeof window.PanelReader.toggleInfoPanel === 'function') {
        window.PanelReader.toggleInfoPanel();
        break;
      }
      const docTitle = document.getElementById('reader-doc-title')?.textContent || '';
      const match = docTitle ? PanelCore.matchAgainstCatalog(docTitle, MARVEL_CATALOG) : null;
      if (match && match.item) openWikiModal(match.item);
      else document.getElementById('btn-reader-thumbs')?.click();
      break;
    }
    case 'shortcuts':
      if (window.PanelReader && typeof window.PanelReader.openShortcutsDialog === 'function') {
        window.PanelReader.openShortcutsDialog();
      } else {
        state.settingsPage = 'reading';
        switchTab('settings');
      }
      break;
    case 'about':
      showToast('Panel Desktop v0.3.0 · Comic Home, Guides & Reader');
      break;
    default:
      break;
  }
}

async function openLocalComicPath(filePath) {
  if (!filePath || typeof filePath !== 'string') return;
  if (!PanelCore.isAllowedComicFile(filePath)) {
    showToast('Rejected unsupported file type. Only .cbz, .cbr, .zip, and .pdf are allowed.', 'warning');
    return;
  }
  if (window.PanelReader && typeof window.PanelReader.openDesktopPath === 'function') {
    try {
      await window.PanelReader.openDesktopPath(filePath);
      return;
    } catch {}
  }
  const invoke = window.__TAURI__?.core?.invoke;
  if (!invoke) return;
  try {
    const bytes = await invoke('read_comic_file_bytes', { path: filePath });
    const uint8 = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
    const fileName = filePath.split(/[/\\]/).pop() || 'comic.cbz';
    const ext = (fileName.split('.').pop() || '').toLowerCase();
    const mime = ext === 'pdf'
      ? 'application/pdf'
      : (ext === 'cbr'
        ? 'application/vnd.comicbook-rar'
        : (ext === 'zip' ? 'application/zip' : 'application/vnd.comicbook+zip'));
    const file = new File([uint8], fileName, { type: mime });
    if (window.PanelReader && typeof window.PanelReader.handleFiles === 'function') {
      await window.PanelReader.handleFiles([file]);
    }
  } catch (err) {
    showToast(err?.message || String(err) || 'Could not open local comic file.', 'warning');
  }
}

if (typeof window !== 'undefined' && window.__TAURI_INTERNALS__) {
  document.body.classList.add('is-desktop');
  const meta = document.createElement('meta');
  meta.name = 'panel-platform';
  meta.content = 'desktop';
  document.head?.appendChild(meta);

  const tauriCore = window.__TAURI__?.core;
  const tauriEvent = window.__TAURI__?.event;

  if (tauriCore?.invoke) {
    tauriCore.invoke('set_window_theme', { theme: themeMode }).catch(() => {});
    tauriCore.invoke('take_launch_files')
      .then((paths) => {
        if (Array.isArray(paths)) {
          paths.forEach((p) => openLocalComicPath(p));
        }
      })
      .catch(() => {});
  }

  if (tauriEvent?.listen) {
    tauriEvent.listen('panel://menu-action', (ev) => {
      if (ev && typeof ev.payload === 'string') runDesktopAction(ev.payload);
    }).catch(() => {});

    tauriEvent.listen('panel://open-file', (ev) => {
      if (ev && typeof ev.payload === 'string') openLocalComicPath(ev.payload);
    }).catch(() => {});
  }

  import('./desktop-library.js')
    .then((mod) => {
      if (mod && typeof mod.initDesktopLibrary === 'function') {
        mod.initDesktopLibrary({ PanelCore, PanelApp: window.PanelApp, store });
      }
    })
    .catch(() => {});

  import('./desktop-extras.js')
    .then((mod) => {
      if (mod && typeof mod.initDesktopExtras === 'function') {
        mod.initDesktopExtras({ PanelCore, PanelApp: window.PanelApp, store });
      }
    })
    .catch(() => {});
}

if ('serviceWorker' in navigator && /^https?:$/.test(location.protocol) && !window.__TAURI_INTERNALS__) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register('./sw.js').catch(() => {});
  });
}
