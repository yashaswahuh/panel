# Panel v0.3.0 — UI/UX Redesign Notes

## Architecture Audit (Baseline)
- **App**: `com.mcusite.roadmap` ("Panel" v0.3.0), Jetpack Compose + Material 3 + Coil 2.7 + Palette 1.0, Kotlin 2.3.20, AGP 9.0.1, minSdk 26 / targetSdk 36.
- **Entry & State**: `MainActivity.kt` hosts `Earth616App` managing navigation (`Home`, `Releases`, `Lookup`/Search, `Roadmap`/Guide, `Reader`/Library, plus `Settings` overlay via avatar), `ProgressStore` persistence, folder scanning, metadata enrichment, and sheets.
- **Data Layer**: `CatalogModels.kt` (models + `ProgressStore` SharedPreferences + JSON backup/restore), `PublisherCatalog.kt` (`CatalogRegistry`), `MarvelApi.kt` (network lookups & monthly releases — untouched beyond UI wiring).
- **Reader Engine**: `ComicReader.kt` (`SeekableZipReader`, `ComicDocument` with `LruCache`, PDF/CBZ/ZIP support, `ComicReaderScreen`).
- **UI Screens & Shared Components**:
  - `ui/theme/Color.kt`, `ui/theme/Type.kt`, `ui/theme/Theme.kt`
  - `ui/ExpressiveComponents.kt`
  - `ui/DetailSheets.kt`
  - `ui/HomeScreen.kt`
  - `ui/ReleasesAndLookupScreens.kt`
  - `ui/RoadmapScreen.kt`
  - `ui/LibraryScreen.kt`
  - `ui/SettingsScreen.kt`
  - `ui/OnboardingScreen.kt`
  - `ui/ProfileAvatars.kt`
- **Tests**: `app/src/test/kotlin/com/mcusite/roadmap/CatalogSearchTest.kt`.

## Redesign Goals & Assumptions
- **Theme**: Near-black dark theme (`#0E0E11`), 2 surface levels (`#17171C` surface, `#222229` surfaceRaised), single crimson accent (`#E53935` / `#FF4545` dark) reserved strictly for primary actions & active states. Publisher colors (`Marvel`, `DC`, `Dark Horse`, `Image`, etc.) used only as small dots/badges.
- **Typography**: Single sans family (Plus Jakarta Sans) with 4 core sizes (Title `22.sp`, Section Header `16.sp`, Body `14.sp`, Caption `12.sp`) and 2 weights (`Normal`, `SemiBold`). Monospace (`JetBrains Mono`) only for tiny metadata (`11.sp` page counts, issue numbers, dates, counters).
- **Spacing & Shape**: `4/8/12/16/24/32.dp` scale, `16.dp` screen padding, `24.dp` between sections. Radius: `12.dp` cards, `20.dp` sheets, `CircleShape` chips/pills. Elevation via surface tone differences (no shadows).
- **Motion**: `150–250ms` ease-out transitions, respecting system reduce-motion setting (`ANIMATOR_DURATION_SCALE == 0f`).
- **No new third-party dependencies**: Built strictly with existing Compose BOM, Material 3, Icons Extended, Coil, Palette, Coroutines, and Android platform APIs.
- **Build & Delivery**: Release APK only (`:app:assembleRelease`, `:app:testReleaseUnitTest`). Branch `ui-redesign` left unmerged and not pushed.
- **Data Safety**: All existing `ProgressStore` keys preserved verbatim; new keys optional with safe defaults.

## Changelog
- **Baseline**: Audited v0.3.0 architecture and created `ui-redesign` branch.
