# Changelog

Format: [Keep a Changelog](https://keepachangelog.com/) · SemVer. The version here
MUST match the git tag cut via `release_tag.py` (CI guards `version.py == tag`).

## [Unreleased]

## [0.3.0] - 2026-12-11
### Fixed
- **SSO login stays inside the app.** The identity provider's pages used to open in the external
  browser, so the session never reached the app. When the server's SSO start page redirects to the
  provider, navigation now stays in the WebView until a server page is reached again. On a WebView
  that cannot bind the native bridge to the server origin, SSO still opens externally.
- A server URL entered with a trailing slash or a path is reduced to its `https://host[:port]`
  origin before the bridge is built; hosts with blanks or other invalid characters are rejected.
- The app no longer crashes at start on a device without a usable WebView.

### Security
- Capacitor's `CapacitorCookies` / `CapacitorHttp` JavaScript interfaces, which every loaded page
  could call, are removed (the UI uses neither).

## [0.2.1] - 2026-06-29
### Changed
- Lyndrix brand icon instead of the default Capacitor icons.

## [0.2.0] - 2026-06-28
### Changed
- **Migrated from a Bubblewrap TWA to a Capacitor native shell.** The app now remote-loads the
  Lyndrix UI from a runtime-configurable server origin instead of being a fixed browser shell.
  Source of truth moves from `twa-manifest.json` to `capacitor.config.ts` + a committed `android/`
  project.
- CI/build now needs **JDK 21 + Node 20+** (Capacitor 7) and no longer needs network access to the
  internal host; the `release-apk` workflow can run on a GitHub-hosted runner and builds both
  flavors.
### Added
- **Runtime backend switching** via `BackendSwitcherPlugin` (persists the chosen origin and
  rebinds the bridge on `recreate()`), surfaced as a native-only **Settings → App** tab in
  `lyndrix-ui`. Switching the origin retargets UI + backend together (same-origin, no CORS/auth
  changes).
- **prod / dev Gradle product flavors** (`de.famfeser.lyndrix` / `…​.dev`) replacing the duplicated
  `dev/` TWA tree; each compiles in its own `DEFAULT_SERVER_URL`.
### Removed
- `twa-manifest.json`, the `dev/` TWA variant, and the Digital Asset Link requirement
  (`assetlinks.json` in `lyndrix-ui` is no longer needed).

## [0.1.0] - 2026-06-26
### Added
- Initial Bubblewrap **TWA** wrapping the hosted Lyndrix PWA
  (`https://lyndrix.int.fam-feser.de`) into an Android APK.
- `twa-manifest.json` (packageId `de.famfeser.lyndrix`, standalone, brand colors).
- `build.sh` for local/network-connected builds; tag-driven GitHub Actions
  release workflow (self-hosted runner) that signs + attaches the APK to the Release.
- `version.py` + `release_tag.py` for consistent, deliberate version cuts.
