# Contributing to Powerfin

Thank you for your interest in improving **Powerfin**! Whether you are fixing a bug, improving Poweramp compatibility, enhancing the Jellyfin plugin, or refining documentation, contributions are very welcome.

## Project Layout

```text
powerfin/
├── android-app/          # Android 12+ Kotlin / Jetpack Compose app & Poweramp Track Provider
├── jellyfin-plugin/      # Optional Jellyfin 12.x server companion plugin (.NET 10 / C#)
├── manifest.json         # Jellyfin plugin repository manifest (auto-updated by CI)
└── .github/workflows/    # Independent Android & Jellyfin plugin CI/release pipelines
```

## Building & Testing Locally

### Android App (`android-app/`)
Requires **JDK 17**, **Android SDK (API 35)**, and **Gradle 8.11.1+**:

```bash
cd android-app
gradle testDebugUnitTest assembleRelease
```

### Jellyfin 12.x Plugin (`jellyfin-plugin/`)
Requires **.NET 10 SDK**:

```bash
cd jellyfin-plugin
dotnet restore Jellyfin.Plugin.Powerfin.csproj
dotnet publish Jellyfin.Plugin.Powerfin.csproj --configuration Release --output ./publish
```

## Critical Invariants (Please Read Before Submitting a PR)

1. **Settings Schema Single Source of Truth (`SettingsSchema.kt`)**
   - Every persistent property on `AppConfig` **must** be registered in `SettingsSchema.entries` with an explicit `BackupPolicy` (`INCLUDE`, `INCLUDE_CREDENTIAL`, or `EXCLUDE_RUNTIME`).
   - `SettingsSchemaTest` runs on every Android CI build and fails the build if any field on `AppConfig` is unregistered or breaks JSON export/import round-tripping.
2. **Immutable Poweramp Track Identity**
   - Never mutate `COLUMN_DOCUMENT_ID`, `TITLE`, `COLUMN_LAST_MODIFIED`, `COLUMN_SIZE`, or `COLUMN_URL` when a track transitions between uncached, cached, and evicted. Keeping these invariant preserves Poweramp's Recently Played, Recently Added, play counts, ratings, and user playlists.
3. **Never Commit Secrets or Signing Keys**
   - Do not commit `.keystore`, `.jks`, `.p12`, server tokens, or credentials. Release APK signing is handled strictly via GitHub Actions Secrets.
4. **Decoupled Releases**
   - `build-android.yml` publishes Android-only `app-v*` releases (`Powerfin Android v*`).
   - `build-jellyfin-plugin.yml` publishes plugin-only `plugin-v*` releases (`Powerfin Jellyfin Plugin v*`) and updates `manifest.json`.
   - Keep Android and plugin release pipelines separated so Obtainium and in-app update checks never alert users on server-only updates.

## Pull Request Process

1. Fork the repository and create a topic branch from `main`.
2. Keep changes focused and add/update unit tests under `android-app/app/src/test/` when changing behavior.
3. Ensure all relevant CI checks pass (`testDebugUnitTest`, release build, or `.NET 10` plugin build).
4. Open a Pull Request describing what changed, why, and how it was tested.
