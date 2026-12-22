const IMAGE_EXT_RE = /\.(jpe?g|png|webp|gif|avif|bmp)$/i;

const MIME_MAP = Object.freeze({
  jpg: 'image/jpeg',
  jpeg: 'image/jpeg',
  png: 'image/png',
  webp: 'image/webp',
  gif: 'image/gif',
  avif: 'image/avif',
  bmp: 'image/bmp',
});

function toBytesAndView(input) {
  if (input instanceof ArrayBuffer) {
    return { bytes: new Uint8Array(input), view: new DataView(input) };
  }
  if (ArrayBuffer.isView(input)) {
    const bytes = new Uint8Array(input.buffer, input.byteOffset, input.byteLength);
    const view = new DataView(input.buffer, input.byteOffset, input.byteLength);
    return { bytes, view };
  }
  throw new TypeError('Expected ArrayBuffer or TypedArray for archive input.');
}

export function isComicImageEntry(name) {
  if (!name || typeof name !== 'string' || name.endsWith('/')) return false;
  const norm = name.replace(/\\/g, '/');
  if (/^__MACOSX\//i.test(norm)) return false;
  const base = norm.split('/').pop() || '';
  if (!base || base.startsWith('.')) return false;
  return IMAGE_EXT_RE.test(base);
}

export function getImageMimeType(name) {
  const clean = String(name || '').split('?')[0].split('#')[0];
  const ext = clean.includes('.') ? clean.split('.').pop().toLowerCase() : '';
  return MIME_MAP[ext] || 'image/jpeg';
}

export function naturalComicCompare(a, b) {
  const la = String(a || '').toLowerCase();
  const lb = String(b || '').toLowerCase();
  let ia = 0;
  let ib = 0;

  while (ia < la.length && ib < lb.length) {
    const ca = la.charCodeAt(ia);
    const cb = lb.charCodeAt(ib);
    const da = ca >= 48 && ca <= 57;
    const db = cb >= 48 && cb <= 57;

    if (da && db) {
      let ea = ia;
      while (ea < la.length && la.charCodeAt(ea) >= 48 && la.charCodeAt(ea) <= 57) ea++;
      let eb = ib;
      while (eb < lb.length && lb.charCodeAt(eb) >= 48 && lb.charCodeAt(eb) <= 57) eb++;

      const sa = la.slice(ia, ea).replace(/^0+/, '');
      const sb = lb.slice(ib, eb).replace(/^0+/, '');

      if (sa.length !== sb.length) return sa.length < sb.length ? -1 : 1;
      if (sa !== sb) return sa < sb ? -1 : 1;

      const lenA = ea - ia;
      const lenB = eb - ib;
      if (lenA !== lenB) return lenA < lenB ? -1 : 1;

      ia = ea;
      ib = eb;
    } else {
      if (ca !== cb) return ca < cb ? -1 : 1;
      ia++;
      ib++;
    }
  }

  return la.length === lb.length ? 0 : (la.length < lb.length ? -1 : 1);
}

export function sortComicPages(items, getName = (x) => (typeof x === 'string' ? x : x?.name || '')) {
  return [...(items || [])].sort((a, b) => naturalComicCompare(getName(a), getName(b)));
}

function decodeXmlEntities(str) {
  return String(str || '')
    .replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g, '$1')
    .replace(/&#x([0-9a-fA-F]+);/g, (_, hex) => String.fromCodePoint(parseInt(hex, 16)))
    .replace(/&#(\d+);/g, (_, dec) => String.fromCodePoint(parseInt(dec, 10)))
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'")
    .replace(/&amp;/g, '&');
}

function extractXmlTag(xml, tagName) {
  const re = new RegExp(`<${tagName}(?:\\s[^>]*)?>([\\s\\S]*?)<\\/${tagName}>`, 'i');
  const m = xml.match(re);
  if (!m) return null;
  const val = decodeXmlEntities(m[1]).trim();
  return val === '' ? null : val;
}

function toNullableInt(val) {
  if (val == null) return null;
  const n = parseInt(String(val).trim(), 10);
  return Number.isFinite(n) ? n : null;
}

export function parseComicInfoXml(xmlText) {
  if (!xmlText || typeof xmlText !== 'string') return null;
  if (!/<ComicInfo\b/i.test(xmlText)) return null;

  return {
    series: extractXmlTag(xmlText, 'Series'),
    title: extractXmlTag(xmlText, 'Title'),
    number: extractXmlTag(xmlText, 'Number'),
    volume: toNullableInt(extractXmlTag(xmlText, 'Volume')),
    year: toNullableInt(extractXmlTag(xmlText, 'Year')),
    month: toNullableInt(extractXmlTag(xmlText, 'Month')),
    day: toNullableInt(extractXmlTag(xmlText, 'Day')),
    publisher: extractXmlTag(xmlText, 'Publisher'),
    writer: extractXmlTag(xmlText, 'Writer'),
    penciller: extractXmlTag(xmlText, 'Penciller'),
    inker: extractXmlTag(xmlText, 'Inker'),
    colorist: extractXmlTag(xmlText, 'Colorist'),
    summary: extractXmlTag(xmlText, 'Summary'),
    pageCount: toNullableInt(extractXmlTag(xmlText, 'PageCount')),
    web: extractXmlTag(xmlText, 'Web'),
  };
}

export function parseZipDirectory(input) {
  const { bytes, view } = toBytesAndView(input);
  const len = bytes.length;
  if (len < 22) {
    throw new Error('Invalid CBZ/ZIP archive (file too small).');
  }

  let eocdOffset = -1;
  const minSearch = Math.max(0, len - 65557);
  for (let i = len - 22; i >= minSearch; i--) {
    if (view.getUint32(i, true) === 0x06054b50) {
      eocdOffset = i;
      break;
    }
  }
  if (eocdOffset < 0) {
    throw new Error('Invalid CBZ/ZIP archive (missing EOCD header).');
  }

  const totalEntries = view.getUint16(eocdOffset + 10, true);
  const cdOffset = view.getUint32(eocdOffset + 16, true);
  if (cdOffset > len) {
    throw new Error('Invalid CBZ/ZIP archive (central directory out of bounds).');
  }

  const decoder = new TextDecoder('utf-8');
  const entries = [];
  const imageEntries = [];
  let comicInfoEntry = null;

  let ptr = cdOffset;
  for (let i = 0; i < totalEntries && ptr + 46 <= len; i++) {
    if (view.getUint32(ptr, true) !== 0x02014b50) break;
    const flags = view.getUint16(ptr + 8, true);
    const method = view.getUint16(ptr + 10, true);
    const crc32 = view.getUint32(ptr + 16, true);
    const compSize = view.getUint32(ptr + 20, true);
    const uncompSize = view.getUint32(ptr + 24, true);
    const nameLen = view.getUint16(ptr + 28, true);
    const extraLen = view.getUint16(ptr + 30, true);
    const commentLen = view.getUint16(ptr + 32, true);
    const localHeaderOffset = view.getUint32(ptr + 42, true);

    if (ptr + 46 + nameLen > len) break;
    const name = decoder.decode(bytes.subarray(ptr + 46, ptr + 46 + nameLen));
    ptr += 46 + nameLen + extraLen + commentLen;

    const entry = {
      name,
      flags,
      method,
      crc32,
      compSize,
      uncompSize,
      localHeaderOffset,
    };
    entries.push(entry);

    if (isComicImageEntry(name)) {
      imageEntries.push(entry);
    } else if (!comicInfoEntry && /(?:^|\/)comicinfo\.xml$/i.test(name.replace(/\\/g, '/'))) {
      comicInfoEntry = entry;
    }
  }

  imageEntries.sort((a, b) => naturalComicCompare(a.name, b.name));

  return {
    totalEntries,
    entries,
    imageEntries,
    comicInfoEntry,
  };
}

async function inflateRawBytes(rawSlice) {
  if (typeof DecompressionStream !== 'undefined') {
    const ds = new DecompressionStream('deflate-raw');
    const stream = new Blob([rawSlice]).stream().pipeThrough(ds);
    const buf = await new Response(stream).arrayBuffer();
    return new Uint8Array(buf);
  }
  if (typeof process !== 'undefined' && process.versions?.node) {
    const zlib = await import('node:zlib');
    return new Uint8Array(zlib.inflateRawSync(rawSlice));
  }
  throw new Error('Deflate decompression is not supported in this runtime.');
}

export async function extractZipEntry(input, entry) {
  const { bytes, view } = toBytesAndView(input);
  const len = bytes.length;
  const lh = entry.localHeaderOffset;

  if (lh < 0 || lh + 30 > len || view.getUint32(lh, true) !== 0x04034b50) {
    throw new Error(`Invalid ZIP local header for "${entry.name}".`);
  }

  const lhNameLen = view.getUint16(lh + 26, true);
  const lhExtraLen = view.getUint16(lh + 28, true);
  const dataStart = lh + 30 + lhNameLen + lhExtraLen;
  const dataEnd = dataStart + entry.compSize;

  if (dataEnd > len) {
    throw new Error(`Truncated ZIP entry data for "${entry.name}".`);
  }

  const rawSlice = bytes.subarray(dataStart, dataEnd);
  if (entry.method === 0) {
    return new Uint8Array(rawSlice);
  }
  if (entry.method === 8) {
    return inflateRawBytes(rawSlice);
  }
  throw new Error(`Unsupported ZIP compression method (${entry.method}) for "${entry.name}".`);
}

export async function extractZipArchive(input) {
  const dir = parseZipDirectory(input);
  if (!dir.imageEntries.length) {
    throw new Error('No comic images (.jpg, .png, .webp, .gif) found inside archive.');
  }

  let comicInfo = null;
  if (dir.comicInfoEntry) {
    try {
      const xmlBytes = await extractZipEntry(input, dir.comicInfoEntry);
      const xmlText = new TextDecoder('utf-8').decode(xmlBytes);
      comicInfo = parseComicInfoXml(xmlText);
    } catch {
      comicInfo = null;
    }
  }

  const pages = [];
  for (const entry of dir.imageEntries) {
    const outBytes = await extractZipEntry(input, entry);
    pages.push({
      name: entry.name,
      mimeType: getImageMimeType(entry.name),
      bytes: outBytes,
    });
  }

  return {
    pages,
    comicInfo,
    totalPages: pages.length,
  };
}

const api = {
  isComicImageEntry,
  getImageMimeType,
  naturalComicCompare,
  sortComicPages,
  parseComicInfoXml,
  parseZipDirectory,
  extractZipEntry,
  extractZipArchive,
};

if (typeof globalThis !== 'undefined') {
  globalThis.PanelCore = Object.assign(globalThis.PanelCore || {}, api, { archive: api });
}
