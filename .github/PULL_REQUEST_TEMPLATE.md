## Summary

<!-- Briefly describe what this PR changes and why. -->

## Type of Change

- [ ] Bug fix
- [ ] New feature
- [ ] Refactor / cleanup
- [ ] Documentation / CI

## Checklist

- [ ] Ran unit tests (`gradle testDebugUnitTest` for Android changes) and/or built the Jellyfin plugin (`dotnet publish`)
- [ ] Updated `SettingsSchema.kt` if any persistent `AppConfig` field was added, renamed, or removed
- [ ] Kept Poweramp track metadata (`documentId`, `title`, `lastModified`, `size`, `url`) invariant across cache state transitions
- [ ] Confirmed no keystores, passwords, or access tokens are included
