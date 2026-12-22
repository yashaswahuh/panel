# Panel v0.3.0 — UI/UX Redesign Notes

## Architecture Audit (Baseline)
- **App**: `com.mcusite.roadmap` ("Panel" v0.3.0), renamed `applicationId` to `com.yashaswahuh.panel`. Jetpack Compose + Material 3 + Coil 2.7 + Palette 1.0, Kotlin 2.3.20, AGP 9.0.1, minSdk 26 / targetSdk 36.
- **Entry & State**: `MainActivity.kt` hosts `Earth616App` managing navigation (`Home`, `Releases`, `Lookup`/Search, `Roadmap`/Guide, `Reader`/Library, plus `Settings` overlay via avatar), `ProgressStore` persistence, folder scanning, metadata enrichment, downloads polling, offline banner, and sheets.
- **Data Layer**: `CatalogModels.kt` (models + `ProgressStore` SharedPreferences + JSON backup/restore), `PublisherCatalog.kt` (`CatalogRegistry`), `MarvelApi.kt` (network lookups & monthly releases — untouched beyond UI wiring).
- **Reader Engine**: `ComicReader.kt` (`SeekableZipReader`, `ComicDocument` with `LruCache(8)`, PDF/CBZ/ZIP support, `ComicReaderScreen`).
- **Downloads**: `DownloadTracker.kt` (strict `.cbz`/`.cbr`/`.zip`/`.pdf` validation, `DownloadManager` queue polling, notification channel `panel_downloads`).
- **Tests**: `app/src/test/kotlin/com/mcusite/roadmap/CatalogSearchTest.kt` (includes new file-type validation unit test).

## Redesign Tokens & Assumptions
- **Theme**: Near-black dark theme (`#0E0E11`), 2 surface levels (`#17171C` surface, `#222229` surfaceRaised), single crimson accent (`#E53935` dark / `#C62828` light) reserved strictly for primary actions & active states. Publisher colors (`Marvel`, `DC`, `Dark Horse`, `Image`, etc.) used only as small dots/badges.
- **Typography**: Single sans family (`Plus Jakarta Sans`) with 4 core sizes (Title `22.sp`, Section Header `16.sp`, Body `14.sp`, Caption `12.sp`) and 2 weights (`Normal`, `SemiBold`). Monospace (`JetBrains Mono`) only for tiny metadata (`11.sp` page counts, issue numbers, dates, counters).
- **Spacing & Shape**: `4/8/12/16/24/32.dp` scale, `16.dp` screen padding, `24.dp` between sections. Radius: `12.dp` cards, `20.dp` sheets, `CircleShape` chips/pills. Elevation via surface tone differences (no shadows).
- **Motion**: `160–220ms` ease-out transitions, respecting system reduce-motion setting (`ANIMATOR_DURATION_SCALE == 0f`).
- **No new third-party dependencies**: Built strictly with existing Compose BOM, Material 3, Icons Extended, Coil, Palette, Coroutines, and Android platform APIs.
- **Package Name**: `applicationId` updated to `com.yashaswahuh.panel`; internal Kotlin `namespace` remains `com.mcusite.roadmap` to avoid unnecessary package churn.
- **Data Safety**: All existing `ProgressStore` keys preserved verbatim; new keys (`savedZoom`, `reader_default_mode`, `reader_default_fit`, `reader_default_bg`, `reader_tap_zones_enabled`, `asked_notif_perm`) are optional with safe defaults.
- **Build & Delivery**: Release APK only (`:app:assembleRelease`). Branch `ui-redesign` left unmerged and not pushed.

## Changelog (Stages 0–10)
- **Stage 0 (Design System)**: Created `ui/theme/DesignTokens.kt`; unified `Color.kt`, `Type.kt`, `Theme.kt`; added standardized `PanelSectionHeader`, `PanelChip`, `PanelPrimaryButton`, `PanelSecondaryButton`, `PanelTertiaryButton`, `PanelProgressBar`, `PanelSkeletonBox`, `PanelCoverSkeleton`, `PanelRowSkeleton`, `PanelCoverCard`, `PanelEmptyState`, and `PanelErrorState` in `ui/ExpressiveComponents.kt`.
- **Stage 1 (Global Chrome)**: Replaced floating pill nav with a solid opaque bottom bar respecting gesture insets (`navigationBarsPadding`), accent active state only, muted inactive items, and haptics. Removed theme toggle from top bar (lives in Settings > Appearance). Added hide-on-scroll top bar via `NestedScrollConnection`.
- **Stage 2 (Home)**: Reordered to 1-line greeting + Continue Reading hero carousel (with empty state pointing to Guide & Library), compact Next in Guide card with Open button, New this month row from Releases (skeletons + retry), and Essential Series with compact Featured card + horizontal cover row. Removed publisher chip row.
- **Stage 3 (Releases)**: Slim sticky header with month switcher, `Pull list: N titles` subtitle, Filter icon with active count badge, and expandable inline search. Filter bottom sheet supports Type (All/Singles/Collections) and multi-select Publishers (Marvel, DC, Dark Horse, Image). 3-column cover grid with small corner badge and 2-line title. Tap opens detail sheet (with Pull List / Mark Read / Find & Download); long-press opens quick actions menu.
- **Stage 4 (Search)**: Single search bar with compact publisher/source dropdown (Marvel, DC DB, Image, Dark Horse, Wiki). 300ms debounced live search; suggested chips hidden once typing. Default view shows clearable recent searches + denser 3-column Explore Iconic Runs strictly filtered to selected source/publisher. Skeleton loaders, no-results suggestions, error retry, and compact result rows.
- **Stage 5 (Guide)**: Universe underline tab row, circular progress ring, reading-path preset dropdown, and single Filter & Sort icon opening bottom sheet (Verdict, Status, Sort, Jump to Era, Find Start quiz). Compact Up Next card. Vertical timeline with collapsible era headers + progress bars + era-completion celebration (haptic + visual pulse + snackbar). Folded iconic stops into eras. Swipe right = mark read, swipe left = save. Milestone detail sheet shows "Open in Reader" when matched in local library.
- **Stage 6 (Library)**: Slim underline tabs (My Comics / Lists), single slim 3-stat strip (Pages read, Comics done, Guide stops), Continue Reading card, filter chips + Sort dropdown, 3-column grid / list toggle, progress bar + NEW / Finished check badges. Moved folder management out to Settings > Library & Storage; added `+` header button sheet (Import comic file / Add folder). Long-press multi-select bulk actions (Read, Unread, Add to list, Remove). Friendly empty state.
- **Stage 7 (Reader)**: Fullscreen by default with auto-hiding HUD (3.5s) and brief "Page X of Y" toast when hidden. 1/3 left/right tap zones (flipped in RTL) + volume keys. Preloads next 2 pages + previous 1 into `LruCache(8)`. Pinch zoom, double-tap fit-width toggle, smooth pan. Labeled page scrubber with floating thumbnail preview card while dragging. Quick-settings sheet: LTR/RTL/Double (landscape)/Vertical, Fit Width/Height/Original, Black/Gray/White backdrop, brightness slider, Keep Screen On, Tap Zones toggle, experimental Guided Panel View toggle. Per-comic page & zoom persistence. Completion card with Mark as done, Next comic, Back to library.
- **Stage 8 (Downloads)**: Created `DownloadTracker.kt` with strict `.cbz`/`.cbr`/`.zip`/`.pdf` validation (blocks `.apk`/`.exe`/`.sh`/`.html`/unknown) enforced in both `downloadComicFile` and `importComicUri`. Added Downloads indicator in top bar (visible when active/failed) opening Downloads queue sheet with progress bars, cancel, retry, open, and "Open when done". Added `POST_NOTIFICATIONS`, `panel_downloads` channel, and contextual permission rationale on first download.
- **Stage 9 (Settings)**: Lightweight divider-separated rows grouped into Profile, Appearance (System/Light/Dark + accent + AMOLED + dynamic color), Reading (default mode, text scale, volume keys, tap zones, high contrast, readable spacing), Library & Storage (folders + live cache size & Clear), Sources & Databases (custom sources empty state + Add source + How to add help dialog + built-in/reference toggles), Data & Sync (backup/restore JSON), and About (Panel v0.3.0).
- **Stage 10 (Polish & Quality)**: Added `ACCESS_NETWORK_STATE` and live offline banner (`Offline — showing cached content`). Streamlined Onboarding to 3 skippable steps (What Panel is, Pick favorite publishers, Add comics folder). Enforced 48dp touch targets, content descriptions, reduce-motion awareness, lazy keys, and consistent token styling across screens.

## Build Verification
- `.\gradlew.bat :app:assembleRelease` succeeded (`BUILD SUCCESSFUL` — R8 minify, resource shrink, lint vital passed).
- Output APK: `d:\mcusite\android\app\build\outputs\apk\release\app-release.apk`.
- Note: `:app:testReleaseUnitTest` task is not exposed by AGP 9.0.1 in this project configuration (no debug tasks were run per user constraint).
- Runtime emulator/device verification was skipped because no `adb` device/emulator is attached.

## Follow-up Suggestions
- On-device visual QA at 130% font scale and landscape double-page reader mode.
- Existing `com.mcusite.roadmap` installs run side-by-side with `com.yashaswahuh.panel`; migrate progress via Settings > Data & Sync JSON export/import.

## Post-Redesign Additions (v0.3.0+)
- **Reader Page Bookmarks**: Per-comic `bookmarkedPages` persisted in `ProgressStore`; toggle in reader top bar, filter & badge in Jump-to-Page sheet.
- **Smart Next Comic**: `findNextLibraryComic` picks the next unread issue/volume in the same series on comic completion, falling back to first unread.
- **Reading Streak**: `computeReadingStreak` + `reading_activity_dates_v1` tracks daily guide/reader activity and shows a compact streak pill on Home.
- **Releases & Library Polish**: Added "Today" month jump pill in Releases, folder rescan action in Library `+` sheet, and confirmation dialog before deleting custom reading lists.
- **Deprecation Cleanup**: Migrated `Icons.Filled.OpenInNew`, `Icons.Filled.Sort`, and `rememberSwipeToDismissBoxState` (`snapTo(Settled)`) with zero Kotlin compiler warnings.

---

## Web & Desktop Audit & Architecture Plan

### Baseline Web Audit
- **Existing Assets**: `index.html`, `styles.css`, `app.js`, `reader.js`, `data/catalog.js` (generated from `scripts/catalog-seed.json` via `scripts/build-catalog.mjs`), and `favicon.png` (192×192 PNG).
- **Existing Gaps**:
  - No `package.json`, build pipeline, PWA manifest (`manifest.webmanifest`), or service worker (`sw.js`).
  - `app.js` and `styles.css` predate the Android v0.3.0 `DesignTokens.kt` / `Color.kt` / `Type.kt` unification (`#131315` / `#ff3b3b` instead of `#0E0E11` / `#17171C` / `#222229` / `#E53935`, missing unified `Panel*` components).
  - `app.js` contains hardcoded `BUILT_IN_SOURCES` (`getcomics`, `comics_codes`), violating the strict no-hardcoded-sources policy.
  - `reader.js` parses ZIP/CBZ synchronously on the main thread, lacks `ComicInfo.xml` parsing, lacks magic-byte file validation, and lacks a desktop/FSA library indexer.

### Web Stack
- **Architecture**: Zero-framework vanilla HTML5, CSS custom properties, and ES modules (`core/*.js`) paired with a lightweight Node build script (`scripts/build-web.mjs`) that bundles `index.html`, `styles.css`, `app.js`, `reader.js`, `favicon.png`, `data/catalog.js`, `core/`, `manifest.webmanifest`, `sw.js`, and optional desktop/web scripts into `dist/`.
- **PWA Support**: `manifest.webmanifest` (`display: standalone`, `#0E0E11` theme/background) + `sw.js` offline shell caching for same-origin static assets.

### Desktop Decision: Tauri 2 (Why Not Electron)
- **Chosen Runtime**: **Tauri 2** (`src-tauri/`, Rust backend + OS WebView2 on Windows), configured with `frontendDist: "../dist"` to reuse the exact `dist/` bundle produced by `scripts/build-web.mjs`.
- **Why Not Electron**:
  - Electron ships a full Chromium + Node runtime per app (~150–250 MB installer, high idle RAM); Tauri 2 uses system WebView2 (~8–15 MB installer, much lower memory footprint for long reading sessions and large multi-GB local comic libraries).
  - Rust provides native-speed parallel folder scanning, `zip`/`unrar` archive extraction, SQLite metadata indexing, native OS notifications, and direct HTTP downloads without shipping Chromium IPC workarounds.
  - Tauri 2 capability-based ACL (`capabilities/default.json`) strictly scopes filesystem, dialog, notification, and HTTP permissions.

### Shared `core/` Modules vs Platform-Specific Layers
- **Shared `core/` (Browser ES Modules + `window.PanelCore` + Node `node:test`)**:
  - `core/tokens.css` & `core/tokens.js`: Exact parity with Android `DesignTokens.kt`, `Color.kt`, and `Type.kt` (Dark `#0E0E11`/`#17171C`/`#222229`/`#E53935`, AMOLED `#000000`, Light `#F6F6F8`/`#FFFFFF`/`#ECEBEF`/`#C62828`, Plus Jakarta Sans 22/16/14/12px weights 400/600, JetBrains Mono 11px, 4/8/12/16/24/32px spacing, 8/12/20/9999px radii, 160/220ms motion, publisher badge colors).
  - `core/file-validation.js`: Strict `.cbz`/`.cbr`/`.zip`/`.pdf` extension allowlist, magic-byte inspection (`PK`, `Rar!`, `%PDF-`), and filename sanitization.
  - `core/archive.js`: ZIP/CBZ EOCD & Central Directory parser, `ComicInfo.xml` metadata parser, natural comic page sorting, and image MIME detection.
  - `core/metadata.js`: Filename cleanup (`cleanComicFileName`), lookup query builder (`buildComicLookupQuery`), structured filename parsing, and catalog matching.
  - `core/progress.js`: Storage abstraction preserving all existing `localStorage` keys (`marvel_roadmap_read_v1`, `marvel_roadmap_bookmarks_v1`, `panel_reader_history_v1`, `panel_custom_lists_v1`, etc.).
  - `core/sync.js`: Versioned JSON backup/sync (`version: 2`, backwards-compatible with v1 arrays and objects).
  - `core/ui-components.js`: Reusable XSS-safe renderers (`PanelCoverCard`, `PanelSectionHeader`, `PanelChip`, `PanelButton`, `PanelEmptyState`, `PanelErrorState`, `PanelSkeleton`, `PanelSidePanel`, `PanelToast`).
- **Web Platform Layer**:
  - `core/worker/archive-worker.js` for non-blocking CBZ/ZIP extraction & page caching.
  - IndexedDB + File System Access API (`showDirectoryPicker`) for persisted local folders and offline cover/page cache.
- **Desktop Platform Layer (`src-tauri/`)**:
  - Rust SQLite library/progress index, native file dialogs & folder watcher, `notify` / `tauri-plugin-notification` download alerts, `reqwest` streaming comic downloader with strict extension & magic-byte validation, and native `.cbz`/`.cbr` page extraction commands.

### Dependency Policy
- **Web**: Zero heavy frontend frameworks or bundlers (no React, Vite, Webpack, Tailwind, or runtime npm dependencies). `@tauri-apps/cli` (`^2.x`) is the sole `devDependency` in `package.json`.
- **Rust (`src-tauri/Cargo.toml`)**: Only justified, minimal crates — `tauri`, `tauri-plugin-dialog`, `tauri-plugin-fs`, `tauri-plugin-notification`, `serde`/`serde_json`, `tokio`, `reqwest` (streaming downloads), `rusqlite` (fast local library index), and `zip` (native CBZ/ZIP extraction).

### Hard Constraints
1. **No Hardcoded Download Sources**: `BUILT_IN_SOURCES` (`getcomics`, `comics_codes`) MUST be removed completely. Users manage only their own explicitly added custom sources (and optional read-only encyclopedia/wiki DB links).
2. **Strict File Allowlist**: Only `.cbz`, `.cbr`, `.zip`, and `.pdf` are accepted across imports, folder scans, and downloads; `.exe`, `.apk`, `.sh`, `.html`, scripts, and mismatched magic-byte files are rejected.
3. **Backwards-Compatible Storage & Sync v2**: All existing `localStorage` keys remain intact; sync export emits `version: 2` while retaining top-level v1 keys (`readIds`, `bookmarks`, `customSources`, `customLists`) and importing v1 arrays, v1 objects, and v2 objects seamlessly.

### Web & Desktop Changelog
- **Stage 1 (Shared Design Tokens, Core Modules & Standardized UI Components)**:
  - Added `package.json` (`build:web`, `test`, `tauri` scripts; `@tauri-apps/cli` devDependency), `scripts/build-web.mjs` (`dist/` bundler), `manifest.webmanifest`, and `sw.js`.
  - Added `core/tokens.css` and `core/tokens.js` matching Android `DesignTokens.kt`, `Color.kt`, and `Type.kt`.
  - Added shared browser ESM / `window.PanelCore` / Node modules: `core/file-validation.js`, `core/archive.js`, `core/metadata.js`, `core/progress.js`, `core/sync.js`, `core/ui-components.js`, and `core/index.js`.
  - Added `tests/core.test.mjs` (`node:test`) covering tokens, strict allowlist/magic-byte validation, ZIP/CBZ & `ComicInfo.xml` parsing, filename-to-catalog matching, progress store & streak tracking, v1/v2 sync round-trips, and UI component rendering (7/7 passing).
- **Stage 2 (Responsive Web UI Redesign Matching Android Panel)**:
  - Updated `index.html`, `styles.css`, and `app.js` to load `core/tokens.css` and `core/index.js` ES modules, mapping theme variables to `--panel-*` tokens and exposing `window.PanelCore`.
  - Implemented responsive shell (`<600px` opaque bottom nav + slim top bar without theme toggle; `600–1024px` left nav rail + 3–5 column grids; `>1024px` persistent left sidebar, `1400px` max-width, 6–8 column grids, `440px` right slide-over detail panels).
  - Redesigned Home, Releases, Search, Guide, Library, and Settings screens to match Android Panel, added Settings > Library & Storage, removed `BUILT_IN_SOURCES` completely (`[]`), added empty state + source help dialog, and wired v2 sync & keyboard shortcuts.
- **Stage 3 (Web Worker Reader, IndexedDB Persistence & PWA)**:
  - Added `core/worker/archive-worker.js` for non-blocking EOCD/Central Directory + `deflate-raw` CBZ/ZIP extraction, `ComicInfo.xml` parsing, natural page sort, and Transferable `ArrayBuffer` output.
  - Upgraded `reader.js` with strict `.cbz`/`.cbr`/`.zip`/`.pdf` allowlist & magic-byte validation (`PanelCore.validateComicFile`), `panel_idb_v1` IndexedDB persistence (progress, offline archive cache, thumbnails) synced with `panel_reader_history_v1`, File System Access API & `window.launchQueue` file handling, 3.5s auto-hiding HUD + `#reader-hud-toast`, RTL-aware 1/3 tap zones, `fit-height`, wheel/pinch zoom + drag-pan, 2–3 page preloading, `#reader-scrubber-preview`, `#reader-grid-overlay`, and full keyboard shortcuts (`M`, `G`, `0`, `Home`/`End`, `PageUp`/`PageDown`, `Esc`).
  - Updated `manifest.webmanifest` (`file_handlers` for `.cbz`/`.cbr`/`.zip`/`.pdf`), `sw.js` (`panel-shell-v2` including `core/worker/archive-worker.js`), `index.html`, `styles.css`, `app.js` (SW registration outside Tauri), and `tests/core.test.mjs` (8/8 passing).
- **Stage 4 (Tauri 2 Desktop Shell, Menus, File Associations & Single-Instance)**:
  - Added `src-tauri/` (`Cargo.toml`, `build.rs`, `tauri.conf.json`, `capabilities/default.json`, `src/main.rs`, `src/lib.rs`, `icons/*`) targeting Tauri 2 + WiX 3.14 `.msi` (`Panel_0.3.0_x64_en-US.msi`, `com.yashaswahuh.panel`, `frontendDist: "../dist"`).
  - Implemented `window_state.json` persistence (clamped `>=760x540`), `set_window_theme`, 15 native menu bar actions emitting `panel://menu-action`, `tauri-plugin-single-instance` (`panel://open-file`), `take_launch_files`, `read_comic_file_bytes` (strict `.cbz`/`.cbr`/`.zip`/`.pdf` allowlist + canonical regular-file check), and native dialog pickers (`pick_comic_files`, `pick_library_folder`).
  - Wired `Ctrl+K`/`Cmd+K` Command Palette (`#command-palette-modal`) and guarded Tauri desktop bridge in `index.html`, `styles.css`, and `app.js`.
  - Follow-up note: Tauri auto-updater (`tauri-plugin-updater`) scaffolding is deferred as a follow-up requiring release signing keys and update endpoint configuration.
- **Stage 5 (Desktop SQLite Library, Folder Tree, Virtualized Views & Metadata Editor)**:
  - Added Rust backend crates in `src-tauri/Cargo.toml`: `rusqlite` (`bundled`), `walkdir`, `zip`, `quick-xml`, `image` (`jpeg`/`png`/`webp`/`gif`), `notify`, `sha2`, and `hex` (no C++ `unrar` dependency).
  - Implemented `src-tauri/src/{db.rs,metadata.rs,covers.rs,library.rs,watcher.rs}` and 25 IPC commands + `panel-asset` custom URI protocol in `lib.rs` (`panel_library.db` SQLite schema, incremental mtime/size scanner with strict `.cbz`/`.cbr`/`.zip`/`.pdf` allowlist, debounced `notify` folder watcher, background `_sm.jpg`/`_md.jpg` cover extractor, `panel://scan-progress` & `panel://library-updated` events, `cargo test` 10/10 passing).
  - Added `desktop-library.js` (loaded only when `window.__TAURI_INTERNALS__` is present) and wired `index.html`, `styles.css`, and `app.js`: folder tree & virtual sections, virtualized Cover Grid (10,000+ scaling + cover-size slider), sortable 8-column Table View, Cover Flow carousel, Series Grouping with Next Unread Issue, Smart Filters, multi-select + context menu, SQLite-only single/bulk Metadata Editor, Reading Lists drag-and-drop reorder, and Duplicate Review dialog.
- **Stage 6 (Desktop Reader Tabs, Filters, Magnifier, Bookmarks & Rebindable Shortcuts)**:
  - Added `src-tauri/src/reader.rs`, `series_prefs` table & adjacent-issue/bookmark/progress helpers in `db.rs`, `/page/<session_id>/<page_index>` streaming on `panel-asset` in `covers.rs`, and 8 `reader_*` IPC commands in `lib.rs` with a 128 MB bounded LRU page cache (`cargo test` 14/14 passing).
  - Upgraded `reader.js`, `desktop-library.js`, `app.js`, `styles.css`, and `index.html` with `PanelReader.openDesktopComic`/`openDesktopPath`, multi-tab reading bar (`#reader-tabs-bar`), middle-click drag pan, 2.2x circular magnifier loupe (`Z`), image filters quick panel (`E`: brightness, contrast, SVG gamma, SVG sharpen, auto-crop white margins, invert, grayscale, reset), off-by-default page-turn animation, Info side panel (`I`) + Bookmarks (`B`), adjacent series navigation (`[`/`]`) + Completion Card, and `?` Shortcut Cheat Sheet + rebindable shortcuts in Settings (`panel_reader_shortcuts_v1`).
- **Stage 7 (Desktop Downloads Manager, Settings Expansion & System Tray)**:
  - Enabled `tray-icon` feature on `tauri` and added `reqwest` (`rustls-tls`, `stream`) + `futures-util` in `src-tauri/Cargo.toml`.
  - Implemented `src-tauri/src/downloads.rs` (strict `http://`/`https://` URLs, `Content-Disposition` + filename sanitization, `.cbz`/`.cbr`/`.zip`/`.pdf` allowlist, magic-byte validation aborting HTML/executables and removing `.part`, `.part` `Range` resume, `panel://download-progress`, auto-rescan + cover extraction when `add_to_library: true`, and 7 `downloads_*` IPC commands) plus `desktop_prefs.json` (`get_desktop_prefs`, `set_desktop_prefs`, `set_tray_enabled`) and `TrayIconBuilder` (`Continue Reading`, `Open Library`, `Quit`) in `lib.rs` (`cargo test` 17/17 passing).
  - Added `desktop-extras.js` (loaded only when `window.__TAURI_INTERNALS__` is present) and updated `index.html`, `styles.css`, and `app.js` with the Downloads slide-over panel + badge, direct-download source routing on Desktop, `panel://tray-action` listeners, Default Reader Preferences, Scan on Startup, and Desktop & System Tray settings.
- **Stage 8 (Versioned Cross-Platform JSON Sync v2 — Web, Desktop, Android)**:
  - Upgraded `core/sync.js`, `core/progress.js`, and `tests/core.test.mjs` for `version: 2` (`comicProgress`, `favorites`, `tags`, `settings`/`preferences`, `shortcuts`) with full backwards compatibility for v1 bare arrays, v1 objects, and partial v2 payloads (8/8 tests passing).
  - Added `sync_export_library_state` and `sync_import_library_state` (non-destructive SQLite merge + round-trip test, `cargo test` 18/18 passing) in `src-tauri/src/{db.rs,lib.rs}`.
  - Updated `index.html`, `app.js`, `desktop-library.js`, and `desktop-extras.js` with `.json` file Export/Import in Settings > Data & Sync and Desktop SQLite merge wiring.
  - Updated Android `CatalogModels.kt` (`ProgressStore.exportJson`/`importJson` v2 + v1 backwards compatibility) and `MainActivity.kt` (`:app:assembleRelease` `BUILD SUCCESSFUL`).
- **Stage 9 (Onboarding, Error Boundaries, Accessibility Polish, Smoke Tests & README)**:
  - Updated `#onboarding-modal` (`app.js`, `index.html`, `styles.css`) to 3 skippable steps (Choose Theme, Pick a Comics Folder, Import Progress Backup) and added rate-limited global `error`/`unhandledrejection` toast boundaries, `115%`/`130%` font token scaling, and `:focus-visible`/`:focus-within` rings.
  - Fixed `extractFileExtension` in `core/file-validation.js` so `#` in local filenames (e.g. `Marvel Comics #1 (1939).cbz`) is not treated as a URL fragment, and cleaned `core/metadata.js`.
  - Added `tests/smoke.test.mjs` and `README.md`.
  - **Final Verification**:
    - `node scripts/build-web.mjs`: bundled 20 files (`3791.7 KB`) into `dist/` cleanly.
    - `node --test tests/*.test.mjs`: `12/12` passed (`core.test.mjs` + `smoke.test.mjs`, 0 failed, 0 skipped).
    - `cargo test --manifest-path src-tauri/Cargo.toml`: `18/18` passed with 0 warnings.
    - `npx tauri build`: succeeded cleanly, producing `src-tauri/target/release/panel.exe` (`17.58 MB`) and `src-tauri/target/release/bundle/msi/Panel_0.3.0_x64_en-US.msi` (`7.42 MB`).
    - Android `.\gradlew.bat :app:assembleRelease`: `BUILD SUCCESSFUL`.
  - **Known Limitations & Follow-Ups**:
    - `.cbr` (RAR) archives are indexed in the Desktop SQLite library with placeholder covers and validated strictly by magic bytes, while native `.cbr` page decoding is intentionally excluded to avoid proprietary/C++ `unrar` dependencies (users are prompted to convert `.cbr` to `.cbz`/`.zip`/`.pdf`).
    - Tauri auto-updater (`tauri-plugin-updater`) and code-signing certificates remain follow-up items for public distribution.
    - Optional cloud sync can be wired in a follow-up via a user-selected synced folder (Syncthing, Dropbox, OneDrive).

### Sync & Cloud Backup Follow-Up
- Cross-platform sync uses a local versioned JSON v2 export/import (`readIds`, `bookmarks`, `customSources`, `customLists`, `comicProgress`, `favorites`, `tags`, `settings`, `shortcuts`) with zero accounts or backend servers.
- Optional cloud sync can be achieved in a follow-up by pointing an automated JSON sync export/import target at a user-chosen synced folder (e.g. Syncthing, Dropbox, or OneDrive).
