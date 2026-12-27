# Releasing Norish Companion

The first release is `v0.1.0` (`versionCode` 1000). The GitHub workflow publishes one signed universal APK and its SHA-256 checksum. The APK is suitable for direct installation and for tracking the GitHub repository in Obtainium.

## Before installing the first release

Early debug builds used the production ID `au.aidan.norishcompanion`. Android will reject a production update over one of those builds because the signing certificate differs. Finish pending imports and retain any history you need before uninstalling the old build. Uninstalling erases its local history and credentials. Recipes already in Norish are unaffected.

New debug builds use `au.aidan.norishcompanion.debug` and can stay installed alongside production. Both start with independent data.

## Create the signing key once

Use the JDK's `keytool` on a trusted machine. The following uses Android Studio's bundled JDK on macOS and prompts for a password. Store the password in a password manager and keep an encrypted backup of the keystore outside the repository. Future updates require the same key.

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export KEYSTORE_PATH="$HOME/.android/norish-companion-release.p12"
umask 077
mkdir -p "$HOME/.android"
"$JAVA_HOME/bin/keytool" -genkeypair -storetype PKCS12 -keystore "$KEYSTORE_PATH" \
  -alias norish-companion -keyalg RSA -keysize 4096 -validity 10000 \
  -dname 'CN=Norish Companion'
"$JAVA_HOME/bin/keytool" -list -v -keystore "$KEYSTORE_PATH" -alias norish-companion
```

Copy the certificate's `SHA256` fingerprint (with or without colons) into `SIGNING_CERT_SHA256` below. This public value identifies the expected signer. It differs from the checksum of each APK.

## Build and sign locally

From the repository root, with Android SDK Build-Tools 36.0.0 installed:

```sh
export SIGNING_CERT_SHA256='replace-with-certificate-fingerprint'
./gradlew check lintRelease assembleRelease
bash scripts/sign-release.sh v0.1.0
```

`apksigner` prompts for the keystore password. The script checks the package, version, debug flag, alignment, signature and certificate, then writes `app/build/distributions/norish-companion-v0.1.0.apk` and `.apk.sha256`. Run `shasum -a 256 -c norish-companion-v0.1.0.apk.sha256` in that directory to verify the downloaded APK. Test the signed package before publishing.

## Configure GitHub once

1. Connect a GitHub repository as `origin` and push `master` with the workflows. Enable GitHub Actions.
2. In **Settings → Environments**, create `release`. Restrict deployment to trusted `v*` tags. Protect creation and modification of those tags with a repository ruleset; tag authors control the code used for signing.
3. Add the following to the **release environment**:

| Type | Name | Value |
| --- | --- | --- |
| Secret | `KEYSTORE_BASE64` | Single-line Base64 of the PKCS12 file |
| Secret | `KEYSTORE_PASSWORD` | Keystore password |
| Variable | `SIGNING_CERT_SHA256` | Certificate SHA-256 fingerprint from `keytool` |

With GitHub CLI installed and authenticated, these commands set the values without printing the key or putting the password in shell history:

```sh
base64 < "$KEYSTORE_PATH" | tr -d '\n' | gh secret set KEYSTORE_BASE64 --env release
gh secret set KEYSTORE_PASSWORD --env release
gh variable set SIGNING_CERT_SHA256 --env release --body "$SIGNING_CERT_SHA256"
```

## Publish

Set `norishVersion` in `gradle.properties` to the next stable `MAJOR.MINOR.PATCH`, commit and push it. Each component must be 0–999. Android's update code is `major × 1,000,000 + minor × 1,000 + patch`, so always increase the version. Tag the tested commit:

```sh
git tag -a v0.1.0 -m 'Norish Companion 0.1.0'
git push origin v0.1.0
```

The [release workflow](.github/workflows/release.yml) checks the tag, runs local tests and lint, and builds the optimized unsigned APK. A separate runner signs it and publishes a GitHub Release with generated notes. Download the `r8-mapping` workflow artifact for each release before it expires so you can decode crash reports. Keep previous releases available for users updating from older versions.
