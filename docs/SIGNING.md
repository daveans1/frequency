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

Pick a strong password and store it with the key.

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
| `FREQUENCY_KEY_ALIAS` | `frequency` |
| `FREQUENCY_KEY_PASSWORD` | the key password |

The `Release build` job in `.github/workflows/ci.yml` runs on tags like `v0.1.0` and on
manual runs. It decodes the key into the runner's temporary folder, builds the signed APK,
uploads it as a build artifact and deletes the key.

## 4. Publish a release (in-app updates)

On a version tag with the key in place, the same job also publishes a **GitHub Release** with
the APK attached (`frequency-v0.2.0.apk`). The app's update check reads the latest release, so
publishing one is what offers the update to everyone.

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts` (the tag must match the
   name: `versionName = "0.2.0"` goes with tag `v0.2.0`) and merge that to `main`.
2. Tag that commit and push the tag: `git tag v0.2.0 && git push origin v0.2.0`.

Without the signing secrets no release is published, because Android can't install an unsigned
update. Preview and debug builds are signed with test keys, so Android refuses to update them
with a release APK: install a release build once to get updates from then on.
