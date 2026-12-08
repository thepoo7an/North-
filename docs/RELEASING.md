# Releasing North

Releases are built and signed by GitHub Actions (`.github/workflows/release.yml`).

## One-time setup: signing key
Create the key once on your own machine and keep it (and its passwords) somewhere safe. Losing it means users can't update.

```bash
keytool -genkeypair -v -keystore north-release.jks -alias north \
  -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 north-release.jks > north-release.jks.b64   # macOS: base64 -i north-release.jks
```

Add four repository secrets (Settings → Secrets and variables → Actions → New repository secret):

| Secret | Value |
|---|---|
| `NORTH_KEYSTORE_BASE64` | contents of `north-release.jks.b64` |
| `NORTH_KEYSTORE_PASSWORD` | keystore password |
| `NORTH_KEY_ALIAS` | `north` |
| `NORTH_KEY_PASSWORD` | key password |

## Publishing a version
Push a tag `vMAJOR.MINOR.PATCH` on `main`:

```bash
git tag v0.2.0 && git push origin v0.2.0
```

- `versionName` = the tag without `v`; `versionCode` = MAJOR*10000 + MINOR*100 + PATCH.
- A tag with a suffix (`v0.2.0-beta1`) is published as a pre-release.
- The release gets `North-<version>.apk`, `SHA256SUMS.txt` and auto-generated notes from merged commits/PRs.
