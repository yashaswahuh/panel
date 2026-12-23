import test from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import zlib from 'node:zlib';
import { fileURLToPath } from 'node:url';

import { buildWeb } from '../scripts/build-web.mjs';
import {
  isAllowedComicFile,
  validateComicFile,
  sanitizeFilename,
} from '../core/file-validation.js';
import { extractZipArchive } from '../core/archive.js';
import { matchAgainstCatalog } from '../core/metadata.js';
import { createMemoryStorage, createProgressStore } from '../core/progress.js';
import { exportSyncPayload, applySyncToStore } from '../core/sync.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = path.resolve(__dirname, '..');
const DIST_DIR = path.join(ROOT_DIR, 'dist');

function buildStoredOrDeflateZip(entries) {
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
    lh.writeUInt16LE(20, 4);
    lh.writeUInt16LE(0x0800, 6);
    lh.writeUInt16LE(method, 8);
    lh.writeUInt32LE(compData.length, 18);
    lh.writeUInt32LE(rawData.length, 22);
    lh.writeUInt16LE(nameBytes.length, 26);
    localChunks.push(lh, nameBytes, compData);

    const cd = Buffer.alloc(46);
    cd.writeUInt32LE(0x02014b50, 0);
    cd.writeUInt16LE(20, 4);
    cd.writeUInt16LE(20, 6);
    cd.writeUInt16LE(0x0800, 8);
    cd.writeUInt16LE(method, 10);
    cd.writeUInt32LE(compData.length, 20);
    cd.writeUInt32LE(rawData.length, 24);
    cd.writeUInt16LE(nameBytes.length, 28);
    cd.writeUInt32LE(offset, 42);
    cdChunks.push(cd, nameBytes);

    offset += lh.length + nameBytes.length + compData.length;
  }

  const cdBuf = Buffer.concat(cdChunks);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(entries.length, 8);
  eocd.writeUInt16LE(entries.length, 10);
  eocd.writeUInt32LE(cdBuf.length, 12);
  eocd.writeUInt32LE(offset, 16);
  return Buffer.concat([...localChunks, cdBuf, eocd]);
}

function collectSourceFiles(dirPath, exts) {
  if (!fs.existsSync(dirPath)) return [];
  const results = [];
  for (const entry of fs.readdirSync(dirPath, { withFileTypes: true })) {
    const full = path.join(dirPath, entry.name);
    if (entry.isDirectory()) {
      results.push(...collectSourceFiles(full, exts));
    } else if (entry.isFile() && exts.some((ext) => entry.name.endsWith(ext))) {
      results.push(full);
    }
  }
  return results;
}

test('smoke: buildWeb bundles all required web/desktop assets into dist/', () => {
  const stats = buildWeb();
  assert.ok(stats.files >= 18);

  const expected = [
    'index.html',
    'styles.css',
    'app.js',
    'reader.js',
    'manifest.webmanifest',
    'sw.js',
    'core/worker/archive-worker.js',
  ];
  for (const rel of expected) {
    assert.equal(fs.existsSync(path.join(DIST_DIR, rel)), true, `Missing dist/${rel}`);
  }
});

test('smoke: zero hardcoded download sources in web-shared, core, and desktop modules', () => {
  const bannedRe = /getcomics|comics\.codes/i;
  const targets = [
    path.join(ROOT_DIR, 'desktop-library.js'),
    path.join(ROOT_DIR, 'desktop-extras.js'),
    ...collectSourceFiles(path.join(ROOT_DIR, 'core'), ['.js']),
  ];

  for (const file of targets) {
    if (!fs.existsSync(file)) continue;
    const content = fs.readFileSync(file, 'utf8');
    assert.equal(bannedRe.test(content), false, `Hardcoded download source found in ${path.relative(ROOT_DIR, file)}`);
  }

  // Ensure built-in default sources exist in app.js while core/desktop modules stay clean
  const appJs = fs.readFileSync(path.join(ROOT_DIR, 'app.js'), 'utf8');
  assert.match(appJs, /function loadBuiltInSources\(\)/);
});

test('smoke: index.html includes manifest, tokens.css, and required views/shortcuts', () => {
  const html = fs.readFileSync(path.join(ROOT_DIR, 'index.html'), 'utf8');
  for (const needle of [
    'manifest.webmanifest',
    'core/tokens.css',
    'view-home',
    'view-releases',
    'view-live',
    'view-roadmap',
    'view-reader',
    'view-settings',
    'command-palette-modal',
  ]) {
    assert.ok(html.includes(needle), `index.html missing required hook: ${needle}`);
  }
});

test('smoke: end-to-end validation, CBZ/ComicInfo parsing, catalog matching, progress & sync v1/v2', async () => {
  // 1. Strict allowlist + rejection
  for (const okExt of ['issue1.cbz', 'issue2.cbr', 'pack.zip', 'book.pdf']) {
    assert.equal(isAllowedComicFile(okExt), true);
  }
  for (const badExt of ['virus.exe', 'payload.apk', 'run.sh', 'phish.html']) {
    assert.equal(isAllowedComicFile(badExt), false);
    assert.equal(validateComicFile({ name: badExt, bytes: Buffer.from('MZ') }).valid, false);
  }
  assert.equal(sanitizeFilename('../../evil.cbz'), 'evil.cbz');

  // 2. Synthetic CBZ with ComicInfo.xml
  const cbzBytes = buildStoredOrDeflateZip([
    {
      name: 'ComicInfo.xml',
      data: '<ComicInfo><Series>Marvel Comics</Series><Number>1</Number><Year>1939</Year><Publisher>Marvel</Publisher><PageCount>2</PageCount></ComicInfo>',
      compress: true,
    },
    { name: 'page_10.jpg', data: Buffer.from([0xff, 0xd8, 0xff]), compress: false },
    { name: 'page_2.png', data: Buffer.from([0x89, 0x50, 0x4e, 0x47]), compress: true },
  ]);
  assert.equal(validateComicFile({ name: 'Marvel Comics #1 (1939).cbz', bytes: cbzBytes }).valid, true);

  const archive = await extractZipArchive(cbzBytes);
  assert.equal(archive.totalPages, 2);
  assert.deepEqual(archive.pages.map((p) => p.name), ['page_2.png', 'page_10.jpg']);
  assert.equal(archive.comicInfo.series, 'Marvel Comics');

  // 3. Catalog matching
  const catalogSrc = fs.readFileSync(path.join(ROOT_DIR, 'data', 'catalog.js'), 'utf8');
  const sandbox = { window: {} };
  vm.runInNewContext(catalogSrc, sandbox);
  const matched = matchAgainstCatalog({ filename: 'Marvel Comics #1 (1939).cbz', comicInfo: archive.comicInfo }, sandbox.window.MARVEL_CATALOG);
  assert.ok(matched);
  assert.equal(matched.id, 'm1');

  // 4. Progress + Sync v1/v2 round-trip
  const storeA = createProgressStore(createMemoryStorage());
  storeA.setReadIds(['m1', 'm2']);
  storeA.setBookmarks(['m2']);
  storeA.upsertReaderHistory({ id: 'm1::100', title: 'Marvel Comics #1', format: 'CBZ', currentPage: 1, totalPages: 2 });
  storeA.setFavorites(['m1::100']);
  storeA.setComicTags({ 'm1::100': ['golden-age'] });
  storeA.setReaderShortcuts({ next: 'ArrowRight', info: 'i' });

  const v2Json = exportSyncPayload(storeA);
  const storeB = createProgressStore(createMemoryStorage());
  assert.equal(applySyncToStore('["m1"]', storeB).version, 1);
  assert.deepEqual(storeB.getReadIds(), ['m1']);

  const resV2 = applySyncToStore(v2Json, storeB);
  assert.equal(resV2.ok, true);
  assert.equal(resV2.version, 2);
  assert.deepEqual(storeB.getReadIds(), ['m1', 'm2']);
  assert.deepEqual(storeB.getFavorites(), ['m1::100']);
  assert.deepEqual(storeB.getComicTags(), { 'm1::100': ['golden-age'] });
  assert.equal(storeB.getReaderShortcuts().info, 'i');
});
