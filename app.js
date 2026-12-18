(function () {
  const MARVEL_CATALOG = window.MARVEL_CATALOG;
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
        searchMeta: MARVEL_CATALOG.searchMeta || {}
      }];
  let ERAS = READING_GUIDES[0].eras;
  let ROADMAP = READING_GUIDES[0].roadmap;
  let TRACKS = READING_GUIDES[0].tracks;
  let SEARCH_META = READING_GUIDES[0].searchMeta;
  const GUIDE_KEY = 'panel_selected_guide_v1';

  const STORAGE_KEY = 'marvel_roadmap_read_v1';
  const BOOKMARK_KEY = 'marvel_roadmap_bookmarks_v1';
  const THEME_KEY = 'marvel_roadmap_theme_v1';
  const A11Y_KEY = 'marvel_roadmap_a11y_v1';
  const SOURCES_KEY = 'marvel_roadmap_sources_v1';
  const DB_SOURCES_KEY = 'marvel_roadmap_db_sources_v1';
  const ACCENT_KEY = 'marvel_roadmap_accent_v1';
  const VIEW_KEY = 'marvel_roadmap_view_v1';
  const THEME_MODE_KEY = 'panel_theme_mode_v1';
  const AMOLED_KEY = 'panel_amoled_v1';
  const PROFILE_KEY = 'panel_user_profile_v1';
  const RECENT_KEY = 'panel_recent_searches_v1';
  const SUGGESTED_KEY = 'panel_suggested_queries_v1';
  const SUGGESTED_TS_KEY = 'panel_suggested_queries_ts_v1';
  const MONTHS = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December'];

  const COMIC_PUBLISHERS = (MARVEL_CATALOG.publishers || []).map(p => ({
    id: p.id,
    name: p.name,
    shortName: p.shortName,
    tagline: p.tagline,
    accentHex: p.accentCss || `#${((p.accentHex || 0xFFC44545) & 0xFFFFFF).toString(16).padStart(6, '0')}`
  }));

  const AVATAR_PRESETS = MARVEL_CATALOG.avatarPresets || [];

  const FEATURED_COMIC_RUNS = MARVEL_CATALOG.featuredRuns || [];

  const BUILT_IN_SOURCES = [
    { id: 'getcomics', name: 'GetComics', urlTemplate: 'https://getcomics.org/?s={query}', isDirectDownload: false, enabled: true, builtIn: true },
    { id: 'comics_codes', name: 'Comics.codes', urlTemplate: 'https://comics.codes/?s={query}', isDirectDownload: false, enabled: true, builtIn: true }
  ];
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
    { id: 'wikipedia', name: 'Wikipedia', urlTemplate: 'https://en.wikipedia.org/wiki/Special:Search?search={query}', enabled: true, builtIn: true, publishers: [] }
  ];
  function filterDbSourcesForPublisher(list, publisherId) {
    return list.filter(s => s.enabled && (!s.publishers || !s.publishers.length || !publisherId || s.publishers.includes(publisherId)));
  }
  const SEARCH_ALIASES = [
    [/\bspidey\b/g, 'spider man'],
    [/\bspiderman\b/g, 'spider man'],
    [/\bxmen\b/g, 'x men'],
    [/\bironman\b/g, 'iron man'],
    [/\bantman\b/g, 'ant man'],
    [/\bwolvie\b/g, 'wolverine'],
    [/\bcap\b/g, 'captain america'],
    [/\bff\b/g, 'fantastic four'],
    [/\bdr\b/g, 'doctor'],
    [/\basm\b/g, 'amazing spider man']
  ];

  const SVG_CHECK = '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polyline points="20 6 9 17 4 12"/></svg>';
  const SVG_CIRCLE = '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" aria-hidden="true"><circle cx="12" cy="12" r="9"/></svg>';
  const SVG_BOOKMARK = '<svg width="13" height="13" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M19 21l-7-5-7 5V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2z"/></svg>';
  const SVG_BOOKMARK_FILL = '<svg width="13" height="13" viewBox="0 0 24 24" fill="currentColor" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M19 21l-7-5-7 5V5a2 2 0 0 1 2-2h10a2 2 0 0 1 2 2z"/></svg>';
  const SVG_SUN = '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="5"/><line x1="12" y1="1" x2="12" y2="3"/><line x1="12" y1="21" x2="12" y2="23"/><line x1="4.22" y1="4.22" x2="5.64" y2="5.64"/><line x1="18.36" y1="18.36" x2="19.78" y2="19.78"/><line x1="1" y1="12" x2="3" y2="12"/><line x1="21" y1="12" x2="23" y2="12"/><line x1="4.22" y1="19.78" x2="5.64" y2="18.36"/><line x1="18.36" y1="5.64" x2="19.78" y2="4.22"/></svg>';
  const SVG_MOON = '<svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z"/></svg>';

  function loadIdSet(key) {
    try {
      const saved = localStorage.getItem(key);
      if (saved) {
        const parsed = JSON.parse(saved);
        if (Array.isArray(parsed)) return new Set(parsed);
      }
    } catch (e) {}
    return new Set();
  }

  let readIds = loadIdSet(STORAGE_KEY);
  let savedIds = loadIdSet(BOOKMARK_KEY);

  let a11y = { fontScale: 'md', highContrast: false, dyslexia: false, reduceMotion: false };
  try {
    const rawA11y = JSON.parse(localStorage.getItem(A11Y_KEY) || '{}');
    if (rawA11y && typeof rawA11y === 'object') a11y = Object.assign(a11y, rawA11y);
  } catch (e) {}

  let accentTheme = 'crimson';
  try {
    const savedAccent = localStorage.getItem(ACCENT_KEY);
    if (['crimson', 'gold', 'cosmic', 'emerald', 'violet'].includes(savedAccent)) accentTheme = savedAccent;
  } catch (e) {}

  let themeMode = 'dark';
  try {
    themeMode = localStorage.getItem(THEME_MODE_KEY) || localStorage.getItem(THEME_KEY) || 'dark';
  } catch (e) {}

  let amoledDark = false;
  try {
    amoledDark = localStorage.getItem(AMOLED_KEY) === 'true';
  } catch (e) {}

  let userProfile = {
    displayName: 'Reader',
    avatarPresetId: 'spidey',
    customAvatarData: null,
    favoritePublishers: ['marvel', 'dc', 'dark_horse', 'image'],
    onboardingCompleted: false
  };
  try {
    const rawProf = JSON.parse(localStorage.getItem(PROFILE_KEY) || 'null');
    if (rawProf && typeof rawProf === 'object') userProfile = Object.assign(userProfile, rawProf);
  } catch (e) {}
  function saveUserProfile() {
    try { localStorage.setItem(PROFILE_KEY, JSON.stringify(userProfile)); } catch (e) {}
  }
  function getAvatarUrl(prof = userProfile) {
    if (prof.customAvatarData) return prof.customAvatarData;
    const preset = AVATAR_PRESETS.find(p => p.id === prof.avatarPresetId) || AVATAR_PRESETS[0];
    return preset.imageUrl;
  }

  let recentSearches = [];
  try {
    const rawRec = JSON.parse(localStorage.getItem(RECENT_KEY) || '[]');
    if (Array.isArray(rawRec)) recentSearches = rawRec;
  } catch (e) {}
  function addRecentSearch(q) {
    const clean = String(q || '').trim();
    if (!clean) return;
    recentSearches = [clean, ...recentSearches.filter(x => x.toLowerCase() !== clean.toLowerCase())].slice(0, 8);
    try { localStorage.setItem(RECENT_KEY, JSON.stringify(recentSearches)); } catch (e) {}
  }

  function getDynamicSuggestionsForPubs(pubs, maxCount = 8) {
    const pubSet = new Set(pubs && pubs.length ? pubs : ['marvel', 'dc']);
    const fromRuns = FEATURED_COMIC_RUNS.filter(r => pubSet.has(r.publisherId)).map(r => r.title.split('(')[0].trim());
    const fromGuides = READING_GUIDES.filter(g => pubSet.has(g.publisherId)).flatMap(g => (g.roadmap || []).slice(0, 4).map(m => m.title.split('(')[0].trim()));
    return Array.from(new Set(fromRuns.concat(fromGuides).filter(Boolean))).slice(0, maxCount);
  }
  const FALLBACK_SUGGESTIONS = getDynamicSuggestionsForPubs(['marvel', 'dc'], 6);
  let suggestedQueries = FALLBACK_SUGGESTIONS.slice();
  try {
    const rawSug = JSON.parse(localStorage.getItem(SUGGESTED_KEY) || '[]');
    if (Array.isArray(rawSug) && rawSug.length) suggestedQueries = rawSug;
  } catch (e) {}

  let defaultViewMode = 'timeline';
  try {
    const savedView = localStorage.getItem(VIEW_KEY);
    if (savedView === 'shelf' || savedView === 'timeline') defaultViewMode = savedView;
  } catch (e) {}

  function loadSources() {
    const savedById = new Map();
    const customList = [];
    try {
      const raw = JSON.parse(localStorage.getItem(SOURCES_KEY) || '[]');
      if (Array.isArray(raw)) {
        raw.forEach(s => {
          if (!s || !s.id || !s.name || !s.urlTemplate) return;
          if (s.builtIn) savedById.set(s.id, s);
          else customList.push({
            id: String(s.id),
            name: String(s.name),
            urlTemplate: String(s.urlTemplate),
            isDirectDownload: !!s.isDirectDownload,
            enabled: s.enabled !== false,
            builtIn: false
          });
        });
      }
    } catch (e) {}
    const mergedBuiltIns = BUILT_IN_SOURCES.map(def => {
      const saved = savedById.get(def.id);
      return saved ? Object.assign({}, def, { enabled: !!saved.enabled }) : Object.assign({}, def);
    });
    return mergedBuiltIns.concat(customList);
  }

  let comicSources = loadSources();
  function saveSources() {
    try { localStorage.setItem(SOURCES_KEY, JSON.stringify(comicSources)); } catch (e) {}
  }

  function loadDbSources() {
    const savedById = new Map();
    try {
      const raw = JSON.parse(localStorage.getItem(DB_SOURCES_KEY) || '[]');
      if (Array.isArray(raw)) {
        raw.forEach(s => { if (s && s.id) savedById.set(s.id, !!s.enabled); });
      }
    } catch (e) {}
    return BUILT_IN_DB_SOURCES.map(def => Object.assign({}, def, {
      enabled: savedById.has(def.id) ? savedById.get(def.id) : def.enabled
    }));
  }
  let dbSources = loadDbSources();
  function saveDbSources() {
    try { localStorage.setItem(DB_SOURCES_KEY, JSON.stringify(dbSources.map(s => ({ id: s.id, enabled: s.enabled })))); } catch (e) {}
  }

  function buildSourceUrl(template, query) {
    if (!template.includes('{query}')) return template;
    const enc = encodeURIComponent(query || '');
    return template.replace(/\{query\}/g, enc);
  }

  const wpSearchCache = new Map();
  const WP_STOP_WORDS = new Set(['the', 'and', 'of', 'in', 'to', 'for', 'a', 'an', 'on', 'at', 'by', 'with', 'vol', 'from', 'part']);
  function wpTokenize(str) {
    return stripHtml(str || '').toLowerCase().replace(/['’]/g, '').replace(/[^a-z0-9]+/g, ' ').trim().split(/\s+/).filter(Boolean);
  }
  function parseSourceQuery(fullTitleHint, yearHint) {
    const cleaned = (fullTitleHint || '').replace(/\([^)]*\)/g, ' ').replace(/\s+/g, ' ').trim();
    const volIssue = cleaned.match(/^(.+?)\s+Vol\.?\s*(\d+)\s+(\d+)\b/i);
    const hashIssue = !volIssue ? cleaned.match(/^(.+?)\s*#(\d+)\b/) : null;
    const series = volIssue ? volIssue[1].trim() : (hashIssue ? hashIssue[1].trim() : null);
    const volNum = volIssue ? parseInt(volIssue[2], 10) : null;
    const issueNum = volIssue ? parseInt(volIssue[3], 10) : (hashIssue ? parseInt(hashIssue[2], 10) : null);
    const ym = (yearHint || '').match(/\b(19\d\d|20\d\d)\b/) || (fullTitleHint || '').match(/\b(19\d\d|20\d\d)\b/);
    return { series, volNum, issueNum, targetYear: ym ? parseInt(ym[1], 10) : null };
  }

  function scoreWpCandidate(query, fullTitleHint, candidateTitleRaw, candidateUrl, yearHint) {
    const candTitle = stripHtml(candidateTitleRaw || '');
    const candLow = candTitle.toLowerCase();
    const qLow = (query || '').toLowerCase();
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
        const prefixTokens = wpTokenize(candLow.slice(0, idx)).filter(t => !prefixIgnore.has(t));
        if (prefixTokens.length) return -120;
      }
    }

    if (parsed.volNum != null) {
      const volMatches = Array.from(candLow.matchAll(/\bvol\.?\s*(\d+)(?:\s*[-–]\s*(\d+))?/gi));
      if (volMatches.length) {
        const coversVol = volMatches.some(m => {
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
        const coversIssue = hashMatches.some(m => {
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
        const nearYear = yrMatches.some(m => {
          const y1 = parseInt(m[1], 10);
          const y2 = m[2] ? parseInt(m[2], 10) : y1;
          return parsed.targetYear >= y1 - 5 && parsed.targetYear <= y2 + 5;
        });
        if (!nearYear) return -80;
      }
    }

    const qTokens = wpTokenize(query).filter(t => !WP_STOP_WORDS.has(t));
    const hintTokens = wpTokenize(fullTitleHint || '').filter(t => !WP_STOP_WORDS.has(t));
    const cTokens = new Set(wpTokenize(candTitle));
    const urlTokens = new Set(wpTokenize(candidateUrl.replace(/https?:\/\/[^/]+/, '')));
    if (!qTokens.length) return -100;
    const nonNum = qTokens.filter(t => !/^\d+$/.test(t));
    const matchedNonNum = nonNum.filter(t => cTokens.has(t) || urlTokens.has(t));
    if (nonNum.length && !matchedNonNum.length) return -50;
    if (nonNum.length >= 2 && (matchedNonNum.length / nonNum.length) < 0.6) {
      if (!candLow.includes(nonNum.join(' '))) return -20;
    }
    let score = matchedNonNum.length * 14;
    hintTokens.forEach(t => { if (!/^\d+$/.test(t) && cTokens.has(t)) score += 6; });
    if (parsed.issueNum != null && new RegExp(`(?:#|\\b)0*${parsed.issueNum}\\b`).test(candLow)) score += 32;
    if (parsed.targetYear != null && candLow.includes(String(parsed.targetYear))) score += 12;
    if (candLow.includes(nonNum.join(' '))) score += 15;
    return score;
  }

  async function resolveSourcePageUrl(src, query, preResolvedLinks, yearHint) {
    if (preResolvedLinks && preResolvedLinks[src.id]) return preResolvedLinks[src.id];
    const parsed = parseSourceQuery(query, yearHint);
    const displayFallback = (parsed.series && parsed.issueNum != null) ? `${parsed.series} #${parsed.issueNum}` : query;
    const fallback = buildSourceUrl(src.urlTemplate, displayFallback);
    const host = src.id === 'getcomics' ? 'getcomics.org' : (src.id === 'comics_codes' ? 'comics.codes' : null);
    if (!host) return fallback;
    const cleanQ = (displayFallback || '').replace(/\([^)]*\)/g, ' ').replace(/#/g, ' ').replace(/[:–—]/g, ' ').replace(/\s+/g, ' ').trim();
    if (!cleanQ) return fallback;
    const key = `${src.id}::${cleanQ.toLowerCase()}::${parsed.targetYear || ''}`;
    if (wpSearchCache.has(key)) return wpSearchCache.get(key);
    const candidates = Array.from(new Set([
      parsed.targetYear ? `${cleanQ} ${parsed.targetYear}` : null,
      cleanQ,
      cleanQ.split(' ').length > 4 ? cleanQ.split(' ').slice(0, 4).join(' ') : null
    ].filter(Boolean)));
    let bestUrl = null;
    let bestScore = 34;
    for (const q of candidates) {
      try {
        const r = await fetch(`https://${host}/wp-json/wp/v2/search?search=${encodeURIComponent(q)}&per_page=8&_fields=url,title`);
        if (!r.ok) continue;
        const arr = await r.json();
        if (Array.isArray(arr)) {
          for (const item of arr) {
            const s = scoreWpCandidate(q, query, item.title, item.url, yearHint);
            if (s > bestScore) { bestScore = s; bestUrl = item.url; }
          }
        }
        if (bestUrl && bestScore >= 45) break;
      } catch (e) {}
    }
    const out = bestUrl || fallback;
    wpSearchCache.set(key, out);
    return out;
  }

  async function triggerSourceAction(src, query, preResolvedLinks, yearHint) {
    const preUrl = preResolvedLinks && preResolvedLinks[src.id];
    let url = preUrl || buildSourceUrl(src.urlTemplate, query);
    let win = null;
    if (!src.isDirectDownload && !preUrl && (src.id === 'getcomics' || src.id === 'comics_codes')) {
      win = window.open('about:blank', '_blank');
      url = await resolveSourcePageUrl(src, query, preResolvedLinks, yearHint);
      if (win && !win.closed) {
        win.location.href = url;
        return;
      }
    }
    if (src.isDirectDownload) {
      const a = document.createElement('a');
      a.href = url;
      a.setAttribute('download', '');
      a.target = '_blank';
      a.rel = 'noopener noreferrer';
      document.body.appendChild(a);
      a.click();
      a.remove();
      showToast(`Starting download from ${src.name}...`);
    } else {
      window.open(url, '_blank', 'noopener,noreferrer');
    }
  }

  const nowDate = new Date();
  let state = {
    tab: 'home',
    homePublisher: 'all',
    settingsPage: 'hub',
    viewMode: defaultViewMode,
    trackId: 'all',
    eraFilter: 'all',
    verdictMode: 'all',
    statusFilter: 'all', // 'all' | 'unread' | 'done' | 'saved'
    searchQuery: '',
    liveSource: 'fandom',
    releasesLoaded: false,
    relYear: nowDate.getFullYear(),
    relMonth: nowDate.getMonth(),
    relFormat: 'all',
    relFilter: '',
    relItems: [],
    relContinue: null
  };

  let quizState = { exp: 'mcu', vibe: 'events', budget: 'core' };

  function escapeHtml(str) {
    return String(str == null ? '' : str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#39;');
  }

  function normalizeSearch(str) {
    let s = String(str || '').toLowerCase()
      .replace(/['’`]/g, '')
      .replace(/[^a-z0-9]+/g, ' ')
      .trim();
    for (let i = 0; i < SEARCH_ALIASES.length; i++) {
      s = s.replace(SEARCH_ALIASES[i][0], SEARCH_ALIASES[i][1]);
    }
    return s.replace(/\s+/g, ' ').trim();
  }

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
    if (total <= 6) return `~${total} issues`;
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
      if (!part) continue;
      if (/One-Shots|Minis/i.test(part)) continue;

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
          results.push({
            series: seriesName,
            yearHint,
            number: num,
            isAnnual,
            label: `${seriesName} #${num}`
          });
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
    } catch (e) {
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
      const found = sections.find(s => plotRe.test(stripHtml(s.line || '').trim()));
      if (!found || !found.index) return null;
      const txtRes = await fetch(`https://en.wikipedia.org/w/api.php?action=parse&page=${encodeURIComponent(wikiTitle)}&section=${encodeURIComponent(found.index)}&prop=text&redirects=1&format=json&origin=*`);
      if (!txtRes.ok) return null;
      const txtData = await txtRes.json();
      const html = (txtData.parse && txtData.parse.text && txtData.parse.text['*']) || '';
      if (!html) return null;
      const doc = new DOMParser().parseFromString(html, 'text/html');
      const paras = [];
      doc.querySelectorAll('p').forEach(p => {
        const clean = (p.textContent || '').replace(/\[\d+\]/g, '').replace(/\[citation needed\]/gi, '').replace(/\s+/g, ' ').trim();
        if (clean.length > 35) paras.push(clean);
      });
      const joined = paras.join('\n\n');
      if (!joined) return null;
      return joined.length > 2600 ? joined.slice(0, 2600).trim() + '...' : joined;
    } catch (e) {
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
        coverUrl = raw.replace(/\/scale-to-width-down\/\d+/, '');
      }
    }

    const getInfoboxByLabel = (labelText) => {
      const labels = Array.from(doc.querySelectorAll('.pi-data-label'));
      const found = labels.find(l => (l.textContent || '').trim().toLowerCase() === labelText.toLowerCase());
      const val = found && found.parentElement ? found.parentElement.querySelector('.pi-data-value') : null;
      if (!val) return null;
      const txt = (val.textContent || '').replace(/\[\d+\]/g, '').replace(/\s+/g, ' ').trim();
      return (txt && txt !== '—' && txt !== '-') ? txt : null;
    };

    // Strip infobox, TOC, and notice boxes before collecting section nodes
    const root = doc.querySelector('.mw-parser-output') || doc.body;
    const cleanDoc = root.cloneNode(true);
    cleanDoc.querySelectorAll('script, style, aside.portable-infobox, #toc, .toc, table.mbox, table.ambox, table.messagebox').forEach(el => el.remove());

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
      sec.nodes.forEach(node => {
        const targets = (node.tagName === 'H3' || node.tagName === 'H4' || node.tagName === 'P')
          ? [node]
          : Array.from(node.querySelectorAll('h3, h4, p'));
        targets.forEach(sub => {
          const t = (sub.textContent || '').replace(/\[\d+\]/g, '').replace(/\[edit\]/gi, '').replace(/\s+/g, ' ').trim();
          if (!t || t.endsWith(':') || boilerplateRe.test(t)) return;
          if (sub.tagName === 'H3' || sub.tagName === 'H4') secBlocks.push(`— ${t} —`);
          else if (t.length > 24) secBlocks.push(t);
        });
      });
      if (secBlocks.some(b => !b.startsWith('— '))) {
        if (multiStory && storyTitle) blocks.push(`— ${storyTitle} —`);
        blocks.push(...secBlocks);
      }
    }
    let synopsis = blocks.join('\n\n') || (getInfobox('Synopsis') || '');
    if (synopsis.length > 6000) synopsis = synopsis.slice(0, 6000).trim() + '...';

    const cleanLiNode = (li) => {
      const clone = li.cloneNode(true);
      const subItems = [];
      clone.querySelectorAll(':scope > ul > li, :scope > ol > li').forEach(sub => {
        const st = (sub.textContent || '').replace(/\[\d+\]/g, '').replace(/\s+/g, ' ').trim();
        if (st.length > 1) subItems.push(st);
      });
      clone.querySelectorAll('ul, ol').forEach(u => u.remove());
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
            const lis = Array.from(node.children).filter(el => el.tagName === 'LI');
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
            const lis = Array.from(node.children).filter(el => el.tagName === 'LI');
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
      sourceLabel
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
      } catch (e) {}

      // Smart search on that publisher's wiki only
      const searchCandidates = Array.from(new Set([
        !/\bVol\b/i.test(pageTitle) ? `${cleanedQuery} Vol 1 1` : null,
        (/\bVol\b/i.test(pageTitle) && !/\bVol\s+1\b/i.test(pageTitle)) ? `${cleanedQuery} Vol 1` : null,
        cleanedQuery
      ].filter(x => x && x !== pageTitle)));

      for (const q of searchCandidates) {
        try {
          const sRes = await fetch(`https://${host}/api.php?action=query&list=search&srsearch=${encodeURIComponent(q)}&srnamespace=0&srlimit=4&format=json&origin=*`);
          if (!sRes.ok) continue;
          const sData = await sRes.json();
          const hit = ((sData.query && sData.query.search) || []).find(x => !/\(disambiguation\)/i.test(x.title || ''));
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
        } catch (e) {}
      }
    }

    // Fallback to Wikipedia with real Plot/Synopsis section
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
            writers: null, pencilers: null, inkers: null, colorists: null, letterers: null, editors: null, coverArtists: null,
            synopsis: plotText || p.extract || 'No synopsis available.',
            appearances: [], notes: [], trivia: [], prev: null, next: null,
            url: p.fullurl || `https://en.wikipedia.org/wiki/${encodeURIComponent(resolvedTitle.replace(/ /g, '_'))}`,
            sourceLabel: 'Wikipedia'
          };
          issueDetailCache.set(cacheKey, detail);
          return detail;
        }
      }
    } catch (e) {}
    return null;
  }

  async function resolveVolumePrefix(series, yearHint, isAnnual) {
    const cacheKey = `${series.toLowerCase()}|${yearHint || ''}|${isAnnual}`;
    if (volumePrefixCache.has(cacheKey)) return volumePrefixCache.get(cacheKey);
    const q = `${series}${yearHint ? ' ' + yearHint : ''} Vol`;
    let resolved = `${series} Vol 1`;
    try {
      const url = `https://marvel.fandom.com/api.php?action=query&list=search&srsearch=${encodeURIComponent(q)}&srnamespace=0&srlimit=6&format=json&origin=*`;
      const res = await fetch(url);
      if (res.ok) {
        const data = await res.json();
        const arr = (data.query && data.query.search) || [];
        const targetNorm = normalizeSearch(series);
        for (const row of arr) {
          const m = String(row.title || '').match(/^(.+?\bVol\s+\d+)\b/i);
          if (!m) continue;
          const prefix = m[1];
          const baseNorm = normalizeSearch(prefix.split(/\bVol\b/i)[0]);
          if (baseNorm.includes(targetNorm) || targetNorm.includes(baseNorm)) {
            resolved = prefix;
            break;
          }
        }
      }
    } catch (e) {}
    volumePrefixCache.set(cacheKey, resolved);
    return resolved;
  }

  function toFullQualityCoverUrl(raw) {
    if (!raw) return null;
    return String(raw)
      .replace(/\/scale-to-width-down\/\d+/g, '')
      .replace(/\/window-crop\/[^?]+/g, '')
      .replace(/\/smart\/width\/\d+\/height\/\d+/g, '');
  }

  async function fetchBatchOfficialCovers(titles) {
    const officialCoverMap = new Map();
    const unique = Array.from(new Set(titles.filter(Boolean)));
    for (let i = 0; i < unique.length; i += 40) {
      const titleChunk = unique.slice(i, i + 40);
      try {
        const fileTitles = titleChunk.map(t => `File:${t.replace(/ /g, '_')}.jpg`);
        const imgApiUrl = `https://marvel.fandom.com/api.php?action=query&titles=${encodeURIComponent(fileTitles.join('|'))}&prop=imageinfo&iiprop=url&format=json&origin=*`;
        const res = await fetch(imgApiUrl);
        if (!res.ok) continue;
        const data = await res.json();
        const q = data.query || {};
        const normRev = new Map((q.normalized || []).map(n => [n.to, n.from]));
        Object.values(q.pages || {}).forEach(p => {
          const info = p.imageinfo && p.imageinfo[0];
          const url = toFullQualityCoverUrl(info && (info.url || info.thumburl));
          if (!url) return;
          const clean = String(p.title || '').replace(/^File:/i, '').replace(/\.jpg$/i, '').replace(/_/g, ' ');
          officialCoverMap.set(clean, url);
          const orig = normRev.get(p.title);
          if (orig) {
            const origClean = String(orig).replace(/^File:/i, '').replace(/\.jpg$/i, '').replace(/_/g, ' ');
            officialCoverMap.set(origClean, url);
          }
        });
      } catch (e) {}
    }
    return officialCoverMap;
  }

  async function resolveMilestoneIssues(parsedIssues, offset = 0, limit = 18) {
    const slice = parsedIssues.slice(offset, offset + limit);
    if (!slice.length) return [];

    const groupKeys = new Map();
    slice.forEach(it => {
      const k = `${it.series}|${it.yearHint || ''}|${it.isAnnual}`;
      if (!groupKeys.has(k)) groupKeys.set(k, it);
    });

    const prefixEntries = await Promise.all(
      Array.from(groupKeys.entries()).map(async ([k, it]) => [k, await resolveVolumePrefix(it.series, it.yearHint, it.isAnnual)])
    );
    const prefixMap = Object.fromEntries(prefixEntries);

    const candidates = slice.map(it => {
      const k = `${it.series}|${it.yearHint || ''}|${it.isAnnual}`;
      return { issue: it, cand: `${prefixMap[k] || (it.series + ' Vol 1')} ${it.number}` };
    });

    const thumbMap = new Map();
    const urlMap = new Map();
    const titleMap = new Map();
    const uniqueCands = Array.from(new Set(candidates.map(c => c.cand)));

    for (let i = 0; i < uniqueCands.length; i += 40) {
      const chunk = uniqueCands.slice(i, i + 40);
      try {
        const apiUrl = `https://marvel.fandom.com/api.php?action=query&titles=${encodeURIComponent(chunk.join('|'))}&prop=pageimages|info&piprop=original|thumbnail&pithumbsize=900&inprop=url&redirects=1&format=json&origin=*`;
        const res = await fetch(apiUrl);
        if (!res.ok) continue;
        const data = await res.json();
        const q = data.query || {};
        const normMap = new Map((q.normalized || []).map(n => [n.from, n.to]));
        const redirMap = new Map((q.redirects || []).map(r => [r.from, r.to]));
        const pagesByTitle = new Map();
        Object.values(q.pages || {}).forEach(p => {
          if (p.missing === undefined) pagesByTitle.set(p.title, p);
        });
        chunk.forEach(cand => {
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
      } catch (e) {}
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
        url: urlMap.get(cand) || `https://marvel.fandom.com/wiki/${encodeURIComponent(wikiTitle.replace(/ /g, '_'))}`
      };
    });
  }

  let ERA_MAP = Object.fromEntries(ERAS.map(e => [e.id, e]));
  const HAYSTACK_CACHE = new Map();
  function rebuildSearchIndex() {
    HAYSTACK_CACHE.clear();
    ERA_MAP = Object.fromEntries(ERAS.map(e => [e.id, e]));
    ROADMAP.forEach(item => {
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
        SEARCH_META[item.id] || ''
      ].join(' ');
      HAYSTACK_CACHE.set(item.id, normalizeSearch(raw));
    });
  }
  let selectedGuideId = (() => {
    try {
      const saved = localStorage.getItem(GUIDE_KEY);
      if (saved && READING_GUIDES.some(g => g.id === saved)) return saved;
    } catch (e) {}
    const favs = userProfile.favoritePublishers || [];
    const match = READING_GUIDES.find(g => favs.includes(g.publisherId));
    return (match || READING_GUIDES[0]).id;
  })();
  function getActiveGuide() {
    return READING_GUIDES.find(g => g.id === selectedGuideId) || READING_GUIDES[0];
  }
  function setActiveGuide(guideId, shouldRender = true) {
    const g = READING_GUIDES.find(x => x.id === guideId) || READING_GUIDES[0];
    selectedGuideId = g.id;
    try { localStorage.setItem(GUIDE_KEY, g.id); } catch (e) {}
    ERAS = g.eras;
    ROADMAP = g.roadmap;
    TRACKS = g.tracks;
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
    wrap.innerHTML = READING_GUIDES.map(g => {
      const done = g.roadmap.filter(m => readIds.has(m.id)).length;
      const total = g.roadmap.length;
      const active = g.id === selectedGuideId;
      return `<button type="button" class="pub-chip ${active ? 'is-active' : ''}" data-guide-pick="${escapeHtml(g.id)}">${escapeHtml(g.shortTitle)}${done > 0 ? ` · ${done}/${total}` : ''}</button>`;
    }).join('');
    wrap.querySelectorAll('[data-guide-pick]').forEach(btn => {
      btn.addEventListener('click', () => setActiveGuide(btn.getAttribute('data-guide-pick'), true));
    });
  }
  setActiveGuide(selectedGuideId, false);

  function persistRead() {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(Array.from(readIds))); } catch (e) {}
  }
  function persistBookmarks() {
    try { localStorage.setItem(BOOKMARK_KEY, JSON.stringify(Array.from(savedIds))); } catch (e) {}
  }

  function toggleRead(id) {
    if (readIds.has(id)) readIds.delete(id);
    else readIds.add(id);
    persistRead();
    updateStats();
    renderGuideSwitcher();
    renderRoadmap();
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
    try { localStorage.setItem(A11Y_KEY, JSON.stringify(a11y)); } catch (e) {}

    document.querySelectorAll('[data-font-size]').forEach(btn => {
      const active = btn.getAttribute('data-font-size') === a11y.fontScale;
      btn.classList.toggle('is-active', active);
      btn.setAttribute('aria-pressed', String(active));
    });
    document.getElementById('a11y-high-contrast').checked = !!a11y.highContrast;
    document.getElementById('a11y-dyslexia').checked = !!a11y.dyslexia;
    document.getElementById('a11y-reduce-motion').checked = !!a11y.reduceMotion;
  }

  function showToast(msg) {
    const el = document.getElementById('toast');
    el.textContent = msg;
    el.classList.remove('hidden');
    clearTimeout(window.__toastTimer);
    window.__toastTimer = setTimeout(() => el.classList.add('hidden'), 2400);
  }

  function applyAccent() {
    const root = document.documentElement;
    if (accentTheme && accentTheme !== 'crimson') root.setAttribute('data-accent', accentTheme);
    else root.removeAttribute('data-accent');
    try { localStorage.setItem(ACCENT_KEY, accentTheme); } catch (e) {}
    document.querySelectorAll('[data-accent-choice]').forEach(btn => {
      btn.classList.toggle('is-active', btn.getAttribute('data-accent-choice') === accentTheme);
    });
  }

  function syncThemeControls() {
    const isLight = document.documentElement.getAttribute('data-theme') === 'light';
    const btn = document.getElementById('btn-theme-toggle');
    if (btn) {
      btn.innerHTML = isLight ? SVG_MOON : SVG_SUN;
      btn.title = isLight ? 'Switch to Dark' : 'Switch to Light';
      btn.setAttribute('aria-label', btn.title);
    }
    document.querySelectorAll('[data-theme-choice]').forEach(b => {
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
    try {
      localStorage.setItem(THEME_MODE_KEY, themeMode);
      localStorage.setItem(THEME_KEY, useLight ? 'light' : 'dark');
      localStorage.setItem(AMOLED_KEY, String(!!amoledDark));
    } catch (e) {}
    syncThemeControls();
  }

  function toggleTheme(forceTheme) {
    if (forceTheme) {
      applyThemeMode(forceTheme);
      return;
    }
    const isLight = document.documentElement.getAttribute('data-theme') === 'light';
    applyThemeMode(isLight ? 'dark' : 'light');
  }

  function renderHeaderAvatar() {
    const img = document.getElementById('header-pfp-img');
    if (img) {
      img.src = getAvatarUrl();
      img.alt = userProfile.displayName || 'Profile';
    }
    const pfpBtn = document.getElementById('btn-open-settings');
    if (pfpBtn) pfpBtn.classList.toggle('is-active', state.tab === 'settings');
  }

  function renderHome() {
    const greetEl = document.getElementById('home-greeting');
    if (!greetEl) return;
    const hr = new Date().getHours();
    const g = hr < 12 ? 'Good morning' : (hr < 17 ? 'Good afternoon' : 'Good evening');
    greetEl.textContent = `${g}, ${userProfile.displayName || 'Reader'}`;

    const pubChipsEl = document.getElementById('home-pub-chips');
    if (pubChipsEl) {
      pubChipsEl.innerHTML = `<button type="button" data-home-pub="all" class="pub-chip ${state.homePublisher === 'all' ? 'is-active' : ''}">All Publishers</button>` +
        COMIC_PUBLISHERS.map(p => `
          <button type="button" data-home-pub="${p.id}" class="pub-chip ${state.homePublisher === p.id ? 'is-active' : ''}">
            <span class="pub-dot" style="background:${p.accentHex};"></span>
            <span>${escapeHtml(p.shortName)}</span>
          </button>
        `).join('');
      pubChipsEl.querySelectorAll('[data-home-pub]').forEach(btn => {
        btn.addEventListener('click', () => {
          state.homePublisher = btn.getAttribute('data-home-pub');
          renderHome();
        });
      });
    }

    const pubMap = Object.fromEntries(COMIC_PUBLISHERS.map(p => [p.id, p]));
    const favSet = new Set(userProfile.favoritePublishers || []);
    const filtered = state.homePublisher === 'all'
      ? FEATURED_COMIC_RUNS.slice().sort((a, b) => (favSet.has(b.publisherId) ? 1 : 0) - (favSet.has(a.publisherId) ? 1 : 0))
      : FEATURED_COMIC_RUNS.filter(r => r.publisherId === state.homePublisher);

    const hero = filtered[0] || FEATURED_COMIC_RUNS[0];
    const heroPub = pubMap[hero.publisherId];
    const heroSlot = document.getElementById('home-hero-slot');
    if (heroSlot) {
      heroSlot.innerHTML = `
        <div class="home-hero-card" id="home-hero-card">
          ${hero.coverUrl ? `<img class="home-hero-bg" src="${escapeHtml(hero.coverUrl)}" alt="${escapeHtml(hero.title)}" />` : ''}
          <div class="home-hero-scrim"></div>
          <div class="home-hero-body">
            ${heroPub ? `<span class="home-hero-badge" style="background:${heroPub.accentHex};">${escapeHtml(heroPub.shortName)} · ${escapeHtml(hero.year)}</span>` : ''}
            <h2 class="home-hero-title">${escapeHtml(hero.title)}</h2>
            <p class="home-hero-meta">${escapeHtml(hero.creator)} · ${escapeHtml(hero.issues)}</p>
            <div class="home-hero-actions">
              <button type="button" id="btn-home-hero-open" class="btn-cta">Read Info</button>
              <button type="button" id="btn-home-hero-rel" class="btn-subtle">New Pull List</button>
            </div>
          </div>
        </div>
      `;
      document.getElementById('home-hero-card').addEventListener('click', (e) => {
        if (e.target.id === 'btn-home-hero-rel') return;
        openIssueDetailModal(hero.wikiQuery, hero.coverUrl, null, null, hero.publisherId, hero.links);
      });
      document.getElementById('btn-home-hero-rel').addEventListener('click', (e) => {
        e.stopPropagation();
        switchTab('releases');
      });
    }

    const renderPosterCard = (run) => {
      const p = pubMap[run.publisherId];
      return `
        <button type="button" class="home-poster-card" data-run-id="${escapeHtml(run.id)}">
          <div class="home-poster-media">
            ${run.coverUrl ? `<img src="${escapeHtml(run.coverUrl)}" alt="${escapeHtml(run.title)}" loading="lazy" />` : ''}
            ${p ? `<span class="home-poster-pub">${escapeHtml(p.shortName)}</span>` : ''}
          </div>
          <span class="home-poster-title">${escapeHtml(run.title)}</span>
          <span class="home-poster-year">${escapeHtml(run.year)}</span>
        </button>
      `;
    };

    const bindRunCards = (container) => {
      if (!container) return;
      container.querySelectorAll('[data-run-id]').forEach(btn => {
        btn.addEventListener('click', () => {
          const r = FEATURED_COMIC_RUNS.find(x => x.id === btn.getAttribute('data-run-id'));
          if (r) openIssueDetailModal(r.wikiQuery, r.coverUrl, null, null, r.publisherId, r.links);
        });
      });
    };

    const featuredSlot = document.getElementById('home-featured-slot');
    if (featuredSlot) {
      const heading = state.homePublisher === 'all' ? 'Essential Series Across Publishers' : `${(pubMap[state.homePublisher] || {}).name || 'Featured'} Spotlight`;
      featuredSlot.innerHTML = `
        <div class="home-section-head"><h3 class="home-section-title">${escapeHtml(heading)}</h3></div>
        <div class="home-rail">${filtered.map(renderPosterCard).join('')}</div>
      `;
      bindRunCards(featuredSlot);
    }

    const pubsSlot = document.getElementById('home-publishers-slot');
    if (pubsSlot) {
      pubsSlot.innerHTML = `
        <div class="home-section-head"><h3 class="home-section-title">Browse Publishers</h3></div>
        <div class="home-rail">
          ${COMIC_PUBLISHERS.map(p => `
            <button type="button" class="pub-card" data-search-pub="${p.id}">
              <span class="pub-card-bar" style="background:${p.accentHex};"></span>
              <span class="pub-card-name">${escapeHtml(p.name)}</span>
              <span class="pub-card-tag">${escapeHtml(p.tagline)}</span>
            </button>
          `).join('')}
        </div>
      `;
      pubsSlot.querySelectorAll('[data-search-pub]').forEach(btn => {
        btn.addEventListener('click', () => {
          const p = pubMap[btn.getAttribute('data-search-pub')];
          if (!p) return;
          state.liveSource = p.id === 'dc' ? 'dc' : (p.id === 'marvel' ? 'fandom' : (p.id === 'image' ? 'image' : 'wiki'));
          document.querySelectorAll('[data-source]').forEach(b => b.classList.toggle('is-active', b.getAttribute('data-source') === state.liveSource));
          jumpToLiveSearch(p.shortName);
        });
      });
    }

    const dcSlot = document.getElementById('home-dc-slot');
    if (dcSlot) {
      if (state.homePublisher === 'all') {
        dcSlot.classList.remove('hidden');
        const dcRuns = FEATURED_COMIC_RUNS.filter(r => r.publisherId === 'dc');
        dcSlot.innerHTML = `
          <div class="home-section-head">
            <h3 class="home-section-title">DC Comics Essentials</h3>
            <button type="button" id="btn-home-dc-search" class="btn-subtle" style="min-height:30px;padding:4px 12px;font-size:12px;">Search DC →</button>
          </div>
          <div class="home-rail">${dcRuns.map(renderPosterCard).join('')}</div>
        `;
        bindRunCards(dcSlot);
        const dcBtn = document.getElementById('btn-home-dc-search');
        if (dcBtn) dcBtn.addEventListener('click', () => {
          state.liveSource = 'dc';
          document.querySelectorAll('[data-source]').forEach(b => b.classList.toggle('is-active', b.getAttribute('data-source') === 'dc'));
          jumpToLiveSearch('Batman');
        });
      } else {
        dcSlot.classList.add('hidden');
      }
    }

    const indieSlot = document.getElementById('home-indie-slot');
    if (indieSlot) {
      if (state.homePublisher === 'all') {
        indieSlot.classList.remove('hidden');
        const indieRuns = FEATURED_COMIC_RUNS.filter(r => ['dark_horse', 'image', 'idw', 'boom'].includes(r.publisherId));
        indieSlot.innerHTML = `
          <div class="home-section-head"><h3 class="home-section-title">Dark Horse, Image &amp; Indie Icons</h3></div>
          <div class="home-rail">${indieRuns.map(renderPosterCard).join('')}</div>
        `;
        bindRunCards(indieSlot);
      } else {
        indieSlot.classList.add('hidden');
      }
    }

    const guideSlot = document.getElementById('home-guide-slot');
    if (guideSlot) {
      if (state.homePublisher === 'all' || state.homePublisher === 'marvel') {
        guideSlot.classList.remove('hidden');
        const upNext = ROADMAP.filter(m => !readIds.has(m.id)).slice(0, 10);
        guideSlot.innerHTML = `
          <div class="home-section-head">
            <h3 class="home-section-title">Marvel Guide · Up Next</h3>
            <button type="button" id="btn-home-full-guide" class="btn-subtle" style="min-height:30px;padding:4px 12px;font-size:12px;">Full Guide →</button>
          </div>
          <div class="home-rail">
            ${upNext.map(m => `
              <button type="button" class="home-poster-card" data-guide-id="${escapeHtml(m.id)}">
                <div class="home-poster-media">
                  ${m.cover ? `<img src="${escapeHtml(m.cover)}" alt="${escapeHtml(m.title)}" loading="lazy" />` : coverFallbackHtml(m)}
                </div>
                <span class="home-poster-title">${escapeHtml(m.title)}</span>
                <span class="home-poster-year">${escapeHtml(m.year)}</span>
              </button>
            `).join('')}
          </div>
        `;
        guideSlot.querySelectorAll('[data-guide-id]').forEach(btn => {
          btn.addEventListener('click', () => {
            const item = ROADMAP.find(r => r.id === btn.getAttribute('data-guide-id'));
            if (item) openWikiModal(item);
          });
        });
        const fullBtn = document.getElementById('btn-home-full-guide');
        if (fullBtn) fullBtn.addEventListener('click', () => switchTab('roadmap'));
      } else {
        guideSlot.classList.add('hidden');
      }
    }
  }

  function renderMosaic() {
    const pickIds = ['m4', 'm3', 'm10', 'm17', 'm33'];
    const mosaic = document.getElementById('hero-mosaic');
    mosaic.innerHTML = pickIds.map(id => {
      const item = ROADMAP.find(r => r.id === id);
      if (!item || !item.cover) return '';
      return `
        <button type="button" class="fan-card" data-open-id="${item.id}" title="${escapeHtml(item.title)} (${escapeHtml(item.year)})">
          <div class="fan-poster">
            <img src="${item.cover}" alt="${escapeHtml(item.title)} cover" loading="eager" />
          </div>
          <div class="fan-year">${escapeHtml(item.year)}</div>
        </button>
      `;
    }).join('');

    mosaic.querySelectorAll('[data-open-id]').forEach(btn => {
      btn.addEventListener('click', () => {
        const item = ROADMAP.find(r => r.id === btn.getAttribute('data-open-id'));
        if (item) openWikiModal(item);
      });
    });
  }

  function renderTracks() {
    const bar = document.getElementById('tracks-bar');
    const banner = document.getElementById('track-banner');
    bar.innerHTML = TRACKS.map(t => {
      const count = t.ids ? `${t.ids.length} stops` : `${ROADMAP.length} stops`;
      const shortPitch = t.id === 'all' ? '1939 to Dec 2026 spine' : t.note.split('.')[0];
      const active = state.trackId === t.id;
      return `
        <button type="button" data-track-id="${t.id}" aria-pressed="${active}" class="track-card ${active ? 'is-active' : ''}">
          <div class="track-card-top">
            <span class="track-card-title">${escapeHtml(t.label)}</span>
            <span class="track-card-count">${count}</span>
          </div>
          <span class="track-card-pitch">${escapeHtml(shortPitch)}</span>
        </button>
      `;
    }).join('');

    const activeTrack = TRACKS.find(t => t.id === state.trackId);
    if (activeTrack && activeTrack.id !== 'all') {
      banner.innerHTML = `<strong>Start Here — ${escapeHtml(activeTrack.label)}:</strong> ${escapeHtml(activeTrack.note)}`;
      banner.classList.remove('hidden');
    } else {
      banner.classList.add('hidden');
    }

    bar.querySelectorAll('[data-track-id]').forEach(btn => {
      btn.addEventListener('click', () => {
        state.trackId = btn.getAttribute('data-track-id');
        renderTracks();
        renderRoadmap();
      });
    });
  }

  function populateEraDropdown() {
    const sel = document.getElementById('era-select');
    if (!sel) return;
    sel.innerHTML = '<option value="all">All Eras</option>';
    ERAS.forEach(era => {
      const opt = document.createElement('option');
      opt.value = era.id;
      opt.textContent = `${era.num}: ${era.title} (${era.years})`;
      sel.appendChild(opt);
    });
  }

  function updateStats() {
    const total = ROADMAP.length;
    const done = ROADMAP.filter(i => readIds.has(i.id)).length;
    const mustTotal = ROADMAP.filter(i => i.verdict === 'must').length;
    const mustDone = ROADMAP.filter(i => i.verdict === 'must' && readIds.has(i.id)).length;
    const pct = total > 0 ? Math.round((done / total) * 100) : 0;

    document.getElementById('stat-percent').textContent = pct + '%';
    document.getElementById('progress-bar').style.width = pct + '%';
    document.getElementById('stat-total').textContent = `${done} / ${total}`;
    document.getElementById('stat-must').textContent = `${mustDone} / ${mustTotal}`;
    document.getElementById('stat-saved').textContent = String(savedIds.size);
  }

  function renderEraRail(visibleEras) {
    const rail = document.getElementById('era-rail');
    rail.innerHTML = ERAS.filter(e => visibleEras.has(e.id)).map(era => {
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
      <span class="cover-fallback-badge">${escapeHtml(item.issueBadge || item.year)}</span>
      <span class="cover-fallback-title">${escapeHtml(item.title)}</span>
      <span class="cover-fallback-hint">Open details</span>
    </div>`;
  }

  function getFilteredRoadmap() {
    const track = TRACKS.find(t => t.id === state.trackId);
    const trackSet = track && track.ids ? new Set(track.ids) : null;
    const normQuery = normalizeSearch(state.searchQuery);
    const tokens = normQuery ? normQuery.split(' ') : [];

    return ROADMAP.filter(item => {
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
  }

  function syncResetVisibility() {
    const hasFilters = state.trackId !== 'all' || state.eraFilter !== 'all' ||
      state.verdictMode !== 'all' || state.statusFilter !== 'all' || state.searchQuery.trim().length > 0;
    document.getElementById('btn-clear-filters').classList.toggle('hidden', !hasFilters);
  }

  function jumpToLiveSearch(query) {
    switchTab('live');
    runLiveSearch(query);
  }

  function renderRoadmap() {
    const container = document.getElementById('roadmap-container');
    const qRaw = state.searchQuery.trim();
    const filtered = getFilteredRoadmap();
    const visibleEras = new Set(filtered.map(i => i.era));

    syncResetVisibility();

    const statusEl = document.getElementById('filter-status');
    let statusHtml = `<strong>${filtered.length}</strong> of ${ROADMAP.length} milestones · ${visibleEras.size} era${visibleEras.size === 1 ? '' : 's'}`;
    if (qRaw) {
      statusHtml += `<button type="button" id="btn-inline-live" class="inline-live-link">Search "${escapeHtml(qRaw)}" in Live DB →</button>`;
    }
    statusEl.innerHTML = statusHtml;
    const inlineBtn = document.getElementById('btn-inline-live');
    if (inlineBtn) inlineBtn.addEventListener('click', () => jumpToLiveSearch(qRaw));

    renderEraRail(visibleEras);

    if (filtered.length === 0) {
      container.innerHTML = `
        <div class="empty-state">
          <h3>No roadmap milestones match those filters.</h3>
          <p>Search the live Marvel database for minor characters, solo runs, or recent issues.</p>
          <div style="display: flex; flex-wrap: wrap; justify-content: center; gap: 10px;">
            ${qRaw ? `<button type="button" id="btn-empty-live" class="btn-cta">Search "${escapeHtml(qRaw)}" in Live DB →</button>` : ''}
            <button type="button" id="btn-empty-reset" class="btn-subtle">Reset Filters</button>
          </div>
        </div>
      `;
      const emptyLive = document.getElementById('btn-empty-live');
      if (emptyLive) emptyLive.addEventListener('click', () => jumpToLiveSearch(qRaw));
      const emptyReset = document.getElementById('btn-empty-reset');
      if (emptyReset) emptyReset.addEventListener('click', () => document.getElementById('btn-clear-filters').click());
      return;
    }

    const html = ERAS.filter(e => visibleEras.has(e.id)).map(era => {
      const items = filtered.filter(i => i.era === era.id);
      const eraAll = ROADMAP.filter(i => i.era === era.id);
      const eraDone = eraAll.filter(i => readIds.has(i.id)).length;
      const eraNum = String(ERAS.indexOf(era) + 1).padStart(2, '0');

      let bodyHtml = '';
      if (state.viewMode === 'shelf') {
        const posters = items.map(item => {
          const isDone = readIds.has(item.id);
          const vCls = verdictClass(item.verdict);
          const coverHtml = item.cover
            ? `<img src="${item.cover}" alt="${escapeHtml(item.title)} cover" loading="lazy" />`
            : coverFallbackHtml(item);
          return `
            <button type="button" id="milestone-${item.id}" class="shelf-card" data-open-modal="${item.id}">
              <div class="shelf-poster">
                ${coverHtml}
                <span class="shelf-badge-year">${escapeHtml(item.year)}</span>
                ${isDone ? `<span class="shelf-badge-done" title="Completed">${SVG_CHECK}</span>` : ''}
              </div>
              <span class="shelf-title">${escapeHtml(item.title)}</span>
              <span class="shelf-sub"><span class="dot ${vCls}"></span>${escapeHtml(item.verdictLabel)}</span>
            </button>
          `;
        }).join('');
        bodyHtml = `<div class="shelf-grid">${posters}</div>`;
      } else {
        const cards = items.map(item => {
          const isDone = readIds.has(item.id);
          const isSaved = savedIds.has(item.id);
          const vCls = verdictClass(item.verdict);
          const scope = estimateScope(item.issues);
          const cmroUrl = `https://cmro.travis-starnes.com/search.php?search=${encodeURIComponent(item.title.split('(')[0].trim())}`;
          const coverHtml = item.cover
            ? `<img src="${item.cover}" alt="${escapeHtml(item.title)} cover art" loading="lazy" />`
            : coverFallbackHtml(item);

          return `
            <article id="milestone-${item.id}" class="milestone-card ${vCls} ${isDone ? 'is-done' : ''}">
              <button type="button" class="cover-trigger" data-open-modal="${item.id}" aria-label="Open details for ${escapeHtml(item.title)}">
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
                  <button type="button" data-read-id="${item.id}" aria-pressed="${isDone}" class="btn-read-toggle ${isDone ? 'is-done' : ''}">
                    ${isDone ? SVG_CHECK : SVG_CIRCLE}
                    <span>${isDone ? 'Completed' : 'Mark Read'}</span>
                  </button>
                  <button type="button" data-save-id="${item.id}" aria-pressed="${isSaved}" class="btn-bookmark ${isSaved ? 'is-saved' : ''}">
                    ${isSaved ? SVG_BOOKMARK_FILL : SVG_BOOKMARK}
                    <span>${isSaved ? 'Saved' : 'Save'}</span>
                  </button>
                  <button type="button" data-open-modal="${item.id}" class="tool-btn">Details &amp; Wiki</button>
                  <a href="${cmroUrl}" target="_blank" rel="noopener noreferrer" class="tool-link">CMRO ↗</a>
                  <a href="https://marvelguides.com/comics-introduction" target="_blank" rel="noopener noreferrer" class="tool-link">Marvel Guides ↗</a>
                </div>
              </div>
            </article>
          `;
        }).join('');
        bodyHtml = `<div class="cards-stack">${cards}</div>`;
      }

      return `
        <section id="${era.id}" class="era-section">
          <div class="era-header">
            <div class="era-header-left">
              <span class="era-index">${eraNum}</span>
              <div>
                <div class="era-years">${escapeHtml(era.years)}</div>
                <h2 class="era-title">${escapeHtml(era.title)}</h2>
              </div>
            </div>
            <span class="era-progress">${eraDone} / ${eraAll.length} read</span>
          </div>
          <p class="era-overview">${escapeHtml(era.overview)}</p>
          ${bodyHtml}
        </section>
      `;
    }).join('');

    container.innerHTML = html;

    container.querySelectorAll('[data-read-id]').forEach(btn => {
      btn.addEventListener('click', () => toggleRead(btn.getAttribute('data-read-id')));
    });

    container.querySelectorAll('[data-save-id]').forEach(btn => {
      btn.addEventListener('click', () => toggleBookmark(btn.getAttribute('data-save-id')));
    });

    container.querySelectorAll('[data-open-modal]').forEach(btn => {
      btn.addEventListener('click', () => {
        const item = ROADMAP.find(r => r.id === btn.getAttribute('data-open-modal'));
        if (item) openWikiModal(item);
      });
    });
  }

  function openModal(id) {
    document.getElementById(id).classList.remove('hidden');
  }
  function closeModal(id) {
    document.getElementById(id).classList.add('hidden');
  }
  function closeAllModals() {
    closeModal('wiki-modal');
    closeModal('quiz-modal');
  }

  function setModalBackdrop(imageUrl) {
    const bg = document.getElementById('modal-hero-backdrop');
    if (bg) {
      bg.style.backgroundImage = imageUrl ? `url("${imageUrl.replace(/"/g, '%22')}")` : 'none';
    }
  }

  function renderSourcesActionBox(query, publisherId) {
    const enabled = comicSources.filter(s => s.enabled);
    const enabledDb = filterDbSourcesForPublisher(dbSources, publisherId);
    const chips = enabled.map(s => `
      <button type="button" class="release-action-chip" data-src-id="${escapeHtml(s.id)}">
        ⬇ ${escapeHtml(s.name)} ↗
      </button>
    `).join('');
    const dbChips = enabledDb.map(s => `
      <button type="button" class="release-action-chip" data-db-src-id="${escapeHtml(s.id)}">
        ${escapeHtml(s.name)} ↗
      </button>
    `).join('');
    return `
      <div class="sources-action-box">
        <div class="sources-action-title">Download Comics</div>
        <div style="display:flex;flex-wrap:wrap;gap:8px;align-items:center;">
          ${chips || '<span style="font-size:12px;color:var(--muted);">No download sources enabled.</span>'}
          <button type="button" class="release-action-chip" data-go-settings="1">+ Manage</button>
        </div>
        ${dbChips ? `<div class="sources-action-title" style="margin-top:8px;">Database &amp; Reference</div><div style="display:flex;flex-wrap:wrap;gap:8px;align-items:center;">${dbChips}</div>` : ''}
      </div>
    `;
  }

  function bindSourcesActionBox(container, query, preResolvedLinks, yearHint) {
    container.querySelectorAll('[data-src-id]').forEach(btn => {
      btn.addEventListener('click', () => {
        const src = comicSources.find(s => s.id === btn.getAttribute('data-src-id'));
        if (src) triggerSourceAction(src, query, preResolvedLinks, yearHint);
      });
    });
    container.querySelectorAll('[data-db-src-id]').forEach(btn => {
      btn.addEventListener('click', () => {
        const src = dbSources.find(s => s.id === btn.getAttribute('data-db-src-id'));
        if (src) triggerSourceAction(src, query);
      });
    });
    container.querySelectorAll('[data-go-settings]').forEach(btn => {
      btn.addEventListener('click', () => {
        closeAllModals();
        switchTab('settings');
      });
    });
  }

  async function openIssueDetailModal(titleOrUrl, thumbHint, fallbackUrl, parentMilestone, publisherId, preResolvedLinks) {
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
        ['Editors', detail.editors]
      ].filter(([, val]) => !!val) : [];

      const renderCollapsible = (titleText, itemsArr, openByDefault) => {
        if (!itemsArr || !itemsArr.length) return '';
        return `
          <details class="issue-section-box" ${openByDefault ? 'open' : ''}>
            <summary>${escapeHtml(titleText)} (${itemsArr.length})</summary>
            <ul>
              ${itemsArr.map(x => `<li>${escapeHtml(x)}</li>`).join('')}
            </ul>
          </details>
        `;
      };

      body.innerHTML = `
        <div class="wiki-detail">
          <div class="wiki-poster">
            ${cover
              ? `<img src="${escapeHtml(cover)}" alt="${escapeHtml(title)} cover" />`
              : `<div class="cover-fallback"><span class="cover-fallback-badge">Issue</span><span class="cover-fallback-title">${escapeHtml(title)}</span><span class="cover-fallback-hint">Marvel DB</span></div>`}
          </div>
          <div style="flex:1;min-width:0;display:flex;flex-direction:column;gap:12px;">
            ${loading ? '<p style="margin:0;font-size:12px;color:var(--muted);">Fetching full issue data...</p>' : ''}
            ${errorMsg ? `<p style="margin:0;font-size:12px;color:var(--gold);">${escapeHtml(errorMsg)}</p>` : ''}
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
                <p style="margin:0;font-size:14px;color:var(--ink-2);line-height:1.65;white-space:pre-line;">${escapeHtml(detail.synopsis)}</p>
              </div>
              ${renderCollapsible('Characters & Appearances', detail.appearances, true)}
              ${renderCollapsible('Continuity & Notes', detail.notes, false)}
              ${renderCollapsible('Trivia', detail.trivia, false)}
            ` : ''}
            ${renderSourcesActionBox(title, effectivePub)}
            <div class="card-toolbar">
              <a href="${escapeHtml(targetUrl)}" target="_blank" rel="noopener noreferrer" class="tool-btn">Open on ${escapeHtml(openLabel)} ↗</a>
              <button type="button" id="btn-issue-copy-title" class="tool-btn">Copy Title</button>
            </div>
          </div>
        </div>
        ${detail && (detail.prev || detail.next) ? `
          <div class="issue-nav-row">
            <div>
              ${detail.prev ? `<button type="button" id="btn-issue-prev" class="tool-btn">← ${escapeHtml(detail.prev.label)}</button>` : ''}
            </div>
            <div>
              ${detail.next ? `<button type="button" id="btn-issue-next" class="tool-btn">${escapeHtml(detail.next.label)} →</button>` : ''}
            </div>
          </div>
        ` : ''}
      `;

      bindSourcesActionBox(body, title, preResolvedLinks, (detail && (detail.releaseDate || detail.coverDate)) || (parentMilestone && parentMilestone.year) || null);
      const copyBtn = document.getElementById('btn-issue-copy-title');
      if (copyBtn) {
        copyBtn.addEventListener('click', () => {
          if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(title).then(() => showToast('Issue title copied!'));
          }
        });
      }
      if (detail && detail.prev) {
        const prevBtn = document.getElementById('btn-issue-prev');
        if (prevBtn) prevBtn.addEventListener('click', () => openIssueDetailModal(detail.prev.title, null, null, parentMilestone, effectivePub));
      }
      if (detail && detail.next) {
        const nextBtn = document.getElementById('btn-issue-next');
        if (nextBtn) nextBtn.addEventListener('click', () => openIssueDetailModal(detail.next.title, null, null, parentMilestone, effectivePub));
      }
    };

    renderIssueBody(null, true, null);
    openModal('wiki-modal');

    try {
      const detail = await fetchIssueDetail(titleOrUrl, fallbackUrl, effectivePub);
      if (!detail) {
        renderIssueBody(null, false, `Could not parse detailed issue data. You can open the page on ${initialSourceLabel} or search via your sources below.`);
      } else {
        renderIssueBody(detail, false, null);
      }
    } catch (err) {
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
              <span style="font-size:11px;color:var(--muted);">Loading covers...</span>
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
            <span style="font-size:11px;color:var(--muted);">Tap any issue for full credits &amp; synopsis</span>
          </div>
          <div class="issues-strip">
            ${resolvedIssues.map((iss, idx) => `
              <button type="button" class="issue-mini-card" data-run-issue-idx="${idx}">
                <div class="issue-mini-poster">
                  ${iss.thumb
                    ? `<img src="${escapeHtml(iss.thumb)}" alt="${escapeHtml(iss.displayLabel)}" loading="lazy" />`
                    : `<div class="cover-fallback"><span class="cover-fallback-badge">#</span><span class="cover-fallback-title" style="font-size:12px;">${escapeHtml(iss.displayLabel)}</span></div>`}
                </div>
                <span class="issue-mini-label">${escapeHtml(iss.displayLabel)}</span>
              </button>
            `).join('')}
            ${hasMore ? `<button type="button" id="btn-load-more-run-issues" class="issue-load-more-card">${issuesLoading ? 'Loading...' : `+ Load More (${parsedIssues.length - resolvedIssues.length})`}</button>` : ''}
          </div>
        </div>
      `;

      const activePub = getActiveGuide().publisherId;
    stripWrap.querySelectorAll('[data-run-issue-idx]').forEach(btn => {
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
          ${thumb ? `<div class="wiki-poster"><img src="${escapeHtml(thumb)}" alt="${escapeHtml(item.title)}" /></div>` : ''}
          <div style="flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 10px;">
            <div style="display: flex; flex-wrap: wrap; gap: 6px; align-items: center;">
              <span class="verdict-pill ${vCls}">${escapeHtml(item.verdictLabel)}</span>
              <span class="scope-pill">${escapeHtml(estimateScope(item.issues))}</span>
            </div>
            <div class="m-issues">${escapeHtml(item.issues)}</div>
            ${note ? `<p style="margin: 0; font-size: 12px; color: var(--muted);">${escapeHtml(note)}</p>` : ''}
            <p style="margin: 0; font-size: 14px; color: var(--ink-2); line-height: 1.6;">${escapeHtml(extract.slice(0, 900))}${extract.length > 900 ? '...' : ''}</p>
            <div class="skip-callout ${vCls}"><strong>Skip guidance:</strong> ${escapeHtml(item.skipNote)}</div>
            <div class="card-toolbar" style="margin-top: 6px;">
              <button type="button" id="modal-read-btn" aria-pressed="${isDone}" class="btn-read-toggle ${isDone ? 'is-done' : ''}">
                ${isDone ? SVG_CHECK : SVG_CIRCLE}
                <span>${isDone ? 'Completed' : 'Mark Read'}</span>
              </button>
              <button type="button" id="modal-save-btn" aria-pressed="${isSaved}" class="btn-bookmark ${isSaved ? 'is-saved' : ''}">
                ${isSaved ? SVG_BOOKMARK_FILL : SVG_BOOKMARK}
                <span>${isSaved ? 'Saved' : 'Save'}</span>
              </button>
              <button type="button" id="modal-add-list-btn" class="tool-btn">+ Add to List</button>
              <a href="${escapeHtml(fullUrl)}" target="_blank" rel="noopener noreferrer" class="btn-cta" style="text-decoration: none; min-height: 34px; padding: 4px 14px; font-size: 12px;">Wikipedia ↗</a>
            </div>
            <div id="modal-list-picker" class="hidden"></div>
            ${renderSourcesActionBox(baseTitle, getActiveGuide().publisherId)}
          </div>
        </div>
        <div id="milestone-issues-strip-wrap"></div>
      `;

      bindSourcesActionBox(body, baseTitle, item.links, item.year);
      renderIssuesStrip();

      document.getElementById('modal-read-btn').addEventListener('click', (e) => {
        const nowDone = toggleRead(item.id);
        const btn = e.currentTarget;
        btn.classList.toggle('is-done', nowDone);
        btn.setAttribute('aria-pressed', String(nowDone));
        btn.innerHTML = `${nowDone ? SVG_CHECK : SVG_CIRCLE}<span>${nowDone ? 'Completed' : 'Mark Read'}</span>`;
      });

      document.getElementById('modal-save-btn').addEventListener('click', (e) => {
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
              title: item.title
            }, (msg) => showToast(msg));
          }
        });
      }
    };

    renderModalContent(item.cover, item.summary, `https://en.wikipedia.org/wiki/${encodeURIComponent(item.wiki)}`, 'Loading live Wikipedia details...');
    openModal('wiki-modal');

    if (parsedIssues.length > 1) {
      resolveMilestoneIssues(parsedIssues, 0, 18).then(batch => {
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
      if (!res.ok) throw new Error('HTTP ' + res.status);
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
    } catch (err) {
      renderModalContent(item.cover, item.summary, `https://en.wikipedia.org/wiki/${encodeURIComponent(item.wiki)}`, 'Live Wikipedia unavailable; showing local archive summary.');
    }
  }

  // Personalized Starting Point Quiz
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

    const track = TRACKS.find(t => t.id === trackId) || TRACKS[0];
    const firstId = track.ids ? track.ids[0] : 'm3';
    const firstItem = ROADMAP.find(r => r.id === firstId) || ROADMAP[0];
    return { track, verdictMode, firstItem };
  }

  function renderQuiz() {
    const body = document.getElementById('quiz-body');
    const rec = computeQuizResult();

    const optBtn = (group, val, label) =>
      `<button type="button" data-qgroup="${group}" data-qval="${val}" class="quiz-opt ${quizState[group] === val ? 'is-selected' : ''}">${label}</button>`;

    body.innerHTML = `
      <div class="quiz-q">
        <p class="quiz-q-title">1. How familiar are you with Marvel comics?</p>
        <div class="quiz-opts">
          ${optBtn('exp', 'new', 'Brand New Reader')}
          ${optBtn('exp', 'mcu', 'Watched the MCU')}
          ${optBtn('exp', 'casual', 'Read Some Runs')}
          ${optBtn('exp', 'all', 'Full History Buff')}
        </div>
      </div>
      <div class="quiz-q">
        <p class="quiz-q-title">2. What sounds most exciting right now?</p>
        <div class="quiz-opts">
          ${optBtn('vibe', 'events', 'Big Avengers Events')}
          ${optBtn('vibe', 'spidey', 'Spider-Man & Noir')}
          ${optBtn('vibe', 'xmen', 'X-Men & Mutants')}
          ${optBtn('vibe', 'cosmic', 'Cosmic & Thanos')}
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
        <button type="button" id="btn-apply-quiz" class="btn-cta">Start This Path →</button>
      </div>
    `;

    body.querySelectorAll('[data-qgroup]').forEach(btn => {
      btn.addEventListener('click', () => {
        quizState[btn.getAttribute('data-qgroup')] = btn.getAttribute('data-qval');
        renderQuiz();
      });
    });

    document.getElementById('btn-apply-quiz').addEventListener('click', () => {
      state.trackId = rec.track.id;
      state.verdictMode = rec.verdictMode;
      state.eraFilter = 'all';
      state.statusFilter = 'all';
      document.getElementById('era-select').value = 'all';
      document.getElementById('status-select').value = 'all';
      document.getElementById('verdict-pills').querySelectorAll('[data-verdict]').forEach(b => {
        b.classList.toggle('is-active', b.getAttribute('data-verdict') === rec.verdictMode);
      });
      closeModal('quiz-modal');
      switchTab('roadmap');
      renderTracks();
      renderRoadmap();
      const target = document.getElementById('milestone-' + rec.firstItem.id);
      if (target) target.scrollIntoView({ behavior: 'smooth', block: 'center' });
      showToast(`Track set: ${rec.track.label}`);
    });
  }

  // Monthly Releases
  function populateReleaseSelectors() {
    const mSel = document.getElementById('rel-month');
    const ySel = document.getElementById('rel-year');
    mSel.innerHTML = MONTHS.map((m, idx) => `<option value="${idx}">${m}</option>`).join('');
    const maxY = nowDate.getFullYear() + 1;
    const years = [];
    for (let y = maxY; y >= 2020; y--) years.push(`<option value="${y}">${y}</option>`);
    ySel.innerHTML = years.join('');
    mSel.value = String(state.relMonth);
    ySel.value = String(state.relYear);
  }

  function renderReleasesGrid() {
    const grid = document.getElementById('releases-grid');
    const status = document.getElementById('rel-status');
    const moreWrap = document.getElementById('rel-more-wrap');
    const heading = document.getElementById('rel-heading');
    const monthName = MONTHS[state.relMonth];
    heading.textContent = `${monthName} ${state.relYear} Pull List`;

    const q = state.relFilter.trim().toLowerCase();
    const list = state.relItems.filter(it => {
      const isCol = /\b(TPB|HC|Omnibus|Epic Collection|Compendium)\b/i.test(it.title);
      if (state.relFormat === 'single' && isCol) return false;
      if (state.relFormat === 'collection' && !isCol) return false;
      if (q && !it.title.toLowerCase().includes(q)) return false;
      return true;
    });

    status.innerHTML = `Showing <strong>${list.length}</strong> releases for <strong>${escapeHtml(monthName)} ${state.relYear}</strong> <a href="https://www.marvel.com/comics/calendar" target="_blank" rel="noopener noreferrer" class="inline-live-link" style="text-decoration: none;">Marvel.com Calendar ↗</a>`;

    if (!list.length) {
      grid.innerHTML = `
        <div class="empty-state" style="grid-column: 1 / -1;">
          <h3>No releases matched for ${escapeHtml(monthName)} ${state.relYear}.</h3>
          <p>Switch format filters, try another month, or check Marvel.com directly.</p>
        </div>
      `;
    } else {
      const dlSources = comicSources.filter(s => s.enabled && s.isDirectDownload);
      grid.innerHTML = list.map((it, idx) => {
        const isCollection = /\b(TPB|HC|Omnibus|Epic Collection|Compendium)\b/i.test(it.title);
        const tag = isCollection ? 'Collection' : 'Single';
        return `
          <article class="release-card">
            <button type="button" class="release-poster" data-open-rel-idx="${idx}" aria-label="View details for ${escapeHtml(it.title)}">
              ${it.thumb
                ? `<img src="${escapeHtml(it.thumb)}" alt="${escapeHtml(it.title)} cover" loading="lazy" />`
                : `<div class="cover-fallback"><span class="cover-fallback-badge">${escapeHtml(monthName.slice(0, 3))} ${state.relYear}</span><span class="cover-fallback-title">${escapeHtml(it.title)}</span><span class="cover-fallback-hint">Open Details</span></div>`}
              <div class="release-poster-scrim"></div>
              <span class="release-tag-badge ${isCollection ? 'is-col' : ''}">${tag}</span>
              <span class="release-open-hint">Details</span>
            </button>
            <button type="button" class="release-title-btn" data-open-rel-idx="${idx}">${escapeHtml(it.title)}</button>
            <div class="release-links">
              <button type="button" class="release-action-chip" data-open-rel-idx="${idx}">Details</button>
              ${dlSources.length ? `<button type="button" class="release-action-chip" data-dl-rel-idx="${idx}">⬇ ${escapeHtml(dlSources[0].name)}</button>` : ''}
            </div>
          </article>
        `;
      }).join('');

      grid.querySelectorAll('[data-open-rel-idx]').forEach(btn => {
        btn.addEventListener('click', () => {
          const item = list[parseInt(btn.getAttribute('data-open-rel-idx'), 10)];
          if (item) openIssueDetailModal(item.title, item.thumb, item.url, null, item.publisherId);
        });
      });
      grid.querySelectorAll('[data-dl-rel-idx]').forEach(btn => {
        btn.addEventListener('click', () => {
          const item = list[parseInt(btn.getAttribute('data-dl-rel-idx'), 10)];
          if (item && dlSources.length) triggerSourceAction(dlSources[0], item.title);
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
      let url = `https://${spec.host}/api.php?action=query&generator=categorymembers&gcmtitle=${encodeURIComponent(cat)}&gcmnamespace=0&gcmlimit=${limit}&prop=pageimages|info&piprop=original|thumbnail&pithumbsize=900&inprop=url&format=json&origin=*`;
      if (continueToken) url += `&gcmcontinue=${encodeURIComponent(continueToken)}`;
      const res = await fetch(url).catch(() => null);
      if (!res || !res.ok) continue;
      const data = await res.json();
      const rawPages = Object.values((data.query && data.query.pages) || {})
        .sort((a, b) => a.title.localeCompare(b.title))
        .map(p => ({
          title: p.title,
          thumb: toFullQualityCoverUrl((p.original && p.original.source) || (p.thumbnail && p.thumbnail.source)),
          url: p.fullurl || `https://${spec.host}/wiki/${encodeURIComponent(p.title.replace(/ /g, '_'))}`,
          publisherId: pub
        }));
      if (!rawPages.length) continue;
      if (spec.host === 'marvel.fandom.com') {
        const officialCovers = await fetchBatchOfficialCovers(rawPages.map(p => p.title));
        rawPages.forEach(p => { p.thumb = officialCovers.get(p.title) || p.thumb; });
      }
      return {
        items: rawPages,
        next: (data.continue && data.continue.gcmcontinue) ? data.continue.gcmcontinue : null
      };
    }
    return { items: [], next: null };
  }

  async function loadMonthlyReleases(append) {
    const grid = document.getElementById('releases-grid');
    const monthName = MONTHS[state.relMonth];
    document.getElementById('rel-heading').textContent = `${monthName} ${state.relYear} Pull List`;
    if (!append) {
      state.relItems = [];
      state.relContinue = null;
      grid.innerHTML = `<div class="empty-state" style="grid-column: 1 / -1;">Loading ${escapeHtml(monthName)} ${state.relYear} releases...</div>`;
    }

    try {
      const favs = (userProfile.favoritePublishers || []).filter(p => !!releaseCategoryForPub(p, state.relYear, monthName));
      const pubs = favs.length ? favs : ['marvel'];
      if (pubs.length === 1) {
        const res = await fetchPubReleases(pubs[0], state.relYear, monthName, 24, append ? state.relContinue : null);
        state.relItems = append ? state.relItems.concat(res.items) : res.items;
        state.relContinue = res.next;
      } else {
        const perPub = Math.max(8, Math.floor(24 / pubs.length));
        const batches = await Promise.all(pubs.map(p => fetchPubReleases(p, state.relYear, monthName, perPub, null).catch(() => ({ items: [] }))));
        const interleaved = [];
        const maxLen = Math.max(...batches.map(b => b.items.length));
        for (let i = 0; i < maxLen; i++) {
          batches.forEach(b => { if (i < b.items.length) interleaved.push(b.items[i]); });
        }
        state.relItems = interleaved;
        state.relContinue = null;
      }
      state.releasesLoaded = true;
      renderReleasesGrid();
    } catch (err) {
      grid.innerHTML = `
        <div class="empty-state" style="grid-column: 1 / -1;">
          <h3>Could not reach Marvel Database live feed.</h3>
          <p>Check your connection or browse directly on external release trackers.</p>
          <div style="display: flex; justify-content: center; gap: 10px; flex-wrap: wrap;">
            <a href="https://www.marvel.com/comics/calendar" target="_blank" rel="noopener noreferrer" class="btn-cta">Marvel Release Calendar ↗</a>
            <a href="https://leagueofcomicgeeks.com/comics/new-comics" target="_blank" rel="noopener noreferrer" class="btn-subtle">League of Comic Geeks ↗</a>
          </div>
        </div>
      `;
    }
  }

  function stripHtml(html) {
    const tmp = document.createElement('div');
    tmp.innerHTML = html || '';
    return tmp.textContent || tmp.innerText || '';
  }

  function renderSuggestedChips() {
    const wrap = document.getElementById('suggested-chips');
    if (!wrap) return;
    wrap.innerHTML = suggestedQueries.map(q =>
      `<button type="button" data-quick="${escapeHtml(q)}" class="quick-chip">${escapeHtml(q)}</button>`
    ).join('');
    wrap.querySelectorAll('[data-quick]').forEach(chip => {
      chip.addEventListener('click', () => runLiveSearch(chip.getAttribute('data-quick')));
    });
  }

  function rankSeriesSuggestions(titles, maxCount = 8) {
    const counts = new Map();
    const display = new Map();
    const noise = /\b(TPB|HC|Omnibus|Compendium|Epic Collection|Variant|Facsimile|Annual)\b/i;
    for (const raw of titles) {
      if (noise.test(raw)) continue;
      const cleaned = raw
        .replace(/\s+Vol\s+\d+.*$/i, '')
        .replace(/\s+#\d+.*$/, '')
        .replace(/\s*\([^)]*\)/g, '')
        .replace(/\s+/g, ' ')
        .trim();
      if (cleaned.length < 3) continue;
      const key = cleaned.toLowerCase();
      if (!display.has(key)) display.set(key, cleaned);
      counts.set(key, (counts.get(key) || 0) + 1);
    }
    return Array.from(counts.entries())
      .sort((a, b) => b[1] - a[1])
      .slice(0, maxCount)
      .map(([k]) => display.get(k));
  }

  async function refreshSuggestedQueriesIfStale(force = false) {
    const staleMs = 12 * 60 * 60 * 1000;
    let lastTs = 0;
    try { lastTs = parseInt(localStorage.getItem(SUGGESTED_TS_KEY) || '0', 10) || 0; } catch (e) {}
    if (!force && Date.now() - lastTs < staleMs && suggestedQueries.length) return;
    try {
      const y = nowDate.getFullYear();
      const m = MONTHS[nowDate.getMonth()];
      const pubs = (userProfile.favoritePublishers && userProfile.favoritePublishers.length) ? userProfile.favoritePublishers : ['marvel', 'dc'];
      const fetchCatTitles = async (pub) => {
        const spec = releaseCategoryForPub(pub, y, m);
        if (!spec) return [];
        for (const cat of spec.cats) {
          const u = `https://${spec.host}/api.php?action=query&list=categorymembers&cmtitle=${encodeURIComponent(cat)}&cmnamespace=0&cmsort=timestamp&cmdir=desc&cmlimit=24&format=json&origin=*`;
          const r = await fetch(u).catch(() => null);
          if (!r || !r.ok) continue;
          const d = await r.json();
          const list = ((d.query && d.query.categorymembers) || []).map(x => x.title).filter(Boolean);
          if (list.length) return list;
        }
        return [];
      };
      const perPub = await Promise.all(pubs.map(async (pub) => {
        const titles = await fetchCatTitles(pub).catch(() => []);
        const ranked = rankSeriesSuggestions(titles, 4);
        return Array.from(new Set(ranked.concat(getDynamicSuggestionsForPubs([pub], 4))));
      }));
      const blended = [];
      const seen = new Set();
      const maxLen = Math.max(...perPub.map(l => l.length));
      for (let i = 0; i < maxLen && blended.length < 8; i++) {
        perPub.forEach(list => {
          if (i < list.length && blended.length < 8) {
            const val = list[i];
            if (!seen.has(val.toLowerCase())) {
              seen.add(val.toLowerCase());
              blended.push(val);
            }
          }
        });
      }
      if (blended.length) {
        suggestedQueries = blended;
        try {
          localStorage.setItem(SUGGESTED_KEY, JSON.stringify(blended));
          localStorage.setItem(SUGGESTED_TS_KEY, String(Date.now()));
        } catch (e) {}
        renderSuggestedChips();
      }
    } catch (e) {}
  }

  function renderSearchDiscover() {
    const recWrap = document.getElementById('recent-searches-wrap');
    if (recWrap) {
      if (recentSearches.length) {
        recWrap.classList.remove('hidden');
        recWrap.innerHTML = `
          <div class="home-section-head">
            <h3 class="home-section-title" style="font-size:15px;">Recent</h3>
            <button type="button" id="btn-clear-recent" class="btn-subtle" style="min-height:28px;padding:3px 10px;font-size:11px;">Clear</button>
          </div>
          <div style="display:flex;flex-wrap:wrap;gap:6px;">
            ${recentSearches.map(r => `<button type="button" data-rec-q="${escapeHtml(r)}" class="quick-chip">${escapeHtml(r)}</button>`).join('')}
          </div>
        `;
        recWrap.querySelectorAll('[data-rec-q]').forEach(btn => {
          btn.addEventListener('click', () => runLiveSearch(btn.getAttribute('data-rec-q')));
        });
        document.getElementById('btn-clear-recent').addEventListener('click', () => {
          recentSearches = [];
          try { localStorage.removeItem(RECENT_KEY); } catch (e) {}
          renderSearchDiscover();
        });
      } else {
        recWrap.classList.add('hidden');
        recWrap.innerHTML = '';
      }
    }

    const expWrap = document.getElementById('explore-runs-wrap');
    const resEl = document.getElementById('live-results');
    const hasResults = resEl && resEl.children.length > 0;
    if (expWrap) {
      if (hasResults) {
        expWrap.classList.add('hidden');
      } else {
        expWrap.classList.remove('hidden');
        const favs = new Set(userProfile.favoritePublishers || []);
        const chosen = FEATURED_COMIC_RUNS.filter(r => favs.has(r.publisherId));
        const explore = (chosen.length ? chosen : FEATURED_COMIC_RUNS).slice(0, 8);
        expWrap.innerHTML = `
          <div class="home-section-head"><h3 class="home-section-title" style="font-size:16px;">Explore Iconic Runs</h3></div>
          <div class="home-rail">
            ${explore.map(r => `
              <button type="button" class="home-poster-card" data-explore-run="${escapeHtml(r.id)}">
                <div class="home-poster-media">
                  ${r.coverUrl ? `<img src="${escapeHtml(r.coverUrl)}" alt="${escapeHtml(r.title)}" loading="lazy" />` : ''}
                </div>
                <span class="home-poster-title">${escapeHtml(r.title)}</span>
                <span class="home-poster-year">${escapeHtml(r.year)}</span>
              </button>
            `).join('')}
          </div>
        `;
        expWrap.querySelectorAll('[data-explore-run]').forEach(btn => {
          btn.addEventListener('click', () => {
            const run = FEATURED_COMIC_RUNS.find(x => x.id === btn.getAttribute('data-explore-run'));
            if (run) openIssueDetailModal(run.wikiQuery, run.coverUrl, null, null, run.publisherId, run.links);
          });
        });
      }
    }
  }

  async function runLiveSearch(query) {
    const out = document.getElementById('live-results');
    const q = query.trim();
    if (!q) return;
    document.getElementById('live-query-input').value = q;
    addRecentSearch(q);
    renderSearchDiscover();

    const sourceLabel = state.liveSource === 'fandom' ? 'Marvel Database'
      : (state.liveSource === 'dc' ? 'DC Database'
        : (state.liveSource === 'image' ? 'Image Comics Wiki' : 'Wikipedia'));
    out.innerHTML = `<div class="empty-state" style="grid-column: 1 / -1;">Searching ${sourceLabel} for <strong>${escapeHtml(q)}</strong>...</div>`;
    const expWrap = document.getElementById('explore-runs-wrap');
    if (expWrap) expWrap.classList.add('hidden');

    try {
      let items = [];
      if (state.liveSource === 'fandom' || state.liveSource === 'dc' || state.liveSource === 'image') {
        const host = state.liveSource === 'dc' ? 'dc.fandom.com'
          : (state.liveSource === 'image' ? 'imagecomics.fandom.com' : 'marvel.fandom.com');
        const srcName = state.liveSource === 'dc' ? 'DC DB'
          : (state.liveSource === 'image' ? 'Image Wiki' : 'Marvel DB');
        const pubId = state.liveSource === 'dc' ? 'dc'
          : (state.liveSource === 'image' ? 'image' : 'marvel');
        const imgUrl = `https://${host}/api.php?action=query&generator=search&gsrsearch=${encodeURIComponent(q)}&gsrnamespace=0&gsrlimit=10&prop=pageimages|info&piprop=original|thumbnail&pithumbsize=900&inprop=url&format=json&origin=*`;
        const snipUrl = `https://${host}/api.php?action=query&list=search&srsearch=${encodeURIComponent(q)}&srnamespace=0&srlimit=10&format=json&origin=*`;
        const [r1, r2] = await Promise.all([fetch(imgUrl), fetch(snipUrl)]);
        if (!r1.ok) throw new Error('HTTP ' + r1.status);
        const [d1, d2] = await Promise.all([r1.json(), r2.ok ? r2.json() : Promise.resolve({})]);
        const snippets = new Map(((d2.query && d2.query.search) || []).map(s => [s.pageid, stripHtml(s.snippet)]));
        const rawItems = Object.values((d1.query && d1.query.pages) || {})
          .sort((a, b) => (a.index || 99) - (b.index || 99))
          .map(p => ({
            title: p.title,
            thumb: toFullQualityCoverUrl((p.original && p.original.source) || (p.thumbnail && p.thumbnail.source)),
            extract: snippets.get(p.pageid) || `${srcName} entry.`,
            url: p.fullurl || `https://${host}/wiki/${encodeURIComponent(p.title.replace(/ /g, '_'))}`,
            sourceName: srcName,
            publisherId: pubId
          }));
        if (state.liveSource === 'fandom') {
          const officialCovers = await fetchBatchOfficialCovers(rawItems.map(it => it.title));
          items = rawItems.map(it => Object.assign({}, it, { thumb: officialCovers.get(it.title) || it.thumb }));
        } else {
          items = rawItems;
        }
      } else {
        const searchUrl = `https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${encodeURIComponent(q)}&gsrlimit=8&prop=extracts|pageimages|info&piprop=original|thumbnail&pithumbsize=800&inprop=url&exintro=1&explaintext=1&exchars=260&pilicense=any&format=json&origin=*`;
        const res = await fetch(searchUrl);
        if (!res.ok) throw new Error('HTTP ' + res.status);
        const data = await res.json();
        items = Object.values((data.query && data.query.pages) || {})
          .sort((a, b) => (a.index || 99) - (b.index || 99))
          .map(p => ({
            title: p.title,
            thumb: (p.original && p.original.source) || (p.thumbnail && p.thumbnail.source) || null,
            extract: p.extract || 'No summary snippet available.',
            url: p.fullurl,
            sourceName: 'Wikipedia'
          }));
      }

      if (!items.length) {
        out.innerHTML = `<div class="empty-state" style="grid-column: 1 / -1;">No live matches found for "${escapeHtml(q)}". Try switching sources or searching <a href="https://cmro.travis-starnes.com/" target="_blank" rel="noopener noreferrer" style="color: var(--crimson);">CMRO</a>.</div>`;
        return;
      }

      out.innerHTML = items.map((p, idx) => `
        <article class="lookup-card">
          <div class="lookup-poster">
            ${p.thumb
              ? `<img src="${escapeHtml(p.thumb)}" alt="${escapeHtml(p.title)}" loading="lazy" />`
              : `<div class="cover-fallback"><span class="cover-fallback-badge">${escapeHtml(p.sourceName)}</span><span class="cover-fallback-title">${escapeHtml(p.title)}</span><span class="cover-fallback-hint">No image</span></div>`}
          </div>
          <div class="lookup-body">
            <h3 class="lookup-title">${escapeHtml(p.title)}</h3>
            <p class="lookup-snippet">${escapeHtml(p.extract)}</p>
            <div class="release-links" style="margin-top: auto; padding-top: 6px;">
              ${(p.sourceName !== 'Wikipedia')
                ? `<button type="button" class="release-action-chip" data-open-lookup-idx="${idx}">More</button>`
                : ''}
              <a href="${escapeHtml(p.url)}" target="_blank" rel="noopener noreferrer" class="release-action-chip">${escapeHtml(p.sourceName)} ↗</a>
              ${p.publisherId === 'marvel' ? `<a href="https://cmro.travis-starnes.com/search.php?search=${encodeURIComponent(p.title)}" target="_blank" rel="noopener noreferrer" class="release-action-chip">CMRO ↗</a>` : ''}
            </div>
          </div>
        </article>
      `).join('');

      out.querySelectorAll('[data-open-lookup-idx]').forEach(btn => {
        btn.addEventListener('click', () => {
          const item = items[parseInt(btn.getAttribute('data-open-lookup-idx'), 10)];
          if (item) openIssueDetailModal(item.title, item.thumb, item.url, null, item.publisherId);
        });
      });
    } catch (err) {
      out.innerHTML = `
        <div class="empty-state" style="grid-column: 1 / -1;">
          <h3>Could not reach ${escapeHtml(sourceLabel)} from this browser session.</h3>
          <p>Search directly on <a href="https://cmro.travis-starnes.com/search.php?search=${encodeURIComponent(q)}" target="_blank" rel="noopener noreferrer">CMRO</a> or <a href="https://en.wikipedia.org/wiki/Special:Search?search=${encodeURIComponent(q)}" target="_blank" rel="noopener noreferrer">Wikipedia</a>.</p>
        </div>
      `;
    }
  }

  function refreshExportTextarea() {
    const ta = document.getElementById('export-textarea');
    if (!ta) return;
    ta.value = JSON.stringify({
      readIds: Array.from(readIds),
      bookmarks: Array.from(savedIds),
      customSources: comicSources.filter(s => !s.builtIn),
      customLists: (window.PanelReader && window.PanelReader.getCustomLists) ? window.PanelReader.getCustomLists() : []
    }, null, 2);
  }

  function renderSourcesSettings() {
    const listEl = document.getElementById('sources-list');
    if (!listEl) return;
    listEl.innerHTML = comicSources.map(s => `
      <div class="source-item">
        <div class="source-item-info">
          <div class="source-item-title">
            <span>${escapeHtml(s.name)}</span>
            <span class="source-badge ${s.isDirectDownload ? 'is-dl' : ''}">${s.isDirectDownload ? 'Direct Download' : 'Web Reader'}</span>
            ${s.builtIn ? '<span class="source-badge">Built-in</span>' : '<span class="source-badge">Custom</span>'}
          </div>
          <div class="source-item-url">${escapeHtml(s.urlTemplate)}</div>
        </div>
        <div class="source-item-controls">
          <label class="inline-check-label">
            <input type="checkbox" class="a11y-check" data-toggle-source="${escapeHtml(s.id)}" ${s.enabled ? 'checked' : ''} />
            <span>Enabled</span>
          </label>
          ${!s.builtIn ? `<button type="button" class="btn-danger" style="min-height:32px;padding:4px 10px;" data-delete-source="${escapeHtml(s.id)}">Remove</button>` : ''}
        </div>
      </div>
    `).join('');

    listEl.querySelectorAll('[data-toggle-source]').forEach(chk => {
      chk.addEventListener('change', () => {
        const id = chk.getAttribute('data-toggle-source');
        comicSources = comicSources.map(s => s.id === id ? Object.assign({}, s, { enabled: chk.checked }) : s);
        saveSources();
        showToast('Sources updated');
      });
    });

    listEl.querySelectorAll('[data-delete-source]').forEach(btn => {
      btn.addEventListener('click', () => {
        const id = btn.getAttribute('data-delete-source');
        comicSources = comicSources.filter(s => s.id !== id);
        saveSources();
        renderSourcesSettings();
        refreshExportTextarea();
        showToast('Custom source removed');
      });
    });

    const dbListEl = document.getElementById('db-sources-list');
    if (dbListEl) {
      dbListEl.innerHTML = dbSources.map(s => `
        <div class="source-item">
          <div class="source-item-info">
            <div class="source-item-title">
              <span>${escapeHtml(s.name)}</span>
              <span class="source-badge">Database</span>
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
      dbListEl.querySelectorAll('[data-toggle-db-source]').forEach(chk => {
        chk.addEventListener('change', () => {
          const id = chk.getAttribute('data-toggle-db-source');
          dbSources = dbSources.map(s => s.id === id ? Object.assign({}, s, { enabled: chk.checked }) : s);
          saveDbSources();
          showToast('Database sources updated');
        });
      });
    }
  }

  const SETTINGS_TITLES = {
    hub: 'Settings',
    profile: 'Profile & Avatar',
    appearance: 'Appearance',
    reading: 'Reading & Accessibility',
    sources: 'Sources & Databases',
    data: 'Data & Sync'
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
      avGrid.innerHTML = AVATAR_PRESETS.map(p => {
        const sel = !userProfile.customAvatarData && userProfile.avatarPresetId === p.id;
        return `
          <button type="button" data-pick-avatar="${p.id}" class="avatar-option ${sel ? 'is-selected' : ''}">
            <img src="${escapeHtml(p.imageUrl)}" alt="${escapeHtml(p.label)}" />
            <span>${escapeHtml(p.label)}</span>
          </button>
        `;
      }).join('');
      avGrid.querySelectorAll('[data-pick-avatar]').forEach(btn => {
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
      pubGrid.innerHTML = COMIC_PUBLISHERS.map(p => `
        <button type="button" data-toggle-fav-pub="${p.id}" class="pub-select-card ${favs.has(p.id) ? 'is-selected' : ''}">
          <span class="pub-dot" style="background:${p.accentHex};"></span>
          <span style="font-size:13px;font-weight:700;">${escapeHtml(p.name)}</span>
        </button>
      `).join('');
      pubGrid.querySelectorAll('[data-toggle-fav-pub]').forEach(btn => {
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
      sources: document.getElementById('settings-pane-sources'),
      data: document.getElementById('settings-pane-data')
    };
    Object.keys(panes).forEach(k => {
      if (panes[k]) panes[k].classList.toggle('hidden', k !== state.settingsPage);
    });
    const appSub = document.getElementById('settings-hub-app-sub');
    if (appSub) appSub.textContent = `${themeMode} · ${accentTheme}` + (amoledDark ? ' · AMOLED' : '');
    const readSub = document.getElementById('settings-hub-read-sub');
    if (readSub) {
      const pct = a11y.fontScale === 'xl' ? '130%' : (a11y.fontScale === 'lg' ? '115%' : '100%');
      readSub.textContent = `Text ${pct}` + (a11y.highContrast ? ' · High contrast' : '');
    }
  }

  function renderSettings() {
    syncThemeControls();
    applyAccent();
    document.querySelectorAll('[data-default-view]').forEach(b => {
      b.classList.toggle('is-active', b.getAttribute('data-default-view') === defaultViewMode);
    });
    renderSettingsProfilePane();
    renderSourcesSettings();
    refreshExportTextarea();
    openSettingsPage(state.settingsPage || 'hub');
  }

  function openOnboarding() {
    let step = 0;
    const modal = document.getElementById('onboarding-modal');
    const dotsEl = document.getElementById('onb-dots');
    const bodyEl = document.getElementById('onb-body');
    const backBtn = document.getElementById('btn-onb-back');
    const nextBtn = document.getElementById('btn-onb-next');
    const skipBtn = document.getElementById('btn-onb-skip');
    if (!modal || !bodyEl) return;

    const finish = () => {
      userProfile.onboardingCompleted = true;
      saveUserProfile();
      modal.classList.add('hidden');
      renderHeaderAvatar();
      renderHome();
      renderSettingsProfilePane();
      renderSearchDiscover();
      refreshSuggestedQueriesIfStale(true);
      state.releasesLoaded = false;
    };

    const renderStep = () => {
      backBtn.style.visibility = step > 0 ? 'visible' : 'hidden';
      nextBtn.textContent = step === 0 ? 'Get Started' : (step === 3 ? 'Enter Panel' : 'Continue');
      dotsEl.innerHTML = [0, 1, 2, 3].map(i => `<span class="onboarding-dot ${i === step ? 'is-active' : ''}"></span>`).join('');

      if (step === 0) {
        bodyEl.innerHTML = `
          <img src="favicon.png" width="76" height="76" style="border-radius:18px;" alt="Panel" />
          <h2 style="margin:0;font-size:26px;font-weight:800;">Your Comic Book Home</h2>
          <p style="margin:0;color:var(--ink-2);max-width:42ch;">Track iconic runs, explore live pull lists, read local CBZ/PDF comics, and follow top publishers in one place.</p>
          <div style="display:flex;flex-wrap:wrap;justify-content:center;gap:8px;">
            ${COMIC_PUBLISHERS.map(p => `<span class="pub-chip"><span class="pub-dot" style="background:${p.accentHex};"></span>${escapeHtml(p.shortName)}</span>`).join('')}
          </div>
        `;
      } else if (step === 1) {
        bodyEl.innerHTML = `
          <h2 style="margin:0;font-size:22px;font-weight:800;">Create Your Profile</h2>
          <img id="onb-av-preview" src="${escapeHtml(getAvatarUrl())}" class="settings-hub-avatar" style="width:80px;height:80px;" alt="Avatar" referrerpolicy="no-referrer" />
          <div style="display:flex;gap:8px;">
            <input id="onb-file-up" type="file" accept="image/*" class="sr-only" />
            <button type="button" id="btn-onb-upload" class="btn-subtle">Upload Photo</button>
          </div>
          <input id="onb-name-in" type="text" class="search-input" style="padding-left:14px;" placeholder="Enter your name" value="${escapeHtml(userProfile.displayName === 'Reader' ? '' : userProfile.displayName)}" />
          <div class="avatar-grid">
            ${AVATAR_PRESETS.map(p => `
              <button type="button" data-onb-av="${p.id}" class="avatar-option ${!userProfile.customAvatarData && userProfile.avatarPresetId === p.id ? 'is-selected' : ''}">
                <img src="${escapeHtml(p.imageUrl)}" alt="${escapeHtml(p.label)}" />
                <span>${escapeHtml(p.label)}</span>
              </button>
            `).join('')}
          </div>
        `;
        document.getElementById('onb-name-in').addEventListener('input', (e) => {
          userProfile.displayName = e.target.value.trim() || 'Reader';
        });
        document.getElementById('btn-onb-upload').addEventListener('click', () => document.getElementById('onb-file-up').click());
        document.getElementById('onb-file-up').addEventListener('change', (e) => {
          const f = e.target.files && e.target.files[0];
          if (!f) return;
          const reader = new FileReader();
          reader.onload = () => { userProfile.customAvatarData = reader.result; renderStep(); };
          reader.readAsDataURL(f);
        });
        bodyEl.querySelectorAll('[data-onb-av]').forEach(btn => {
          btn.addEventListener('click', () => {
            userProfile.avatarPresetId = btn.getAttribute('data-onb-av');
            userProfile.customAvatarData = null;
            renderStep();
          });
        });
      } else if (step === 2) {
        const favs = new Set(userProfile.favoritePublishers || []);
        bodyEl.innerHTML = `
          <h2 style="margin:0;font-size:22px;font-weight:800;">Follow Top Publishers</h2>
          <p style="margin:0;color:var(--ink-2);">We'll prioritize series from your favorites on Home.</p>
          <div class="pub-select-grid">
            ${COMIC_PUBLISHERS.map(p => `
              <button type="button" data-onb-pub="${p.id}" class="pub-select-card ${favs.has(p.id) ? 'is-selected' : ''}">
                <span class="pub-dot" style="background:${p.accentHex};"></span>
                <span style="font-size:13px;font-weight:700;">${escapeHtml(p.name)}</span>
              </button>
            `).join('')}
          </div>
        `;
        bodyEl.querySelectorAll('[data-onb-pub]').forEach(btn => {
          btn.addEventListener('click', () => {
            const id = btn.getAttribute('data-onb-pub');
            const cur = new Set(userProfile.favoritePublishers || []);
            if (cur.has(id) && cur.size > 1) cur.delete(id);
            else cur.add(id);
            userProfile.favoritePublishers = Array.from(cur);
            renderStep();
          });
        });
      } else {
        bodyEl.innerHTML = `
          <h2 style="margin:0;font-size:22px;font-weight:800;">Personalize Your Look</h2>
          <div class="verdict-pills" style="margin:6px 0;">
            ${['system', 'light', 'dark'].map(m => `<button type="button" data-onb-theme="${m}" class="pill-btn ${themeMode === m ? 'is-active' : ''}">${m[0].toUpperCase() + m.slice(1)}</button>`).join('')}
          </div>
          <div class="accent-swatches" style="justify-content:center;">
            ${[['crimson','#d96b6b'],['gold','#dfb87a'],['cosmic','#8fb8de'],['emerald','#86c5a6'],['violet','#baa6de']].map(([k,hex]) => `
              <button type="button" data-onb-acc="${k}" class="swatch-btn ${accentTheme === k ? 'is-selected is-active' : ''}"><span class="swatch-dot" style="background:${hex};"></span>${k[0].toUpperCase() + k.slice(1)}</button>
            `).join('')}
          </div>
        `;
        bodyEl.querySelectorAll('[data-onb-theme]').forEach(btn => {
          btn.addEventListener('click', () => { applyThemeMode(btn.getAttribute('data-onb-theme')); renderStep(); });
        });
        bodyEl.querySelectorAll('[data-onb-acc]').forEach(btn => {
          btn.addEventListener('click', () => { accentTheme = btn.getAttribute('data-onb-acc'); applyAccent(); renderStep(); });
        });
      }
    };

    backBtn.onclick = () => { if (step > 0) { step--; renderStep(); } };
    skipBtn.onclick = finish;
    nextBtn.onclick = () => { if (step < 3) { step++; renderStep(); } else finish(); };
    renderStep();
    modal.classList.remove('hidden');
  }

  function switchTab(tab) {
    if (tab !== 'settings') state.lastTab = state.tab !== 'settings' ? state.tab : (state.lastTab || 'home');
    state.tab = tab;
    const views = {
      home: document.getElementById('view-home'),
      roadmap: document.getElementById('view-roadmap'),
      releases: document.getElementById('view-releases'),
      reader: document.getElementById('view-reader'),
      live: document.getElementById('view-live'),
      settings: document.getElementById('view-settings')
    };
    const btns = {
      home: document.getElementById('btn-tab-home'),
      roadmap: document.getElementById('btn-tab-roadmap'),
      releases: document.getElementById('btn-tab-releases'),
      reader: document.getElementById('btn-tab-reader'),
      live: document.getElementById('btn-tab-live')
    };
    Object.keys(views).forEach(k => {
      if (!views[k]) return;
      const active = k === tab;
      views[k].classList.toggle('hidden', !active);
      if (active) {
        views[k].classList.remove('is-view-enter');
        void views[k].offsetWidth;
        views[k].classList.add('is-view-enter');
      }
      if (btns[k]) {
        btns[k].classList.toggle('is-active', active);
        btns[k].setAttribute('aria-selected', String(active));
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
      state.settingsPage = 'hub';
      renderSettings();
    } else if (tab === 'reader' && window.PanelReader) {
      window.PanelReader.renderLibrary();
    }
  }

  // Listeners
  document.getElementById('btn-tab-home').addEventListener('click', () => switchTab('home'));
  document.getElementById('btn-tab-roadmap').addEventListener('click', () => switchTab('roadmap'));
  document.getElementById('btn-tab-releases').addEventListener('click', () => switchTab('releases'));
  document.getElementById('btn-tab-reader').addEventListener('click', () => switchTab('reader'));
  document.getElementById('btn-tab-live').addEventListener('click', () => switchTab('live'));
  document.getElementById('btn-open-settings').addEventListener('click', () => {
    if (state.tab === 'settings') switchTab(state.lastTab || 'home');
    else switchTab('settings');
  });
  document.getElementById('brand-home').addEventListener('click', () => switchTab('home'));
  document.getElementById('btn-theme-toggle').addEventListener('click', () => toggleTheme());
  document.getElementById('btn-settings-back').addEventListener('click', () => {
    if (state.settingsPage !== 'hub') openSettingsPage('hub');
    else switchTab(state.lastTab || 'home');
  });
  document.querySelectorAll('[data-settings-nav]').forEach(btn => {
    btn.addEventListener('click', () => openSettingsPage(btn.getAttribute('data-settings-nav')));
  });
  document.getElementById('btn-upload-avatar').addEventListener('click', () => document.getElementById('profile-avatar-upload').click());
  document.getElementById('profile-avatar-upload').addEventListener('change', (e) => {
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
  document.getElementById('btn-remove-avatar').addEventListener('click', () => {
    userProfile.customAvatarData = null;
    saveUserProfile();
    renderHeaderAvatar();
    renderSettingsProfilePane();
  });
  document.getElementById('profile-name-input').addEventListener('input', (e) => {
    userProfile.displayName = e.target.value.trim() || 'Reader';
    saveUserProfile();
    renderHeaderAvatar();
  });
  document.getElementById('btn-replay-onboarding').addEventListener('click', () => openOnboarding());
  const amoledChkEl = document.getElementById('settings-amoled-check');
  if (amoledChkEl) {
    amoledChkEl.addEventListener('change', (e) => {
      amoledDark = e.target.checked;
      applyThemeMode(themeMode);
    });
  }

  document.getElementById('btn-next-unread').addEventListener('click', () => {
    if (state.tab !== 'roadmap') switchTab('roadmap');
    const visible = getFilteredRoadmap();
    const next = visible.find(i => !readIds.has(i.id)) || ROADMAP.find(i => !readIds.has(i.id));
    if (!next) {
      showToast('All milestones are marked read!');
      return;
    }
    const el = document.getElementById('milestone-' + next.id);
    if (el) el.scrollIntoView({ behavior: a11y.reduceMotion ? 'auto' : 'smooth', block: 'center' });
    else showToast(`Next unread: ${next.title}`);
  });

  document.getElementById('btn-explore-tracks').addEventListener('click', () => {
    if (state.tab !== 'roadmap') switchTab('roadmap');
  });

  document.getElementById('btn-open-quiz').addEventListener('click', () => {
    renderQuiz();
    openModal('quiz-modal');
  });
  document.getElementById('btn-close-quiz-modal').addEventListener('click', () => closeModal('quiz-modal'));
  document.getElementById('quiz-modal').addEventListener('click', (e) => {
    if (e.target.id === 'quiz-modal') closeModal('quiz-modal');
  });

  document.querySelectorAll('[data-theme-choice]').forEach(btn => {
    btn.addEventListener('click', () => toggleTheme(btn.getAttribute('data-theme-choice')));
  });
  document.querySelectorAll('[data-accent-choice]').forEach(btn => {
    btn.addEventListener('click', () => {
      accentTheme = btn.getAttribute('data-accent-choice');
      applyAccent();
      showToast('Accent updated');
    });
  });
  document.querySelectorAll('[data-default-view]').forEach(btn => {
    btn.addEventListener('click', () => {
      defaultViewMode = btn.getAttribute('data-default-view');
      state.viewMode = defaultViewMode;
      try { localStorage.setItem(VIEW_KEY, defaultViewMode); } catch (e) {}
      document.querySelectorAll('[data-default-view]').forEach(b => b.classList.toggle('is-active', b === btn));
      document.querySelectorAll('[data-view]').forEach(b => b.classList.toggle('is-active', b.getAttribute('data-view') === state.viewMode));
      renderRoadmap();
      showToast(`Default view set to ${defaultViewMode}`);
    });
  });

  document.getElementById('add-source-form').addEventListener('submit', (e) => {
    e.preventDefault();
    const nameInput = document.getElementById('source-name-input');
    const urlInput = document.getElementById('source-url-input');
    const directCheck = document.getElementById('source-direct-check');
    const name = nameInput.value.trim();
    const urlTemplate = urlInput.value.trim();
    if (!name || !urlTemplate) return;
    if (!/^https?:\/\//i.test(urlTemplate)) {
      showToast('URL must start with http:// or https://');
      return;
    }
    comicSources.push({
      id: 'custom_' + Date.now(),
      name,
      urlTemplate,
      isDirectDownload: !!directCheck.checked,
      enabled: true,
      builtIn: false
    });
    saveSources();
    nameInput.value = '';
    urlInput.value = '';
    directCheck.checked = false;
    renderSourcesSettings();
    refreshExportTextarea();
    showToast(`Added source: ${name}`);
  });

  document.getElementById('btn-clear-cache').addEventListener('click', () => {
    issueDetailCache.clear();
    volumePrefixCache.clear();
    showToast('Marvel DB cache cleared.');
  });

  document.querySelectorAll('[data-font-size]').forEach(btn => {
    btn.addEventListener('click', () => {
      a11y.fontScale = btn.getAttribute('data-font-size');
      applyA11y();
    });
  });
  document.getElementById('a11y-high-contrast').addEventListener('change', (e) => {
    a11y.highContrast = e.target.checked;
    applyA11y();
  });
  document.getElementById('a11y-dyslexia').addEventListener('change', (e) => {
    a11y.dyslexia = e.target.checked;
    applyA11y();
  });
  document.getElementById('a11y-reduce-motion').addEventListener('change', (e) => {
    a11y.reduceMotion = e.target.checked;
    applyA11y();
  });

  const searchInput = document.getElementById('search-input');
  const clearSearchBtn = document.getElementById('btn-clear-search');
  searchInput.addEventListener('input', (e) => {
    state.searchQuery = e.target.value;
    clearSearchBtn.classList.toggle('hidden', !state.searchQuery.length);
    renderRoadmap();
  });
  clearSearchBtn.addEventListener('click', () => {
    state.searchQuery = '';
    searchInput.value = '';
    clearSearchBtn.classList.add('hidden');
    searchInput.focus();
    renderRoadmap();
  });

  document.getElementById('verdict-pills').querySelectorAll('[data-verdict]').forEach(btn => {
    btn.addEventListener('click', () => {
      state.verdictMode = btn.getAttribute('data-verdict');
      document.getElementById('verdict-pills').querySelectorAll('[data-verdict]').forEach(b => b.classList.toggle('is-active', b === btn));
      renderRoadmap();
    });
  });

  document.getElementById('status-select').addEventListener('change', (e) => {
    state.statusFilter = e.target.value;
    renderRoadmap();
  });

  document.getElementById('era-select').addEventListener('change', (e) => {
    state.eraFilter = e.target.value;
    renderRoadmap();
  });

  document.querySelectorAll('[data-view]').forEach(btn => {
    btn.addEventListener('click', () => {
      state.viewMode = btn.getAttribute('data-view');
      document.querySelectorAll('[data-view]').forEach(b => b.classList.toggle('is-active', b === btn));
      renderRoadmap();
    });
  });

  document.getElementById('btn-clear-filters').addEventListener('click', () => {
    state.trackId = 'all';
    state.eraFilter = 'all';
    state.verdictMode = 'all';
    state.statusFilter = 'all';
    state.searchQuery = '';
    searchInput.value = '';
    clearSearchBtn.classList.add('hidden');
    document.getElementById('era-select').value = 'all';
    document.getElementById('status-select').value = 'all';
    document.getElementById('verdict-pills').querySelectorAll('[data-verdict]').forEach(b => {
      b.classList.toggle('is-active', b.getAttribute('data-verdict') === 'all');
    });
    renderTracks();
    renderRoadmap();
  });

  // Releases events
  document.getElementById('rel-month').addEventListener('change', (e) => {
    state.relMonth = parseInt(e.target.value, 10);
    loadMonthlyReleases(false);
  });
  document.getElementById('rel-year').addEventListener('change', (e) => {
    state.relYear = parseInt(e.target.value, 10);
    loadMonthlyReleases(false);
  });
  document.getElementById('btn-rel-prev').addEventListener('click', () => {
    if (state.relMonth === 0) { state.relMonth = 11; state.relYear -= 1; }
    else { state.relMonth -= 1; }
    document.getElementById('rel-month').value = String(state.relMonth);
    document.getElementById('rel-year').value = String(state.relYear);
    loadMonthlyReleases(false);
  });
  document.getElementById('btn-rel-next').addEventListener('click', () => {
    if (state.relMonth === 11) { state.relMonth = 0; state.relYear += 1; }
    else { state.relMonth += 1; }
    document.getElementById('rel-month').value = String(state.relMonth);
    document.getElementById('rel-year').value = String(state.relYear);
    loadMonthlyReleases(false);
  });
  document.getElementById('rel-format-pills').querySelectorAll('[data-rel-fmt]').forEach(btn => {
    btn.addEventListener('click', () => {
      state.relFormat = btn.getAttribute('data-rel-fmt');
      document.getElementById('rel-format-pills').querySelectorAll('[data-rel-fmt]').forEach(b => b.classList.toggle('is-active', b === btn));
      renderReleasesGrid();
    });
  });
  document.getElementById('rel-filter').addEventListener('input', (e) => {
    state.relFilter = e.target.value;
    renderReleasesGrid();
  });
  document.getElementById('btn-rel-more').addEventListener('click', () => loadMonthlyReleases(true));

  // Live Lookup events
  document.getElementById('live-search-form').addEventListener('submit', (e) => {
    e.preventDefault();
    runLiveSearch(document.getElementById('live-query-input').value);
  });
  document.querySelectorAll('.quick-chip').forEach(chip => {
    chip.addEventListener('click', () => runLiveSearch(chip.getAttribute('data-quick')));
  });
  document.querySelectorAll('[data-source]').forEach(btn => {
    btn.addEventListener('click', () => {
      state.liveSource = btn.getAttribute('data-source');
      document.querySelectorAll('[data-source]').forEach(b => b.classList.toggle('is-active', b === btn));
      const q = document.getElementById('live-query-input').value.trim();
      if (q) runLiveSearch(q);
    });
  });

  // Modals & Keyboard Shortcuts
  document.getElementById('btn-close-wiki-modal').addEventListener('click', () => closeModal('wiki-modal'));
  document.getElementById('wiki-modal').addEventListener('click', (e) => {
    if (e.target.id === 'wiki-modal') closeModal('wiki-modal');
  });

  document.addEventListener('keydown', (e) => {
    if (e.key === 'Escape') {
      closeAllModals();
      return;
    }
    const tag = (e.target && e.target.tagName) ? e.target.tagName.toLowerCase() : '';
    if (tag === 'input' || tag === 'textarea' || tag === 'select' || e.metaKey || e.ctrlKey || e.altKey) return;
    if (e.key === '/') {
      e.preventDefault();
      switchTab('roadmap');
      searchInput.focus();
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

  document.getElementById('btn-copy-json').addEventListener('click', () => {
    const ta = document.getElementById('export-textarea');
    ta.select();
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(ta.value).then(() => showToast('Progress JSON copied!')).catch(() => {
        document.execCommand('copy');
        showToast('Progress JSON copied!');
      });
    } else {
      document.execCommand('copy');
      showToast('Progress JSON copied!');
    }
  });

  document.getElementById('btn-import-json').addEventListener('click', () => {
    try {
      const parsed = JSON.parse(document.getElementById('export-textarea').value);
      const arr = Array.isArray(parsed) ? parsed : (Array.isArray(parsed.readIds) ? parsed.readIds : null);
      if (!arr) throw new Error('Invalid format');
      readIds = new Set(arr);
      if (parsed && Array.isArray(parsed.bookmarks)) {
        savedIds = new Set(parsed.bookmarks);
        persistBookmarks();
      }
      if (parsed && Array.isArray(parsed.customSources)) {
        const builtIns = comicSources.filter(s => s.builtIn);
        const importedCustom = parsed.customSources.filter(s => s && s.name && s.urlTemplate).map((s, i) => ({
          id: String(s.id || ('custom_' + Date.now() + '_' + i)),
          name: String(s.name),
          urlTemplate: String(s.urlTemplate),
          isDirectDownload: !!s.isDirectDownload,
          enabled: s.enabled !== false,
          builtIn: false
        }));
        comicSources = builtIns.concat(importedCustom);
        saveSources();
        renderSourcesSettings();
      }
      if (parsed && Array.isArray(parsed.customLists) && window.PanelReader && window.PanelReader.setCustomLists) {
        window.PanelReader.setCustomLists(parsed.customLists);
      }
      persistRead();
      updateStats();
      renderRoadmap();
      refreshExportTextarea();
      showToast(`Imported ${readIds.size} read, ${savedIds.size} saved!`);
    } catch (e) {
      showToast('Invalid JSON format — paste exported JSON.');
    }
  });

  document.getElementById('btn-reset-progress').addEventListener('click', () => {
    readIds.clear();
    savedIds.clear();
    persistRead();
    persistBookmarks();
    updateStats();
    renderRoadmap();
    refreshExportTextarea();
    showToast('All checkmarks & bookmarks cleared.');
  });

  window.PanelApp = {
    openMilestoneById(id) {
      const item = ROADMAP.find(r => r.id === id);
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
    showToast
  };

  // Init
  applyA11y();
  applyAccent();
  applyThemeMode(themeMode);
  renderHeaderAvatar();
  document.querySelectorAll('[data-view]').forEach(b => b.classList.toggle('is-active', b.getAttribute('data-view') === state.viewMode));
  renderGuideSwitcher();
  renderMosaic();
  populateEraDropdown();
  populateReleaseSelectors();
  renderTracks();
  updateStats();
  renderRoadmap();
  renderHome();
  renderSuggestedChips();
  renderSearchDiscover();
  renderSettings();
  if (window.PanelReader) window.PanelReader.init();
  refreshSuggestedQueriesIfStale();
  if (!userProfile.onboardingCompleted) openOnboarding();
})();
