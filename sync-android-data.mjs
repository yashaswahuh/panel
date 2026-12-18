import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';

const rootDir = path.dirname(new URL(import.meta.url).pathname.replace(/^\/([A-Za-z]:)/, '$1'));
const catalogJsPath = path.join(rootDir, 'data', 'catalog.js');
const outPath = path.join(rootDir, 'android', 'app', 'src', 'main', 'assets', 'catalog.json');

const code = fs.readFileSync(catalogJsPath, 'utf8');
const sandbox = { window: {} };
vm.runInNewContext(code, sandbox);

const catalog = sandbox.window.MARVEL_CATALOG;
if (!catalog || !Array.isArray(catalog.roadmap)) {
  throw new Error('window.MARVEL_CATALOG missing or invalid in data/catalog.js');
}

fs.mkdirSync(path.dirname(outPath), { recursive: true });
fs.writeFileSync(outPath, JSON.stringify(catalog));
console.log(`Synced ${catalog.roadmap.length} milestones to ${outPath}`);
