# Signing Frequency

The old app's signing key was committed to its repository, so it can't be trusted and is not
used. Frequency has a new key, and **the key never goes into git** (`.gitignore` blocks
`*.jks`, `*.keystore` and `keystore.properties`).

Android only installs an update signed with the same key as the installed app. Losing the key
means people would have to uninstall and reinstall, so keep two copies of it somewhere safe
(for example a password manager and an offline drive).

## 1. Create the key (once, on your own computer)

```sh
keytool -genkeypair -v \
  -keystore frequency-release.jks \
  -alias frequency \
  -keyalg RSA -keysize 4096 -validity 10000
```

Pick a strong password and store it with the key. With a PKCS12 keystore (keytool's default)
the key shares the keystore's password.

## 2. Build signed releases locally (optional)

Put the key outside the repository and create `keystore.properties` in the repository root
(it is git-ignored):

```properties
storeFile=/absolute/path/to/frequency-release.jks
storePassword=...
keyAlias=frequency
keyPassword=...
```

Then `./gradlew assembleRelease`. Without this file or the environment variables below,
release builds are simply left unsigned.

## 3. Let CI sign releases

In GitHub: **Settings › Secrets and variables › Actions › New repository secret**, add:

| Secret | Value |
|---|---|
| `FREQUENCY_KEYSTORE_BASE64` | output of `base64 -w0 frequency-release.jks` (macOS: `base64 -i frequency-release.jks`) |
| `FREQUENCY_KEYSTORE_PASSWORD` | the keystore password |
| `FREQUENCY_KEY_ALIAS` | optional; `frequency` when left out |
| `FREQUENCY_KEY_PASSWORD` | optional; the keystore password when left out |

All of this works from a phone's browser: open the repository, then the **Settings** tab (switch
the browser to its desktop site if the tab is hidden), and paste each value.

The `Release build` job in `.github/workflows/ci.yml` decodes the key into the runner's temporary
folder, builds the signed APK, uploads it as a build artifact and deletes the key. To publish
straight after adding the secrets, open **Actions › CI › Run workflow** on `main`.

## 4. Publish a release (in-app updates)

Releases are automatic. When a push to `main` carries a `versionName` (in `app/build.gradle.kts`)
that has no GitHub Release yet, the `Release build` job builds the signed APK and publishes a
**GitHub Release** tagged `v<versionName>` with the APK attached (`frequency-v0.2.0.apk`). The
app's update check reads the latest release, so that is what offers the update to everyone.

To ship an update: raise `versionCode` and `versionName` in a PR, add the version's notes at the top
of [`CHANGELOG.md`](../CHANGELOG.md), and merge it. The notes become the release's text and the
app's **What's new**, so write them for someone using the app; the file's top says how. The tests
fail when the version has no notes. Pushing a matching
tag by hand (`v0.2.0`) also works.

Without the signing secrets no release is published, because Android can't install an unsigned
update. Preview and debug builds are signed with test keys, so Android refuses to update them
with a release APK: install a release build once to get updates from then on.
