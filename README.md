# Norish Companion

An Android companion for sharing recipe links to a self-hosted [Norish](https://github.com/norish-recipes/norish) server. See the [MVP plan](plans/android-companion.md).

## Connect to Norish

Enter your server URL and a key from Norish’s API key settings. Choose **Test connection**, then **Save and continue**. The test runs an authenticated recipe search and works with an empty library. The key is encrypted locally using Android Keystore. Use **Connection settings** to change or remove it.

Prefer HTTPS. HTTP requires explicit consent because it exposes the key and recipe links in transit.

## Development setup

Open the repository root in Android Studio and sync Gradle. In SDK Manager install Android SDK Platform 37.0, Build-Tools 36.0.0 and Platform-Tools. Use a device or emulator running Android 8.0 (API 26) or newer.

For terminal builds, use JDK 21 as in CI or Android Studio's bundled JDK. Set `ANDROID_HOME` to your SDK directory or let Android Studio write `sdk.dir` in `local.properties`. For a default macOS installation:

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"
```

Use the committed Gradle wrapper from the repository root. Dependency and plugin versions live in `gradle/libs.versions.toml`.

| Command | Purpose |
| --- | --- |
| `./gradlew ktlintFormat` | Apply Kotlin formatting from `.editorconfig` |
| `./gradlew ktlintCheck` | Check formatting without editing files |
| `./gradlew testDebugUnitTest` | Run local debug unit tests |
| `./gradlew lintDebug` | Run Android Lint |
| `./gradlew check assembleDebug` | Run CI checks and build a debug APK |
| `./gradlew installDebug` | Install on a connected device or emulator |
| `./gradlew connectedDebugAndroidTest` | Run instrumented tests on a device or emulator |

GitHub Actions runs on pull requests and pushes to `master`. Download `norish-companion-debug` from a successful workflow run or find the local APK at `app/build/outputs/apk/debug/app-debug.apk`.

## Testing text shares

Choose **Share → Norish Companion** in a browser or chat app. Confirm one link or select the recipes you want to send. Each selected link makes a separate request. **Queued** means Norish accepted the request; check Norish for completion. Results are currently shown only during the share session.

Install the debug build and simulate a two-link share with:

```sh
adb shell 'am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "Recipes: https://example.org/soup and https://example.org/bread" -p au.aidan.norishcompanion'
```

Omit `-p au.aidan.norishcompanion` to let Android resolve the target.
