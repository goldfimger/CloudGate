# CloudGate

**CloudGate** is an unofficial, lightweight, dedicated Android browser shell for [iCloud.com](https://www.icloud.com/) built with Kotlin, Android Views, Android System WebView, and Jetpack WebKit.

> **Unofficial Third-Party Disclaimer:** CloudGate is an independent project and is **not** affiliated with, endorsed by, or sponsored by Apple Inc. It loads Apple's original website directly inside Android System WebView with no proxy servers, backends, scrapers, or modified iCloud functionality.

---

## Key Features

- **Fullscreen Bottom-Only Browser Shell (Android Views + ViewBinding)** — Clean top edge with no top toolbar and status bar hidden (swipe down to peek), hairline progress indicator flush above the bottom dock, minimal plain-text URL line, and all actions (Back, Forward, Reload/Stop, Tabs, Downloads, Home, Settings, Share, Desktop toggle) lined up horizontally at the bottom.
- **Memory-Smart Multi-Tab (Up to 8 Tabs)** — Keeps strictly **one** live Chromium WebView instance in memory; inactive tabs hibernate to saved state `Bundle`s so RAM stays low on 3 GB devices while preserving shared iCloud login sessions across tabs.
- **Persistent Web Sessions** — Preserves cookies (`CookieManager.flush()`), local storage, and IndexedDB across restarts without clearing login state during memory pressure.
- **Native File Uploads** — Uses `WebChromeClient.onShowFileChooser` with Android Activity Result APIs (single and multiple file selection, zero broad storage permissions).
- **Native Downloads (`DownloadManager`)** — Supports authenticated HTTPS downloads from iCloud Drive/Mail/Photos with filename sanitization, MIME resolution, system notifications, completion handling, and a dedicated Downloads bottom sheet (save to `Downloads/CloudGate` or `Downloads`).
- **Safe Single-WebView Popup Handling** — Intercepts `window.open` / `target="_blank"` with a disposable helper WebView (JavaScript disabled, auto-destroyed) so extra Chromium renderers never linger in RAM.
- **Fullscreen Media Support** — Handles `onShowCustomView` / `onHideCustomView` with immersive sticky system bars and sensor orientation during playback.
- **Dynamic Mobile / Desktop Mode** — Mobile Mode uses the unmodified native System WebView UA (keeping Client Hints accurate). Desktop Mode derives a Linux Chrome desktop UA using the device's **actual runtime Chromium version** — never hardcoding an obsolete version or spoofing an Apple device.
- **Settings & Diagnostics** — Desktop mode, Light/Dark/System theme, download folder toggle, clear cache (preserving session), clear cookies/session (with confirmation), WebView provider/version, host process & device RAM diagnostics, and WebKit capability reporting.
- **Renderer Recovery** — Handles `onRenderProcessGone` by removing, destroying, and recreating the WebView cleanly (deferring recovery while backgrounded and guarding against crash loops).

---

## Security Architecture

- **HTTPS Only**: Enforced at both the OS level (`network_security_config.xml`, `usesCleartextTraffic="false"`) and in `CloudGateWebViewClient` / `DownloadController`.
- **Fail-Closed SSL**: `onReceivedSslError` **always** calls `handler.cancel()` and shows a recoverable error screen.
- **Safe Browsing**: Enabled via manifest metadata, `WebSettingsCompat.setSafeBrowsingEnabled(true)`, `WebViewCompat.startSafeBrowsing`, and `onSafeBrowsingHit` (`backToSafety`).
- **Strict Hostname Allowlist (`AppleHostPolicy`)**: Allows HTTPS navigation only on Apple/iCloud domains (`icloud.com`, `icloud.com.cn`, `apple.com`, `apple.com.cn`, `apple-cloudkit.com`, `icloud-content.com`, `cdn-apple.com`, `mzstatic.com`, `aaplimg.com` and dot-separated subdomains). Rejects authority spoofing (`icloud.com@evil.com`), backslashes, and non-HTTPS schemes. External HTTPS links prompt before opening in the device's default browser.
- **No JS Bridge / No Credential Access**: `addJavascriptInterface` is never called. File URL access and mixed content are disabled. Query strings/tokens are stripped from displayed error/dialog previews and never logged.
- **Backup Exclusion**: `android:allowBackup="false"` plus explicit exclusions in `backup_rules.xml` and `data_extraction_rules.xml`.

---

## Target & Memory Optimization

Designed for **Android 15 AOSP, Samsung SM-A217F (Exynos 850, 3 GB RAM)**:
- Uses Android Views + ViewBinding (no Compose runtime, no Room, no Firebase, no Retrofit/OkHttp/Moshi).
- Uses the installed **Android System WebView** provider instead of bundling Chromium.
- Reuses a **single** primary WebView instance across the activity lifecycle; handles orientation/keyboard/screenSize changes via `configChanges` to avoid costly reloads and lost drafts.
- Hardware acceleration enabled; zero background services or unnecessary animations.
- `onTrimMemory()` flushes cookies without aggressively wiping cache/sessions.
- Avoids swipe-to-refresh inside the WebView container so scrolling inside iCloud Photos, Drive, Mail, and Notes does not trigger accidental reloads.

---

## Known Limitations & Honest Compatibility Notes

Features restricted by Apple or Android that **cannot** be guaranteed in an unofficial third-party WebView browser:

1. **Passkeys / WebAuthn (`WEB_AUTHENTICATION`)**: Android WebView's Credential Manager integration (`WEB_AUTHENTICATION_SUPPORT_FOR_APP`) requires Digital Asset Links (`/.well-known/assetlinks.json`) hosted on `apple.com` / `icloud.com`. Because CloudGate is an unofficial third-party app and does not own Apple's domains, WebAuthn app integration is unavailable. Use standard Apple Account password + 2FA verification instead.
2. **`blob:` / `data:` Downloads**: Android's `DownloadManager` only supports `http`/`https` URLs. Capturing in-memory `blob:` downloads from WebView requires injecting a JavaScript bridge (`addJavascriptInterface`), which CloudGate intentionally prohibits for account security. Standard HTTPS downloads from iCloud Drive/Mail work directly; `blob:` links show an honest notice.
3. **`window.opener` Popups**: Routing popups back into the single primary WebView conserves RAM on 3 GB devices, but any flow relying on `window.opener.postMessage` between two simultaneous windows cannot communicate across the same window. Standard Apple embedded iframe / redirect sign-in flows work without extra windows.
4. **Web Push Notifications & Background Sync**: Android System WebView does not deliver background Web Push notifications when the app is stopped.
5. **In-App Memory Diagnostics**: `Debug.getMemoryInfo` and `ActivityManager.getMemoryInfo` report the **host app process** and system memory only. Chromium runs web pages in an isolated sandboxed renderer process. To measure renderer RAM accurately via ADB, run:
   ```bash
   adb shell dumpsys activity processes <package_name> | grep "Isolated.*SandboxedProcessService"
   adb shell dumpsys meminfo <renderer_pid>
   ```
6. **Hardware/Site Testing Required**: Because this build environment has no live emulator or Apple test account, end-to-end verification of live iCloud login, 2FA, Photos, Drive, Mail, Notes, file upload/download, fullscreen playback, desktop mode rendering, and renderer kill recovery must be performed on a physical device (e.g., SM-A217F running Android 15 AOSP).

---

## Project Structure

```
app/src/main/java/com/example/
├── CloudGateApp.kt                     # Applies persisted Day/Night mode
├── MainActivity.kt                     # Single-activity shell & WebView lifecycle
├── browser/
│   ├── AppleHostPolicy.kt              # Pure Kotlin HTTPS & hostname allowlist
│   ├── BrowserPreferences.kt           # Non-sensitive SharedPreferences wrapper
│   ├── BrowserUiState.kt               # Immutable UI state & error enums
│   ├── BrowserViewModel.kt             # StateFlow holder (no Context/WebView refs)
│   ├── CloudGateWebChromeClient.kt     # Progress, uploads, fullscreen, safe popups
│   ├── CloudGateWebViewClient.kt       # Allowlist, SSL cancel, Safe Browsing, recovery
│   ├── UserAgentProvider.kt            # Dynamic Mobile / Linux Chrome Desktop UA
│   └── WebViewConfigurator.kt          # Hardened WebSettings & CookieManager setup
├── downloads/
│   ├── DownloadController.kt           # DownloadManager integration & notifications
│   ├── DownloadHistoryStore.kt         # Lightweight JSON SharedPreferences store
│   ├── DownloadRecord.kt               # Download metadata model
│   ├── DownloadsAdapter.kt             # DiffUtil RecyclerView adapter
│   └── DownloadsBottomSheet.kt         # Dedicated Downloads UI
├── diagnostics/
│   └── DiagnosticsProvider.kt          # WebView provider/version & RAM stats
└── ui/
    ├── InsetsHelper.kt                 # Edge-to-edge WindowInsets & immersive mode
    └── SettingsBottomSheet.kt          # Settings, privacy actions & diagnostics UI
```

---

## Building & Testing

### Prerequisites
- Android Studio with **JDK 21** (required for Robolectric API 36 unit tests)
- Android SDK matching `compileSdk` in `app/build.gradle.kts` (`minSdk = 26`)

### Run Unit Tests
```bash
./gradlew :app:testDebugUnitTest
```

### Build APKs
```bash
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

### GitHub Actions CI
The workflow in `.github/workflows/build.yml` runs unit tests and builds both debug and release APKs using Android API `37.0` (`platforms;android-37.0`, `build-tools;37.0.0`). For production-signed release APKs in CI, add repository secrets `KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD` (alias `upload`); otherwise CI signs a verification-only artifact (`cloudgate-release-ci-apk`) with an ephemeral runner keystore.

### Manual Device QA Checklist (iCloud.com)
- [ ] Sign in with Apple Account + 2FA; force-stop & reopen app to confirm session persists.
- [ ] Open Photos, Drive, Mail, and Notes in **Mobile Mode** and verify layout/scrolling.
- [ ] Upload a photo and a document via `<input type="file">` (single and multiple).
- [ ] Download an HTTPS file from iCloud Drive/Mail; verify notification, `Downloads/CloudGate` location, and opening via Downloads sheet.
- [ ] Test Back/Forward hardware/gesture navigation through WebView history and exit.
- [ ] Test fullscreen video playback and orientation rotation without losing page state.
- [ ] Toggle **Desktop Mode** and verify UA matches the device's real Chromium version and pages load cleanly.
- [ ] Test Clear Cache (remains signed in) and Clear Cookies/Session (prompts confirmation & signs out).
- [ ] Verify renderer recovery using `adb shell am kill` on the isolated WebView sandboxed process (or `chrome://crash`).
