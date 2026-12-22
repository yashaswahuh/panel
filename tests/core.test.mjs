import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import zlib from 'node:zlib';
import { fileURLToPath } from 'node:url';

import {
  PANEL_COLORS,
  PUBLISHER_BADGES,
  PANEL_TYPOGRAPHY,
  PANEL_SPACING,
  PANEL_RADII,
  PANEL_MOTION,
  getPublisherBadge,
  getThemePalette,
} from '../core/tokens.js';

import {
  ALLOWED_COMIC_EXTENSIONS,
  isAllowedComicFile,
  isBlockedExtension,
  detectMagicFormat,
  validateMagicBytes,
  sanitizeFilename,
  validateComicFile,
} from '../core/file-validation.js';

import {
  isComicImageEntry,
  getImageMimeType,
  naturalComicCompare,
  sortComicPages,
  parseComicInfoXml,
  parseZipDirectory,
  extractZipArchive,
} from '../core/archive.js';

import {
  cleanComicFileName,
  buildComicLookupQuery,
  parseComicFilename,
  matchAgainstCatalog,
} from '../core/metadata.js';

import {
  STORAGE_KEYS,
  createMemoryStorage,
  createProgressStore,
  computeReadingStreak,
} from '../core/progress.js';

import {
  SYNC_VERSION,
  exportSyncPayload,
  parseSyncPayload,
  applySyncToStore,
} from '../core/sync.js';

import {
  PanelCoverCard,
  PanelSectionHeader,
  PanelChip,
  PanelButton,
  PanelEmptyState,
  PanelErrorState,
  PanelSkeleton,
  PanelSidePanel,
  PanelToast,
} from '../core/ui-components.js';

import '../core/index.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = path.resolve(__dirname, '..');

/**
 * Builds a minimal valid ZIP archive buffer in memory for testing EOCD & Central Directory parsing.
 * Supports method 0 (STORE) and method 8 (DEFLATE).
 */
function buildSyntheticZip(entries) {
  const localChunks = [];
  const cdChunks = [];
  let offset = 0;

  for (const item of entries) {
    const nameBytes = Buffer.from(item.name, 'utf8');
    const rawData = Buffer.isBuffer(item.data) ? item.data : Buffer.from(item.data, 'utf8');
    const method = item.compress ? 8 : 0;
    const compData = item.compress ? zlib.deflateRawSync(rawData) : rawData;

    const lh = Buffer.alloc(30);
    lh.writeUInt32LE(0x04034b50, 0);
    lh.writeUInt16LE(20, 4); // version needed
    lh.writeUInt16LE(0x0800, 6); // UTF-8 flag
    lh.writeUInt16LE(method, 8);
    lh.writeUInt32LE(0, 14); // crc32 (unused by reader)
    lh.writeUInt32LE(compData.length, 18);
    lh.writeUInt32LE(rawData.length, 22);
    lh.writeUInt16LE(nameBytes.length, 26);
    lh.writeUInt16LE(0, 28);

    localChunks.push(lh, nameBytes, compData);

    const cd = Buffer.alloc(46);
    cd.writeUInt32LE(0x02014b50, 0);
    cd.writeUInt16LE(20, 4);
    cd.writeUInt16LE(20, 6);
    cd.writeUInt16LE(0x0800, 8);
    cd.writeUInt16LE(method, 10);
    cd.writeUInt32LE(0, 16);
    cd.writeUInt32LE(compData.length, 20);
    cd.writeUInt32LE(rawData.length, 24);
    cd.writeUInt16LE(nameBytes.length, 28);
    cd.writeUInt16LE(0, 30);
    cd.writeUInt16LE(0, 32);
    cd.writeUInt32LE(offset, 42);

    cdChunks.push(cd, nameBytes);
    offset += lh.length + nameBytes.length + compData.length;
  }

  const cdBuffer = Buffer.concat(cdChunks);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(entries.length, 8);
  eocd.writeUInt16LE(entries.length, 10);
  eocd.writeUInt32LE(cdBuffer.length, 12);
  eocd.writeUInt32LE(offset, 16);

  return Buffer.concat([...localChunks, cdBuffer, eocd]);
}

test('design tokens match Android DesignTokens.kt, Color.kt, and Type.kt', () => {
  assert.equal(PANEL_COLORS.dark.background, '#0E0E11');
  assert.equal(PANEL_COLORS.dark.surface, '#17171C');
  assert.equal(PANEL_COLORS.dark.surfaceRaised, '#222229');
  assert.equal(PANEL_COLORS.dark.accent, '#E53935');
  assert.equal(PANEL_COLORS.light.accent, '#C62828');
  assert.equal(PANEL_COLORS.amoled.background, '#000000');

  assert.equal(PANEL_TYPOGRAPHY.sansFamily, 'Plus Jakarta Sans');
  assert.equal(PANEL_TYPOGRAPHY.monoFamily, 'JetBrains Mono');
  assert.deepEqual(
    [
      PANEL_TYPOGRAPHY.scale.title.fontSize,
      PANEL_TYPOGRAPHY.scale.section.fontSize,
      PANEL_TYPOGRAPHY.scale.body.fontSize,
      PANEL_TYPOGRAPHY.scale.caption.fontSize,
      PANEL_TYPOGRAPHY.scale.mono.fontSize,
    ],
    [22, 16, 14, 12, 11]
  );

  assert.deepEqual(
    [PANEL_SPACING.xs, PANEL_SPACING.sm, PANEL_SPACING.md, PANEL_SPACING.lg, PANEL_SPACING.xl, PANEL_SPACING.xxl],
    [4, 8, 12, 16, 24, 32]
  );
  assert.deepEqual(
    [PANEL_RADII.thumb, PANEL_RADII.card, PANEL_RADII.sheet, PANEL_RADII.chip],
    [8, 12, 20, 9999]
  );
  assert.equal(PANEL_MOTION.fastMs, 160);
  assert.equal(PANEL_MOTION.defaultMs, 220);

  assert.equal(PUBLISHER_BADGES.marvel.color, '#E53935');
  assert.equal(getPublisherBadge('dc').color, '#2B7CE9');
  assert.equal(getThemePalette('dark', { amoled: true }).background, '#000000');
});

test('file-validation enforces strict .cbz/.cbr/.zip/.pdf allowlist and magic bytes', () => {
  assert.deepEqual([...ALLOWED_COMIC_EXTENSIONS], ['cbz', 'cbr', 'zip', 'pdf']);

  for (const good of ['issue1.cbz', 'run.CBR', 'archive.zip', 'https://example.org/book.pdf?dl=1']) {
    assert.equal(isAllowedComicFile(good), true, `Expected ${good} to be allowed`);
  }

  for (const bad of ['malware.exe', 'app.apk', 'install.sh', 'page.html', 'script.js', 'notes.txt', 'archive.rar']) {
    assert.equal(isAllowedComicFile(bad), false, `Expected ${bad} to be rejected`);
  }
  assert.equal(isBlockedExtension('payload.exe'), true);
  assert.equal(isBlockedExtension('payload.apk'), true);

  const zipBytes = Uint8Array.from([0x50, 0x4b, 0x03, 0x04, 0x14, 0x00]);
  const rarBytes = Uint8Array.from([0x52, 0x61, 0x72, 0x21, 0x1a, 0x07, 0x01, 0x00]);
  const pdfBytes = Buffer.from('%PDF-1.7\n', 'ascii');
  const exeBytes = Uint8Array.from([0x4d, 0x5a, 0x90, 0x00]);

  assert.equal(detectMagicFormat(zipBytes), 'zip');
  assert.equal(detectMagicFormat(rarBytes), 'rar');
  assert.equal(detectMagicFormat(pdfBytes), 'pdf');
  assert.equal(detectMagicFormat(exeBytes), null);

  assert.equal(validateMagicBytes(zipBytes, 'cbz').valid, true);
  assert.equal(validateMagicBytes(rarBytes, 'cbr').valid, true);
  assert.equal(validateMagicBytes(pdfBytes, 'pdf').valid, true);
  assert.equal(validateMagicBytes(exeBytes, 'cbz').valid, false);
  assert.equal(validateMagicBytes(pdfBytes, 'cbz').valid, false);

  const spoofed = validateComicFile({ name: '../../evil/setup.exe', bytes: exeBytes });
  assert.equal(spoofed.valid, false);
  assert.equal(sanitizeFilename('../../evil/CON.cbz'), 'comic.cbz');
  assert.equal(sanitizeFilename('Spider-Man: Back in Black #1?.cbz'), 'Spider-Man_ Back in Black #1_.cbz');
});

test('archive parser extracts ZIP/CBZ pages in natural order and parses ComicInfo.xml', async () => {
  const comicInfoXml = `<?xml version="1.0" encoding="utf-8"?>
<ComicInfo>
  <Series>House of X</Series>
  <Title>The House That Xavier Built</Title>
  <Number>1</Number>
  <Volume>1</Volume>
  <Year>2019</Year>
  <Publisher>Marvel &amp; Co.</Publisher>
  <Writer>Jonathan Hickman</Writer>
  <Penciller>Pepe Larraz</Penciller>
  <Summary>Mutants build a sovereign nation on Krakoa.</Summary>
  <PageCount>56</PageCount>
</ComicInfo>`;

  const zipBuffer = buildSyntheticZip([
    { name: '__MACOSX/._page1.jpg', data: 'junk', compress: false },
    { name: '.DS_Store', data: 'junk', compress: false },
    { name: 'page10.jpg', data: Buffer.from([10, 10]), compress: true },
    { name: 'page2.png', data: Buffer.from([2, 2]), compress: false },
    { name: 'page1.webp', data: Buffer.from([1, 1]), compress: true },
    { name: 'ComicInfo.xml', data: comicInfoXml, compress: true },
  ]);

  const dir = parseZipDirectory(zipBuffer);
  assert.equal(dir.imageEntries.length, 3);
  assert.deepEqual(
    dir.imageEntries.map((e) => e.name),
    ['page1.webp', 'page2.png', 'page10.jpg']
  );
  assert.ok(dir.comicInfoEntry);

  const extracted = await extractZipArchive(zipBuffer);
  assert.equal(extracted.totalPages, 3);
  assert.equal(extracted.pages[0].mimeType, 'image/webp');
  assert.equal(extracted.pages[1].mimeType, 'image/png');
  assert.equal(extracted.pages[2].mimeType, 'image/jpeg');
  assert.deepEqual(Array.from(extracted.pages[0].bytes), [1, 1]);
  assert.deepEqual(Array.from(extracted.pages[2].bytes), [10, 10]);

  assert.deepEqual(extracted.comicInfo, {
    series: 'House of X',
    title: 'The House That Xavier Built',
    number: '1',
    volume: 1,
    year: 2019,
    month: null,
    day: null,
    publisher: 'Marvel & Co.',
    writer: 'Jonathan Hickman',
    penciller: 'Pepe Larraz',
    inker: null,
    colorist: null,
    summary: 'Mutants build a sovereign nation on Krakoa.',
    pageCount: 56,
    web: null,
  });

  assert.equal(isComicImageEntry('__MACOSX/001.jpg'), false);
  assert.equal(isComicImageEntry('001.jpg'), true);
  assert.equal(getImageMimeType('cover.PNG'), 'image/png');
  assert.ok(naturalComicCompare('page2.jpg', 'page10.jpg') < 0);
  assert.deepEqual(sortComicPages(['10.jpg', '2.jpg', '1.jpg']), ['1.jpg', '2.jpg', '10.jpg']);
  assert.throws(() => parseZipDirectory(Buffer.from('not a zip')), /too small/);
  assert.throws(() => parseZipDirectory(Buffer.alloc(32, 0x41)), /EOCD/);
  assert.equal(parseComicInfoXml('<NotComicInfo/>'), null);
});

test('metadata utilities clean filenames, parse series/issue/vol/year/annual, and match catalog', () => {
  assert.equal(
    cleanComicFileName('Amazing_Spider-Man_#129_(1974)_[Digital-Empire].cbz'),
    'Amazing Spider-Man #129'
  );
  assert.equal(
    buildComicLookupQuery('Avengers - Complete Collection Vol 4 (2015) [Digital-Empire].cbz'),
    'Avengers 4'
  );

  const p1 = parseComicFilename('Amazing_Spider-Man_#129_(1974)_[Digital].cbz');
  assert.equal(p1.series, 'Amazing Spider-Man');
  assert.equal(p1.issue, 129);
  assert.equal(p1.year, 1974);
  assert.equal(p1.annual, false);

  const p2 = parseComicFilename('Uncanny X-Men Annual #14 (1990).cbz');
  assert.equal(p2.series, 'Uncanny X-Men');
  assert.equal(p2.issue, 14);
  assert.equal(p2.annual, true);
  assert.equal(p2.year, 1990);

  const p3 = parseComicFilename('Batman Vol. 3 050 (2018).cbz');
  assert.equal(p3.series, 'Batman');
  assert.equal(p3.volume, 3);
  assert.equal(p3.issue, 50);
  assert.equal(p3.year, 2018);

  const p4 = parseComicFilename('Spider-Man 2099 #1 (1992).cbz');
  assert.equal(p4.series, 'Spider-Man 2099');
  assert.equal(p4.issue, 1);
  assert.equal(p4.year, 1992);

  // Load real data/catalog.js into an isolated VM sandbox to verify real-world matching
  const catalogSrc = fs.readFileSync(path.join(ROOT_DIR, 'data', 'catalog.js'), 'utf8');
  const sandbox = { window: {} };
  vm.runInNewContext(catalogSrc, sandbox);
  const catalog = sandbox.window.MARVEL_CATALOG;
  assert.ok(catalog);

  const matched = matchAgainstCatalog('Marvel Comics #1 (1939).cbz', catalog);
  assert.ok(matched);
  assert.equal(matched.id, 'm1');

  const matchedXml = matchAgainstCatalog(
    {
      filename: 'unknown_scan.cbz',
      comicInfo: { series: 'Captain America Comics', number: '1', year: 1941, publisher: 'Marvel' },
    },
    catalog
  );
  assert.ok(matchedXml);
  assert.equal(matchedXml.id, 'm2');
});

test('progress store preserves localStorage keys, enforces no built-in download sources, and computes streaks', () => {
  const mem = createMemoryStorage({
    [STORAGE_KEYS.sources]: JSON.stringify([
      { id: 'getcomics', name: 'GetComics', urlTemplate: 'https://getcomics.org/?s={query}', builtIn: true },
      { id: 'custom_1', name: 'My OPDS', urlTemplate: 'https://my-library.local/?q={query}', builtIn: false },
    ]),
  });
  const store = createProgressStore(mem);

  assert.equal(STORAGE_KEYS.readIds, 'marvel_roadmap_read_v1');
  assert.equal(STORAGE_KEYS.bookmarks, 'marvel_roadmap_bookmarks_v1');
  assert.equal(STORAGE_KEYS.readerHistory, 'panel_reader_history_v1');
  assert.equal(STORAGE_KEYS.customLists, 'panel_custom_lists_v1');

  // Hard constraint: built-in download sources are never exposed
  const sources = store.getSources();
  assert.equal(sources.length, 1);
  assert.equal(sources[0].id, 'custom_1');

  assert.equal(store.toggleReadId('m1'), true);
  assert.equal(store.toggleBookmark('m2'), true);
  assert.deepEqual(JSON.parse(mem.getItem(STORAGE_KEYS.readIds)), ['m1']);
  assert.deepEqual(JSON.parse(mem.getItem(STORAGE_KEYS.bookmarks)), ['m2']);

  store.upsertReaderHistory({ id: 'c1::100', title: 'Test Comic #1', format: 'CBZ', currentPage: 5, totalPages: 24 });
  assert.equal(store.getReaderHistory().length, 1);
  assert.equal(store.getReaderHistory()[0].currentPage, 5);

  assert.equal(computeReadingStreak(['2026-12-20', '2026-12-21', '2026-12-22'], '2026-12-22'), 3);
  assert.equal(computeReadingStreak(['2026-12-19', '2026-12-20'], '2026-12-22'), 0);
});

test('sync v1 and v2 round-trip cleanly with backwards compatibility', () => {
  // 1. Legacy v1 bare array
  const legacyArr = parseSyncPayload('["m1", "m2", "m1"]');
  assert.equal(legacyArr.ok, true);
  assert.equal(legacyArr.version, 1);
  assert.deepEqual(legacyArr.data.readIds, ['m1', 'm2']);

  // 2. Legacy v1 object
  const v1Obj = parseSyncPayload(JSON.stringify({
    readIds: ['m1'],
    bookmarks: ['m3'],
    customSources: [
      { id: 'getcomics', name: 'GetComics', urlTemplate: 'https://getcomics.org/?s={query}', builtIn: true },
      { id: 'my_src', name: 'Private Server', urlTemplate: 'https://comics.local/search?q={query}' },
    ],
    customLists: [{ id: 'l1', name: 'Favorites', items: [{ type: 'milestone', refId: 'm1', title: 'M1' }] }],
  }));
  assert.equal(v1Obj.ok, true);
  assert.equal(v1Obj.version, 1);
  assert.equal(v1Obj.data.customSources.length, 1);
  assert.equal(v1Obj.data.customSources[0].id, 'my_src');

  // 3. v2 store round-trip (including comicProgress, favorites, tags, shortcuts, settings)
  const srcStore = createProgressStore(createMemoryStorage());
  srcStore.setReadIds(['m1', 'm4']);
  srcStore.setBookmarks(['m2']);
  srcStore.setCustomLists([{ id: 'list_1', name: 'X-Men', note: 'Krakoa', items: [{ type: 'milestone', refId: 'm4', title: 'HoX' }] }]);
  srcStore.upsertReaderHistory({ id: 'hox1::400', title: 'House of X #1', format: 'CBZ', currentPage: 12, totalPages: 48, bookmarkedPages: [3, 12] });
  srcStore.setFavorites(['hox1::400']);
  srcStore.setComicTags({ 'hox1::400': ['x-men', 'krakoa'] });
  srcStore.setReaderShortcuts({ next: 'ArrowRight', info: 'i', magnifier: 'z' });
  srcStore.recordReadingDate('2026-12-22');
  srcStore.setTheme({ themeMode: 'dark', amoled: true, accent: 'crimson' });

  const exportedJson = exportSyncPayload(srcStore);
  const parsedV2 = JSON.parse(exportedJson);
  assert.equal(parsedV2.version, SYNC_VERSION);
  assert.deepEqual(parsedV2.readIds, ['m1', 'm4']);
  assert.equal(parsedV2.comicProgress.length, 1);
  assert.equal(parsedV2.comicProgress[0].currentPage, 12);
  assert.deepEqual(parsedV2.favorites, ['hox1::400']);
  assert.deepEqual(parsedV2.tags['hox1::400'], ['x-men', 'krakoa']);
  assert.equal(parsedV2.shortcuts.magnifier, 'z');
  assert.equal(parsedV2.settings.amoled, true);

  const destStore = createProgressStore(createMemoryStorage());
  const applied = applySyncToStore(exportedJson, destStore);
  assert.equal(applied.ok, true);
  assert.equal(applied.version, 2);
  assert.deepEqual(destStore.getReadIds(), ['m1', 'm4']);
  assert.deepEqual(destStore.getBookmarks(), ['m2']);
  assert.equal(destStore.getCustomLists().length, 1);
  assert.equal(destStore.getReaderHistory()[0].currentPage, 12);
  assert.deepEqual(destStore.getFavorites(), ['hox1::400']);
  assert.deepEqual(destStore.getComicTags(), { 'hox1::400': ['x-men', 'krakoa'] });
  assert.equal(destStore.getReaderShortcuts().magnifier, 'z');
  assert.deepEqual(destStore.getReadingDates(), ['2026-12-22']);
  assert.equal(destStore.getTheme().amoled, true);

  // 4. v2 partial payload preserves existing readIds while applying comicProgress + settings
  const partialRes = applySyncToStore(
    JSON.stringify({
      version: 2,
      comicProgress: [{ key: 'dd1::200', title: 'Daredevil #1', current_page: 7, page_count: 22, saved_zoom: 1.5 }],
      settings: { themeMode: 'light', accent: 'cosmic' },
    }),
    destStore
  );
  assert.equal(partialRes.ok, true);
  assert.deepEqual(destStore.getReadIds(), ['m1', 'm4']);
  assert.equal(destStore.getReaderHistory().some((h) => h.id === 'dd1::200' && h.currentPage === 7), true);
  assert.equal(destStore.getTheme().themeMode, 'light');

  assert.equal(parseSyncPayload('{bad json').ok, false);
  assert.equal(parseSyncPayload(JSON.stringify({ version: 99, readIds: [] })).ok, false);
});

test('ui-components render standardized XSS-safe HTML and attach to globalThis.PanelCore', () => {
  const card = PanelCoverCard({ title: 'Spider-Man <1>', badgeText: 'Marvel', publisherId: 'marvel', progress: 0.5 });
  assert.ok(card.includes('Spider-Man &lt;1&gt;'));
  assert.ok(card.includes('width:50%'));
  assert.ok(PanelSectionHeader({ title: 'Continue Reading', actionLabel: 'See all' }).includes('panel-section-header'));
  assert.ok(PanelChip({ label: 'Marvel', selected: true, publisherId: 'marvel' }).includes('is-selected'));
  assert.ok(PanelButton({ label: 'Open', variant: 'primary' }).includes('panel-btn--primary'));
  assert.ok(PanelEmptyState({ title: 'Empty', message: 'No comics' }).includes('panel-empty-state'));
  assert.ok(PanelErrorState({ message: 'Failed' }).includes('Retry'));
  assert.ok(PanelSkeleton({ variant: 'cover', count: 2 }).includes('panel-skeleton-cover'));
  assert.ok(PanelSidePanel({ title: 'Details', open: true }).includes('is-open'));
  assert.ok(PanelToast({ message: 'Saved' }).includes('panel-toast'));

  assert.ok(globalThis.PanelCore);
  assert.equal(typeof globalThis.PanelCore.validateComicFile, 'function');
  assert.equal(typeof globalThis.PanelCore.parseZipDirectory, 'function');
  assert.equal(typeof globalThis.PanelCore.parseComicFilename, 'function');
  assert.equal(typeof globalThis.PanelCore.createProgressStore, 'function');
  assert.equal(typeof globalThis.PanelCore.exportSyncPayload, 'function');
  assert.equal(typeof globalThis.PanelCore.PanelCoverCard, 'function');
});

test('PWA manifest file_handlers and service worker shell assets are properly configured', () => {
  const manifestRaw = fs.readFileSync(path.join(ROOT_DIR, 'manifest.webmanifest'), 'utf8');
  const manifest = JSON.parse(manifestRaw);
  assert.ok(Array.isArray(manifest.file_handlers) && manifest.file_handlers.length > 0);
  const handler = manifest.file_handlers[0];
  assert.equal(handler.action, './');
  const acceptedExts = Object.values(handler.accept || {}).flat();
  for (const ext of ['.cbz', '.cbr', '.zip', '.pdf']) {
    assert.ok(acceptedExts.includes(ext), `Expected manifest file_handlers to accept ${ext}`);
  }

  const swSrc = fs.readFileSync(path.join(ROOT_DIR, 'sw.js'), 'utf8');
  assert.ok(swSrc.includes("panel-shell-v2"));
  assert.ok(swSrc.includes('./core/worker/archive-worker.js'));
});
