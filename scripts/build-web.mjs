import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const ROOT_DIR = path.resolve(__dirname, '..');
const DIST_DIR = path.join(ROOT_DIR, 'dist');

const REQUIRED_FILES = [
  'index.html',
  'styles.css',
  'app.js',
  'reader.js',
  'favicon.png',
  'data/catalog.js',
  'manifest.webmanifest',
  'sw.js',
];

const REQUIRED_DIRS = [
  'core',
  'assets',
];

const OPTIONAL_FILES = [
  'desktop-library.js',
  'desktop-extras.js',
];

function copyFileEnsured(srcRel, stats) {
  const src = path.join(ROOT_DIR, srcRel);
  const dest = path.join(DIST_DIR, srcRel);
  fs.mkdirSync(path.dirname(dest), { recursive: true });
  fs.copyFileSync(src, dest);
  const size = fs.statSync(dest).size;
  stats.files += 1;
  stats.bytes += size;
}

function copyDirRecursive(srcDirRel, stats) {
  const srcDir = path.join(ROOT_DIR, srcDirRel);
  const entries = fs.readdirSync(srcDir, { withFileTypes: true });
  for (const entry of entries) {
    if (entry.name.startsWith('.')) continue;
    const rel = path.join(srcDirRel, entry.name);
    if (entry.isDirectory()) {
      copyDirRecursive(rel, stats);
    } else if (entry.isFile()) {
      copyFileEnsured(rel, stats);
    }
  }
}

function buildWeb() {
  for (const rel of REQUIRED_FILES) {
    const abs = path.join(ROOT_DIR, rel);
    if (!fs.existsSync(abs) || !fs.statSync(abs).isFile()) {
      throw new Error(`Missing required file: ${rel}`);
    }
  }
  for (const rel of REQUIRED_DIRS) {
    const abs = path.join(ROOT_DIR, rel);
    if (!fs.existsSync(abs) || !fs.statSync(abs).isDirectory()) {
      throw new Error(`Missing required directory: ${rel}`);
    }
  }

  fs.rmSync(DIST_DIR, { recursive: true, force: true });
  fs.mkdirSync(DIST_DIR, { recursive: true });

  const stats = { files: 0, bytes: 0 };

  for (const rel of REQUIRED_FILES) {
    copyFileEnsured(rel, stats);
  }
  for (const rel of REQUIRED_DIRS) {
    copyDirRecursive(rel, stats);
  }
  for (const rel of OPTIONAL_FILES) {
    const abs = path.join(ROOT_DIR, rel);
    if (fs.existsSync(abs) && fs.statSync(abs).isFile()) {
      copyFileEnsured(rel, stats);
    }
  }

  const kb = (stats.bytes / 1024).toFixed(1);
  console.log(`[build:web] Bundled ${stats.files} files (${kb} KB) into ${DIST_DIR}`);
  return stats;
}

if (process.argv[1] && path.resolve(process.argv[1]) === __filename) {
  try {
    buildWeb();
  } catch (err) {
    console.error('[build:web] Build failed:', err?.message || err);
    process.exit(1);
  }
}

export { buildWeb };
