const COMIC_ARCHIVE_EXT_RE = /\.(cbz|cbr|cbt|cb7|cbs|cba|zip|rar|7z|tar|pdf|epub)$/i;
const BRACKET_TAG_RE = /\[[^\]]*\]/g;
const PAREN_TAG_RE = /\([^)]*\)/g;
const COMIC_QUERY_NOISE_RE =
  /\b(?:of\s+\d+|g85|collection|omnibus|tpb|trade paperback|complete|edition|deluxe|hardcover|hc|vol(?:ume)?|book|digital|getcomics|empire|kileko|minutemen|dcp|webrip|c2c|hd|fixed|repack|scan)\b/gi;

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
  [/\basm\b/g, 'amazing spider man'],
];

const STOP_WORDS = new Set([
  'the', 'and', 'of', 'in', 'to', 'for', 'a', 'an', 'on', 'at', 'by', 'with',
  'vol', 'volume', 'issue', 'part', 'from', 'annual',
]);

export function cleanComicFileName(raw) {
  const str = String(raw || '');
  let s = str
    .trim()
    .replace(COMIC_ARCHIVE_EXT_RE, '')
    .replace(/_/g, ' ')
    .replace(BRACKET_TAG_RE, ' ')
    .replace(PAREN_TAG_RE, ' ');
  s = s
    .replace(/\s+[-–—]\s*$/, '')
    .replace(/\s{2,}/g, ' ')
    .replace(/^[\s\-_.–—]+|[\s\-_.–—]+$/g, '');
  return s || str.replace(COMIC_ARCHIVE_EXT_RE, '').trim();
}

export function buildComicLookupQuery(raw) {
  const clean = cleanComicFileName(raw);
  const stripped = clean
    .replace(/\s+[-–—]\s+|:\s*/g, ' ')
    .replace(COMIC_QUERY_NOISE_RE, ' ')
    .replace(/\s{2,}/g, ' ')
    .trim();
  return stripped || clean;
}

export function parseComicFilename(raw) {
  const rawStr = String(raw || '').trim();
  const baseNoExt = rawStr.replace(COMIC_ARCHIVE_EXT_RE, '').replace(/_/g, ' ');

  // Extract year from parenthesized tags first (avoids mistaking titles like "Spider-Man 2099" for a year)
  let year = null;
  const parenMatches = [...baseNoExt.matchAll(/\(([^)]+)\)/g)];
  for (const m of parenMatches) {
    const ym = m[1].match(/\b(19\d\d|20\d\d)\b/);
    if (ym) {
      year = parseInt(ym[1], 10);
      break;
    }
  }

  const cleaned = cleanComicFileName(rawStr);
  const annual = /\bannual\b/i.test(cleaned);

  // Extract volume: "Vol. 3", "Vol 3", "v3"
  let volume = null;
  let working = cleaned;
  const volMatch = working.match(/\b(?:vol(?:ume)?\.?\s*|v)(\d{1,3})\b/i);
  if (volMatch) {
    volume = parseInt(volMatch[1], 10);
  }

  // Extract issue number: "#129", "001 of 006", "Vol 3 050", or trailing issue number
  let issue = null;
  let issueLabel = null;
  let issueIndex = -1;

  const ofMatch = working.match(/\b0*(\d{1,4})\s+of\s+\d+\b/i);
  if (ofMatch) {
    issue = parseInt(ofMatch[1], 10);
    issueLabel = String(issue);
    issueIndex = ofMatch.index;
  } else {
    const hashMatch = working.match(/#\s*0*(\d+(?:\.\d+)?)\b/);
    if (hashMatch) {
      issue = parseFloat(hashMatch[1]);
      issueLabel = hashMatch[1].replace(/^0+(?=\d)/, '');
      issueIndex = hashMatch.index;
    } else if (volMatch) {
      const afterVol = working.slice(volMatch.index + volMatch[0].length);
      const afterNum = afterVol.match(/^\s*0*(\d{1,4}(?:\.\d+)?)\b/);
      if (afterNum) {
        issue = parseFloat(afterNum[1]);
        issueLabel = afterNum[1].replace(/^0+(?=\d)/, '');
        issueIndex = volMatch.index;
      }
    }
    if (issue == null && !/\b(?:tpb|hc|omnibus|collection|compendium)\b/i.test(working)) {
      const trailingMatch = working.match(/\s0*(\d{1,4}(?:\.\d+)?)\s*$/);
      if (trailingMatch) {
        const candidateNum = parseFloat(trailingMatch[1]);
        // Only treat 4-digit trailing number as issue if it isn't a standalone 19xx/20xx year when year wasn't set
        if (trailingMatch[1].length === 4 && candidateNum >= 1930 && candidateNum <= 2035 && year == null) {
          year = candidateNum;
          working = working.slice(0, trailingMatch.index).trim();
        } else {
          issue = candidateNum;
          issueLabel = trailingMatch[1].replace(/^0+(?=\d)/, '');
          issueIndex = trailingMatch.index;
        }
      }
    }
  }

  let seriesPart = working;
  if (issueIndex >= 0) {
    seriesPart = working.slice(0, issueIndex);
  }
  if (volMatch && (issueIndex < 0 || volMatch.index < seriesPart.length)) {
    seriesPart = seriesPart.slice(0, volMatch.index);
  }

  seriesPart = seriesPart
    .replace(/\bannual\b/gi, ' ')
    .replace(/\b(?:tpb|hc|hardcover|omnibus|trade paperback|complete collection|deluxe edition)\b/gi, ' ')
    .replace(/[-–—:]+\s*$/, '')
    .replace(/\s{2,}/g, ' ')
    .trim();

  if (!seriesPart) {
    seriesPart = cleaned;
  }

  return {
    raw: rawStr,
    cleaned,
    series: seriesPart,
    issue,
    issueLabel,
    volume,
    year,
    annual,
  };
}

export function normalizeSearchText(input) {
  let s = String(input || '')
    .toLowerCase()
    .replace(/['’`]/g, '')
    .replace(/[^a-z0-9]+/g, ' ')
    .trim();
  for (const [re, replacement] of SEARCH_ALIASES) {
    s = s.replace(re, replacement);
  }
  return s.replace(/\s{2,}/g, ' ').trim();
}

function tokenizeContent(str) {
  return normalizeSearchText(str)
    .split(' ')
    .filter((t) => t && !STOP_WORDS.has(t));
}

function extractIssueRanges(text) {
  const ranges = [];
  const str = String(text || '');
  for (const m of str.matchAll(/#\s*0*(\d+)\s*[–-]\s*0*(\d+)/g)) {
    ranges.push([parseInt(m[1], 10), parseInt(m[2], 10)]);
  }
  for (const m of str.matchAll(/#\s*0*(\d+)\b/g)) {
    const n = parseInt(m[1], 10);
    ranges.push([n, n]);
  }
  return ranges;
}

function collectCatalogItems(catalog) {
  if (!catalog) return [];
  if (Array.isArray(catalog)) {
    return catalog.map((item) => ({
      item,
      guideId: item.guideId || null,
      publisherId: item.publisherId || null,
    }));
  }

  const out = [];
  const seen = new Set();

  if (Array.isArray(catalog.guides)) {
    for (const guide of catalog.guides) {
      for (const item of guide.roadmap || []) {
        const key = `${guide.id}::${item.id || item.title}`;
        if (seen.has(key)) continue;
        seen.add(key);
        out.push({
          item,
          guideId: guide.id || null,
          publisherId: item.publisherId || guide.publisherId || null,
        });
      }
    }
  }

  if (Array.isArray(catalog.roadmap)) {
    for (const item of catalog.roadmap) {
      const key = `roadmap::${item.id || item.title}`;
      if (seen.has(key)) continue;
      seen.add(key);
      out.push({
        item,
        guideId: item.guideId || 'marvel_616',
        publisherId: item.publisherId || 'marvel',
      });
    }
  }

  if (Array.isArray(catalog.featuredRuns)) {
    for (const item of catalog.featuredRuns) {
      const key = `featured::${item.id || item.title}`;
      if (seen.has(key)) continue;
      seen.add(key);
      out.push({
        item,
        guideId: item.guideId || null,
        publisherId: item.publisherId || null,
      });
    }
  }

  return out;
}

function buildParsedFromInput(input) {
  if (typeof input === 'string') {
    return { parsed: parseComicFilename(input), comicInfo: null };
  }
  if (input && typeof input === 'object') {
    const comicInfo = input.comicInfo || (input.series && !input.cleaned ? input : null);
    const filename = input.filename || input.name || input.title || '';
    const parsed = filename ? parseComicFilename(filename) : {
      raw: '',
      cleaned: comicInfo?.series || '',
      series: comicInfo?.series || '',
      issue: comicInfo?.number != null ? parseFloat(comicInfo.number) : null,
      issueLabel: comicInfo?.number != null ? String(comicInfo.number) : null,
      volume: comicInfo?.volume ?? null,
      year: comicInfo?.year ?? null,
      annual: false,
    };
    if (comicInfo) {
      if (comicInfo.series) parsed.series = comicInfo.series;
      if (comicInfo.number != null && Number.isFinite(parseFloat(comicInfo.number))) {
        parsed.issue = parseFloat(comicInfo.number);
        parsed.issueLabel = String(comicInfo.number);
      }
      if (comicInfo.volume != null) parsed.volume = comicInfo.volume;
      if (comicInfo.year != null) parsed.year = comicInfo.year;
    }
    return { parsed, comicInfo };
  }
  return { parsed: parseComicFilename(''), comicInfo: null };
}

export function findCatalogMatches(input, catalog, { limit = 5, minScore = 20 } = {}) {
  const { parsed, comicInfo } = buildParsedFromInput(input);
  const items = collectCatalogItems(catalog);
  if (!items.length) return [];

  const seriesTokens = tokenizeContent(parsed.series || parsed.cleaned);
  if (!seriesTokens.length) return [];
  const normSeries = normalizeSearchText(parsed.series || parsed.cleaned);

  const scored = [];

  for (const entry of items) {
    const { item, guideId, publisherId } = entry;
    const itemTitle = String(item.title || '');
    const itemIssues = String(item.issues || '');
    const normTitle = normalizeSearchText(itemTitle);
    const normIssues = normalizeSearchText(itemIssues);
    const hayTokens = new Set([
      ...tokenizeContent(itemTitle),
      ...tokenizeContent(itemIssues),
    ]);

    const matchedTokens = seriesTokens.filter((t) => hayTokens.has(t));
    if (!matchedTokens.length) continue;

    const coverage = matchedTokens.length / seriesTokens.length;
    if (seriesTokens.length >= 2 && coverage < 0.5) continue;

    let score = matchedTokens.length * 16 + Math.round(coverage * 20);
    if (normTitle.includes(normSeries) || normIssues.includes(normSeries)) {
      score += 24;
    }
    if (normTitle === normSeries) {
      score += 18;
    }

    if (parsed.issue != null && Number.isFinite(parsed.issue)) {
      const ranges = extractIssueRanges(`${itemTitle} ${itemIssues}`);
      if (ranges.length) {
        const covers = ranges.some(([a, b]) => parsed.issue >= a && parsed.issue <= b);
        score += covers ? 30 : -20;
      }
    }

    if (parsed.year != null && item.year) {
      const yrs = [...String(item.year).matchAll(/\b(19\d\d|20\d\d)\b/g)].map((m) => parseInt(m[1], 10));
      if (yrs.length) {
        const minY = Math.min(...yrs);
        const maxY = Math.max(...yrs);
        if (parsed.year >= minY - 1 && parsed.year <= maxY + 1) score += 15;
        else if (Math.abs(parsed.year - minY) > 10 && Math.abs(parsed.year - maxY) > 10) score -= 12;
      }
    }

    if (comicInfo?.publisher && publisherId) {
      const pubNorm = normalizeSearchText(comicInfo.publisher);
      if (pubNorm.includes(publisherId.replace('_', ' '))) score += 10;
    }

    if (score >= minScore) {
      scored.push({
        id: item.id || null,
        title: item.title,
        issues: item.issues || null,
        year: item.year || null,
        cover: item.cover || null,
        guideId,
        publisherId,
        score,
        parsed,
        item,
      });
    }
  }

  scored.sort((a, b) => b.score - a.score);
  return scored.slice(0, Math.max(1, limit));
}

export function matchAgainstCatalog(input, catalog, options = {}) {
  const matches = findCatalogMatches(input, catalog, { ...options, limit: 1 });
  return matches.length ? matches[0] : null;
}

const api = {
  cleanComicFileName,
  buildComicLookupQuery,
  parseComicFilename,
  normalizeSearchText,
  findCatalogMatches,
  matchAgainstCatalog,
};

if (typeof globalThis !== 'undefined') {
  globalThis.PanelCore = Object.assign(globalThis.PanelCore || {}, api, { metadata: api });
}
