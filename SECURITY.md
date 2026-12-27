# Security Policy

## Supported Versions

Security fixes are applied to the latest releases on `main`:

| Component | Supported Version |
| --- | --- |
| Powerfin Android App | Latest `app-v1.2.x` release |
| Powerfin Bridge (Jellyfin Plugin) | Latest `plugin-v1.2.x` release (Jellyfin 12.x) |

## Security Design Notes

- **Credential Storage:** Jellyfin passwords, access tokens, forward proxy credentials, and reverse proxy secrets are encrypted at rest on Android using Android Keystore (`AES-256-GCM`).
- **Settings Export:** JSON backup exports omit passwords, tokens, and proxy secrets unless the user explicitly opts in to including credentials.
- **Local Audio Bridge:** The internal HTTP range bridge binds strictly to loopback (`127.0.0.1`) and requires a per-device random authentication token on every request.
- **No Telemetry or Third-Party Tracking:** Powerfin communicates only with your configured Jellyfin server (and optionally GitHub Releases when you manually check for app updates).

## Reporting a Vulnerability

Please **do not** open a public GitHub issue for security vulnerabilities.

Instead, report vulnerabilities privately via [GitHub Security Advisories](https://github.com/Whatevser/powerfin/security/advisories/new) with:

- A clear description of the issue and potential impact
- Steps to reproduce or a proof of concept
- Affected component (Android app or Jellyfin plugin) and version

You will receive an acknowledgment as soon as possible, and we will coordinate a fix and disclosure once verified.
