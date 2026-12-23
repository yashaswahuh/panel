<p align="center">
  <img src="src-tauri/icons/128x128.png" alt="Panel icon" width="96" height="96" />
</p>

<h1 align="center">Panel</h1>

<p align="center">
  Open-source comic book reader, reading guide tracker, and library manager for Android, Web, and Windows.
</p>

<p align="center">
  <a href="https://github.com/yashaswahuh/panel/releases/latest">
    <img src="https://img.shields.io/badge/Android-v1.0.0-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Download Android (v1.0.0)" />
  </a>
  <a href="https://yashaswahuh.github.io/panel/">
    <img src="https://img.shields.io/badge/Web_App-Open_PWA-4285F4?style=for-the-badge&logo=googlechrome&logoColor=white" alt="Open Web App" />
  </a>
  <a href="https://github.com/yashaswahuh/panel/releases/tag/v0.3.2-beta.1">
    <img src="https://img.shields.io/badge/Windows-v0.3.2--beta.1-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows Desktop (v0.3.2-beta.1)" />
  </a>
</p>

<p align="center">
  <a href="https://rookieenough.github.io/Orion-Data/app/?id=panel">
    <img src="https://raw.githubusercontent.com/RookieEnough/Orion-Store/main/assets/orion-badge.png" alt="Get it on Orion Store" height="44" />
  </a>
  &nbsp;
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://app/%7B%22id%22%3A%22com.yashaswahuh.panel%22%2C%22url%22%3A%22https%3A%2F%2Fgithub.com%2Fyashaswahuh%2Fpanel%22%2C%22author%22%3A%22yashaswahuh%22%2C%22name%22%3A%22Panel%22%7D">
    <img src="assets/badge_obtainium.png" alt="Get it on Obtainium" height="44" />
  </a>
</p>

---

## Screenshots

<p align="center">
  <img src="screenshots/android-home.png" alt="Panel Home screen" width="18%" />
  <img src="screenshots/android-reader.png" alt="Panel Comic Reader" width="18%" />
  <img src="screenshots/android-releases.png" alt="Panel Monthly Releases" width="18%" />
  <img src="screenshots/android-guides.png" alt="Panel Reading Guides" width="18%" />
  <img src="screenshots/android-library.png" alt="Panel Local Library" width="18%" />
</p>

## What Panel does

- **Reading guides & roadmaps**: Follow curated reading orders across Marvel, DC, Image, Dark Horse, and IDW, track what you have read, bookmark issues, and filter by era or essential stops.
- **Monthly releases & lookup**: Check new comic releases by month and search live comic databases (Marvel Database, DC Database, League of Comic Geeks, Grand Comics Database, Wikipedia).
- **Offline comic reader**: Read `.cbz`, `.cbr`, `.zip`, and `.pdf` files with Single, Double Spread, Manga (RTL), and Vertical Webtoon layouts, Fit Screen/Width/Height/Original scaling, bookmarks, page grid, and image filters.
- **Local library**:
  - **Android**: Jetpack Compose app with folder scanning, built-in comic downloader, offline avatars, and Material 3 theming.
  - **Web (PWA)**: Works offline in the browser, reads local folders lazily without uploading files, and parses archives in a Web Worker.
  - **Windows Desktop (Preview)**: Tauri 2 + Rust app with a SQLite library (`panel_library.db`), folder watcher, background cover extraction, multi-tab reader, magnifier loupe, custom shortcuts, and a built-in download manager.
- **Sync between devices**: Export and import your reading progress, bookmarks, custom lists, and preferences as a single JSON file across Android, Web, and Desktop.

## Branches

- `main`: Full repository (Android, Web, Desktop, and shared core)
- `web`: Web app / PWA deployment branch
- `desktop`: Windows desktop preview branch

## Building locally

### Web & tests

```powershell
npm install
npm run build:web
npm test
```

### Android (production APK)

Requires JDK 17 and `android/keystore.properties` pointing to your release keystore.

```powershell
cd android
.\gradlew.bat assembleRelease
```

### Windows Desktop (Tauri 2)

Requires Rust, Visual Studio Build Tools, WebView2, and WiX Toolset (for `.msi`).

```powershell
npx tauri dev
cargo test --manifest-path src-tauri/Cargo.toml --lib
npx tauri build --bundles msi,nsis
```
