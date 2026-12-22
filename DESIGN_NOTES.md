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
