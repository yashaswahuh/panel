import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';

const rootDir = path.resolve(path.dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, '$1')), '..');
const seedPath = path.join(rootDir, 'scripts', 'catalog-seed.json');
const catalogJsPath = path.join(rootDir, 'data', 'catalog.js');
const androidJsonPath = path.join(rootDir, 'android', 'app', 'src', 'main', 'assets', 'catalog.json');

const USER_AGENT = 'PanelComicRoadmapBuilder/1.0';
const CONCURRENCY = 3;

function decodeHtmlEntities(str = '') {
  return str
    .replace(/&#x([0-9a-fA-F]+);/g, (_, hex) => String.fromCodePoint(parseInt(hex, 16)))
    .replace(/&#(\d+);/g, (_, dec) => String.fromCodePoint(parseInt(dec, 10)))
    .replace(/&amp;/g, '&')
    .replace(/&quot;/g, '"')
    .replace(/&apos;|&#039;/g, "'")
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&nbsp;/g, ' ')
    .replace(/&ndash;/g, '–')
    .replace(/&mdash;/g, '—');
}

function stripTags(html = '') {
  return decodeHtmlEntities(html.replace(/<[^>]+>/g, ' '))
    .replace(/\[\d+\]/g, '')
    .replace(/\[edit\]/gi, '')
    .replace(/\s+/g, ' ')
    .trim();
}

async function fetchJson(url, timeoutMs = 12000) {
  for (let attempt = 0; attempt < 2; attempt++) {
    const ctrl = new AbortController();
    const timer = setTimeout(() => ctrl.abort(), timeoutMs);
    try {
      const res = await fetch(url, {
        signal: ctrl.signal,
        headers: { 'User-Agent': USER_AGENT, Accept: 'application/json' },
      });
      if (res.ok) return await res.json();
      if (res.status < 500 && res.status !== 429) return null;
    } catch {
      // retry once after short backoff
    } finally {
      clearTimeout(timer);
    }
    if (attempt === 0) await new Promise(r => setTimeout(r, 400));
  }
  return null;
}

function tokenize(str) {
  return decodeHtmlEntities(str)
    .toLowerCase()
    .replace(/['’]/g, '')
    .replace(/[^a-z0-9]+/g, ' ')
    .trim()
    .split(/\s+/)
    .filter(Boolean);
}

const STOP_WORDS = new Set(['the', 'and', 'of', 'in', 'to', 'for', 'a', 'an', 'on', 'at', 'by', 'with', 'vol', 'from', 'part']);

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

export function scoreWpCandidate(query, fullTitleHint, candidateTitleRaw, candidateUrl, yearHint = null) {
  const candTitle = decodeHtmlEntities(candidateTitleRaw || '');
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
      const prefixTokens = tokenize(candLow.slice(0, idx)).filter(t => !prefixIgnore.has(t));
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

  const qTokens = tokenize(query).filter(t => !STOP_WORDS.has(t));
  const hintTokens = tokenize(fullTitleHint || '').filter(t => !STOP_WORDS.has(t));
  const cTokens = new Set(tokenize(candTitle));
  const urlTokens = new Set(tokenize(candidateUrl.replace(/https?:\/\/[^/]+/, '')));

  if (!qTokens.length) return -100;

  const nonNumQueryTokens = qTokens.filter(t => !/^\d+$/.test(t));
  const matchedNonNum = nonNumQueryTokens.filter(t => cTokens.has(t) || urlTokens.has(t));
  if (nonNumQueryTokens.length > 0 && matchedNonNum.length === 0) return -50;
  if (nonNumQueryTokens.length >= 2 && (matchedNonNum.length / nonNumQueryTokens.length) < 0.6) {
    if (!candLow.includes(nonNumQueryTokens.join(' '))) return -20;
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

const wpSearchCache = new Map();

async function resolveWpSourceUrl(host, primaryQuery, fullTitleHint, fallbackQueries = []) {
  const cacheKey = `${host}::${primaryQuery}::${fullTitleHint}`;
  if (wpSearchCache.has(cacheKey)) return wpSearchCache.get(cacheKey);

  const queries = Array.from(new Set([primaryQuery, ...fallbackQueries].map(q => q.trim()).filter(Boolean)));
  let bestUrl = null;
  let bestScore = 34;

  for (const q of queries) {
    const apiUrl = `https://${host}/wp-json/wp/v2/search?search=${encodeURIComponent(q)}&per_page=8&_fields=url,title`;
    const items = await fetchJson(apiUrl);
    if (!Array.isArray(items) || !items.length) continue;

    for (const item of items) {
      const s = scoreWpCandidate(q, fullTitleHint, item.title, item.url);
      if (s > bestScore) {
        bestScore = s;
        bestUrl = item.url;
      }
    }
    if (bestUrl && bestScore >= 45) break;
  }

  wpSearchCache.set(cacheKey, bestUrl);
  return bestUrl;
}

function buildComicSearchQueries(item) {
  const title = item.title || '';
  const issues = item.issues || '';
  const cleanTitle = title.replace(/\([^)]*\)/g, ' ').replace(/\s+/g, ' ').trim();
  const singleIssue = issues.match(/^([^#→;·(]+?)\s*(?:\(\d{4}\))?\s*#(\d+)(?!\s*[–-])/) ||
    title.match(/^([^#]+?)#(\d+)/);
  const queries = [];
  if (singleIssue) {
    queries.push(`${singleIssue[1].trim()} ${singleIssue[2]}`);
  }
  const cleanNoHash = cleanTitle.replace(/#/g, ' ').replace(/[:–—]/g, ' ').replace(/\s+/g, ' ').trim();
  queries.push(cleanNoHash);
  if (cleanTitle.includes(':')) {
    const sub = cleanTitle.split(':').slice(1).join(' ').replace(/#/g, ' ').replace(/\s+/g, ' ').trim();
    if (sub.split(' ').length >= 2) queries.push(sub);
  }
  if (cleanNoHash.includes(' ')) {
    const shortWords = cleanNoHash.split(' ').slice(0, 4).join(' ');
    queries.push(shortWords);
  }
  const hint = `${title} ${issues}`;
  return { primary: queries[0] || cleanNoHash, fallbacks: queries.slice(1), hint };
}

function fandomHostForPublisher(pubId, title = '') {
  const low = title.toLowerCase();
  if (pubId === 'marvel') return 'marvel.fandom.com';
  if (pubId === 'dc') return 'dc.fandom.com';
  if (pubId === 'image') return 'imagecomics.fandom.com';
  if (pubId === 'dark_horse') return (low.includes('hellboy') || low.includes('b.p.r.d')) ? 'hellboy.fandom.com' : 'darkhorse.fandom.com';
  if (pubId === 'idw') return (low.includes('tmnt') || low.includes('turtle') || low.includes('ronin')) ? 'turtlepedia.fandom.com' : null;
  return null;
}

function toFullFandomUrl(raw) {
  if (!raw) return null;
  return raw
    .replace(/\/scale-to-width-down\/\d+/, '')
    .replace(/\/window-crop\/[^?]+/, '')
    .replace(/\/smart\/width\/\d+\/height\/\d+/, '');
}

async function fetchWikipediaSummaryAndCover(wikiTitle) {
  if (!wikiTitle) return { cover: null, plot: null };
  const qUrl = `https://en.wikipedia.org/w/api.php?action=query&titles=${encodeURIComponent(wikiTitle)}&prop=pageimages|info&piprop=original|thumbnail&pithumbsize=640&pilicense=any&inprop=url&redirects=1&format=json`;
  const data = await fetchJson(qUrl);
  const pages = Object.values(data?.query?.pages || {});
  let page = pages[0];
  if (!page || page.missing !== undefined) {
    const srUrl = `https://en.wikipedia.org/w/api.php?action=query&generator=search&gsrsearch=${encodeURIComponent(wikiTitle)}&gsrlimit=1&prop=pageimages|info&piprop=original|thumbnail&pithumbsize=640&pilicense=any&redirects=1&format=json`;
    const srData = await fetchJson(srUrl);
    page = Object.values(srData?.query?.pages || {})[0];
  }
  if (!page || page.missing !== undefined) return { cover: null, plot: null };

  const cover = page.thumbnail?.source || page.original?.source || null;
  const resolved = page.title || wikiTitle;

  let plot = null;
  const secData = await fetchJson(`https://en.wikipedia.org/w/api.php?action=parse&page=${encodeURIComponent(resolved)}&prop=sections&redirects=1&format=json`);
  const plotRe = /^(?:Plot(?:\s+summary|\s+synopsis)?|Synopsis|Premise|Story(?:line)?|Setting\s+and\s+plot|Summary)$/i;
  const sec = (secData?.parse?.sections || []).find(s => plotRe.test(stripTags(s.line || '')));
  if (sec?.index) {
    const txtData = await fetchJson(`https://en.wikipedia.org/w/api.php?action=parse&page=${encodeURIComponent(resolved)}&section=${encodeURIComponent(sec.index)}&prop=text&redirects=1&format=json`);
    const html = txtData?.parse?.text?.['*'] || '';
    const paras = [];
    for (const m of html.matchAll(/<p\b[^>]*>([\s\S]*?)<\/p>/gi)) {
      const clean = stripTags(m[1]).replace(/\[citation needed\]/gi, '').trim();
      if (clean.length > 40) paras.push(clean);
      if (paras.length >= 2) break;
    }
    if (paras.length) {
      let joined = paras.join(' ');
      if (joined.length > 420) {
        const cut = joined.slice(0, 420);
        const lastDot = cut.lastIndexOf('.');
        joined = lastDot > 180 ? cut.slice(0, lastDot + 1) : cut.trim() + '...';
      }
      plot = joined;
    }
  }
  return { cover, plot };
}

async function fetchFandomCover(host, queryTitle) {
  if (!host || !queryTitle) return null;
  const url = `https://${host}/api.php?action=query&generator=search&gsrsearch=${encodeURIComponent(queryTitle)}&gsrnamespace=0&gsrlimit=3&prop=pageimages&piprop=original|thumbnail&pithumbsize=640&format=json`;
  const data = await fetchJson(url);
  const pages = Object.values(data?.query?.pages || {}).sort((a, b) => (a.index ?? 99) - (b.index ?? 99));
  for (const p of pages) {
    const src = p.original?.source || p.thumbnail?.source;
    if (src) return toFullFandomUrl(src);
  }
  return null;
}

async function mapLimit(items, limit, fn) {
  const results = new Array(items.length);
  let idx = 0;
  const workers = Array.from({ length: Math.min(limit, items.length) }, async () => {
    while (true) {
      const i = idx++;
      if (i >= items.length) break;
      results[i] = await fn(items[i], i);
    }
  });
  await Promise.all(workers);
  return results;
}

function loadPreviousCatalog() {
  if (!fs.existsSync(catalogJsPath)) return null;
  try {
    const sandbox = { window: {} };
    vm.runInNewContext(fs.readFileSync(catalogJsPath, 'utf8'), sandbox);
    return sandbox.window.MARVEL_CATALOG || null;
  } catch {
    return null;
  }
}

async function main() {
  const refreshAll = process.argv.includes('--refresh');
  const seed = JSON.parse(fs.readFileSync(seedPath, 'utf8'));
  const prevCatalog = loadPreviousCatalog();
  const prevCovers = new Map();
  if (prevCatalog) {
    for (const m of prevCatalog.roadmap || []) {
      if (m.cover) prevCovers.set(m.id, m.cover);
    }
    for (const g of prevCatalog.guides || []) {
      for (const m of g.roadmap || []) {
        if (m.cover) prevCovers.set(m.id, m.cover);
      }
    }
    for (const r of prevCatalog.featuredRuns || []) {
      if (r.coverUrl) prevCovers.set(r.id, r.coverUrl);
    }
  }

  console.log('Resolving avatar preset images...');
  const avatarPresets = await mapLimit(seed.avatarPresets, CONCURRENCY, async (ap) => {
    const { cover } = await fetchWikipediaSummaryAndCover(ap.wikiQuery);
    return {
      id: ap.id,
      label: ap.label,
      bgHex: ap.bgHex,
      imageUrl: cover || ap.imageUrl || '',
    };
  });

  console.log('Resolving featured runs (covers & download links)...');
  const featuredRuns = await mapLimit(seed.featuredRuns, CONCURRENCY, async (run) => {
    const { primary, fallbacks, hint } = buildComicSearchQueries(run);
    const [gcUrl, ccUrl, wikiRes, fandomCover] = await Promise.all([
      resolveWpSourceUrl('getcomics.org', primary, hint, fallbacks),
      resolveWpSourceUrl('comics.codes', primary, hint, fallbacks),
      (!refreshAll && prevCovers.get(run.id)) ? Promise.resolve({ cover: prevCovers.get(run.id), plot: null }) : fetchWikipediaSummaryAndCover(run.wikiQuery),
      (!refreshAll && prevCovers.get(run.id)) ? Promise.resolve(null) : fetchFandomCover(fandomHostForPublisher(run.publisherId, run.title), run.title),
    ]);
    const links = {};
    if (gcUrl) links.getcomics = gcUrl;
    if (ccUrl) links.comics_codes = ccUrl;
    return {
      ...run,
      coverUrl: wikiRes.cover || fandomCover || prevCovers.get(run.id) || null,
      links,
    };
  });

  async function enrichMilestone(m, pubId) {
    const { primary, fallbacks, hint } = buildComicSearchQueries(m);
    const existingCover = m.cover || prevCovers.get(m.id) || null;
    const needCover = refreshAll || !existingCover;
    const [gcUrl, ccUrl, wikiRes, fandomCover] = await Promise.all([
      resolveWpSourceUrl('getcomics.org', primary, hint, fallbacks),
      resolveWpSourceUrl('comics.codes', primary, hint, fallbacks),
      needCover ? fetchWikipediaSummaryAndCover(m.wiki || m.title) : Promise.resolve({ cover: null, plot: null }),
      needCover ? fetchFandomCover(fandomHostForPublisher(pubId, m.title), m.title.replace(/\([^)]*\)/g, '').trim()) : Promise.resolve(null),
    ]);
    const links = {};
    if (gcUrl) links.getcomics = gcUrl;
    if (ccUrl) links.comics_codes = ccUrl;
    return {
      ...m,
      cover: existingCover || fandomCover || wikiRes.cover || null,
      links,
    };
  }

  console.log(`Enriching ${seed.marvelGuide.roadmap.length} Marvel 616 milestones...`);
  const marvelRoadmap = await mapLimit(seed.marvelGuide.roadmap, CONCURRENCY, (m) => enrichMilestone(m, 'marvel'));

  const extraGuides = [];
  for (const g of seed.extraGuides) {
    console.log(`Enriching guide "${g.title}" (${g.roadmap.length} milestones)...`);
    const roadmap = await mapLimit(g.roadmap, CONCURRENCY, (m) => enrichMilestone(m, g.publisherId));
    const searchMeta = Object.fromEntries(roadmap.map(m => [m.id, `${m.title} ${m.issues} ${m.summary}`.toLowerCase()]));
    extraGuides.push({
      ...g,
      roadmap,
      searchMeta,
    });
  }

  const marvelGuide = {
    id: seed.marvelGuide.id,
    publisherId: seed.marvelGuide.publisherId,
    title: seed.marvelGuide.title,
    shortTitle: seed.marvelGuide.shortTitle,
    subtitle: seed.marvelGuide.subtitle,
    eras: seed.marvelGuide.eras,
    roadmap: marvelRoadmap,
    tracks: seed.marvelGuide.tracks,
    searchMeta: seed.marvelGuide.searchMeta,
  };

  const fullCatalog = {
    eras: marvelGuide.eras,
    roadmap: marvelGuide.roadmap,
    tracks: marvelGuide.tracks,
    searchMeta: marvelGuide.searchMeta,
    publishers: seed.publishers,
    avatarPresets,
    featuredRuns,
    guides: [marvelGuide, ...extraGuides],
  };

  const jsOut = `window.MARVEL_CATALOG = ${JSON.stringify(fullCatalog, null, 2)};\n`;
  fs.writeFileSync(catalogJsPath, jsOut, 'utf8');
  fs.mkdirSync(path.dirname(androidJsonPath), { recursive: true });
  fs.writeFileSync(androidJsonPath, JSON.stringify(fullCatalog), 'utf8');

  const allMilestones = fullCatalog.guides.flatMap(g => g.roadmap);
  const gcCount = allMilestones.filter(m => m.links?.getcomics).length;
  const ccCount = allMilestones.filter(m => m.links?.comics_codes).length;
  const covCount = allMilestones.filter(m => m.cover).length;
  console.log(`Done! ${allMilestones.length} guide milestones: ${covCount} covers, ${gcCount} GetComics links, ${ccCount} Comics.codes links.`);
  console.log(`Featured runs: ${featuredRuns.length}, ${featuredRuns.filter(r => r.coverUrl).length} covers, ${featuredRuns.filter(r => r.links?.getcomics).length} GetComics links.`);
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
