# Releasing North

Releases are built and published by GitHub Actions (`.github/workflows/release.yml`).
Only a tag push can create a release, so no branch push or pull request can move a published
version.

## One-time setup: signing key

Without this, releases still build, but they are **signed with the shared debug key** and the
release notes say so. That is fine for test builds and cannot ship to Play, and it will not
update over a release-signed install. Create the key once and keep it (and its passwords)
somewhere safe — losing it means existing users cannot update.

```bash
keytool -genkeypair -v -keystore north-release.jks -alias north \
  -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 north-release.jks > north-release.jks.b64    # macOS: base64 -i north-release.jks
```

Add four repository secrets (Settings → Secrets and variables → Actions → New repository
secret):

| Secret | Value |
|---|---|
| `NORTH_KEYSTORE_BASE64` | contents of `north-release.jks.b64` |
| `NORTH_KEYSTORE_PASSWORD` | keystore password |
| `NORTH_KEY_ALIAS` | `north` |
| `NORTH_KEY_PASSWORD` | key password |

Then delete the `.jks` and `.b64` files from your machine, or keep them in a password
manager. Do **not** commit them.

## Publishing a version

```bash
git tag v0.2.0 && git push origin v0.2.0
```

- `versionName` = the tag without `v`; `versionCode` = MAJOR*10000 + MINOR*100 + PATCH.
- A tag with a suffix (`v0.2.0-beta1`) is published as a pre-release.
- The release gets `North-<version>.apk`, `SHA256SUMS.txt` and the generated store artwork
  (`play-icon-512.png`, `play-feature-1024x500.png`) from `tools/make-release-art.sh`.
- Release notes are generated from merged commits; the body states whether the APK is
  release-signed or the debug-signed fallback.

## Supported Android versions

`minSdk 29` / `targetSdk 37`: installs on Android 10 and up, and is built and tested against
the Android 17 SDK. Version-specific behaviour that matters is documented inline:

- **Insets** — every API level runs edge-to-edge (`enableEdgeToEdge()` + a single inset-aware
  shell in `MainActivity`), so nothing has to guess a status-bar height per OEM.
- **Predictive back** — `android:enableOnBackInvokedCallback` is on; Android 16+ runs the
  animation itself.
- **MediaStore** — from API 36 the `IS_PENDING` update must not carry `RELATIVE_PATH`
  (`PhotoCapture.publish`).
- **Foreground service types** — declared in the manifest for Media3's exporter
  (`FOREGROUND_SERVICE_MEDIA_PROCESSING`), required from Android 14.

## Local build

```bash
gradle :app:assembleDebug          # toolchain is provided by CI; a local SDK 37 + JDK 17 works too
gradle :app:assembleRelease -PversionName=0.1.0 -PversionCode=100
```
