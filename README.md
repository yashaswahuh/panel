# Panel — Comic Book Home, Guides & Reader

**Panel** is a unified comic reading companion across **Web (PWA)**, **Windows Desktop (Tauri 2)**, and **Android (Jetpack Compose)**. Track essential reading roadmaps across Marvel, DC, Dark Horse, and Image, browse monthly releases and live comic databases, manage large local comic libraries, and read `.cbz`, `.zip`, and `.pdf` comics offline.

## Features

- **Unified Design System**: Near-black dark palette (`#0E0E11` / `#17171C` / `#222229`), AMOLED pure-black mode, crisp paper light mode, crimson & custom accent themes, `Plus Jakarta Sans` + `JetBrains Mono` typography (`core/tokens.css`, `core/tokens.js`).
- **Guides, Releases & Search**: Interactive multi-universe reading roadmaps with starter tracks and skip notes, monthly release tracker, and live encyclopedia/database lookup.
- **Web PWA & Reader**:
  - Offline-capable PWA (`manifest.webmanifest`, `sw.js`) with `.cbz`/`.cbr`/`.zip`/`.pdf` file handling (`launchQueue`).
  - Off-thread CBZ/ZIP extraction + `ComicInfo.xml` parsing via Web Worker (`core/worker/archive-worker.js`).
  - `IndexedDB` (`panel_idb_v1`) progress/archive/thumbnail persistence, File System Access API folder picking, auto-hiding HUD, RTL/LTR/Double/Vertical modes, scrubber thumbnail preview, and page grid (`G`).
- **Desktop App (Tauri 2 + Rust)**:
  - Native Windows installer (`.msi`) reusing `dist/` via WebView2 with persistent window state, native menus, single-instance file associations, `Ctrl+K` Command Palette, and optional System Tray (`Continue Reading` / `Open Library`).
  - **SQLite Library (`panel_library.db`)**: Incremental folder scanner & live `notify` watcher, background cover thumbnail extractor (`panel-asset` custom protocol), virtualized 10,000+ cover grid, sortable table view, Cover Flow carousel, series grouping, smart filters, single/bulk SQLite metadata editor, drag-and-drop reading lists, and duplicate review.
  - **Desktop Reader**: 128 MB LRU page streaming cache, multi-tab reading bar, middle-click drag pan, 2.2x magnifier loupe (`Z`), image filters quick panel (`E`: brightness, contrast, gamma, sharpen, auto-crop white margins, invert, grayscale), Info side panel (`I`), bookmarks (`B`), adjacent issue navigation (`[` / `]`), and rebindable keyboard shortcuts (`?`).
  - **Downloads Manager**: `reqwest` queue with strict `.cbz`/`.cbr`/`.zip`/`.pdf` allowlist, magic-byte header verification, `.part` resume, and automatic library indexing.
- **Cross-Platform Sync v2**: Versioned JSON export/import (`version: 2`, backwards-compatible with v1 arrays/objects) across Web, Desktop, and Android.
- **Privacy & Safety**: Zero hardcoded download sources; strict `.cbz`/`.cbr`/`.zip`/`.pdf` file allowlist and magic-byte validation everywhere.

## Build & Run Commands

### Web & Tests

```powershell
# Install dev dependencies (@tauri-apps/cli)
npm install

# Bundle web assets into dist/
npm run build:web

# Run unit and smoke tests (node:test)
npm test
```

### Desktop (Tauri 2 — Windows)

Prerequisites: Rust (`rustc`/`cargo`), Visual Studio Build Tools, WebView2, and WiX Toolset v3.14 (for `.msi` packaging).

```powershell
# Run desktop app in development mode
npx tauri dev

# Run Rust backend unit tests
cargo test --manifest-path src-tauri/Cargo.toml

# Build production executable and .msi installer
npx tauri build
```

### Android

```powershell
cd android
.\gradlew.bat :app:assembleRelease
```
