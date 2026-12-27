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
| `./gradlew check assembleDebug assembleRelease` | Run CI checks and build debug and unsigned release APKs |
| `./gradlew installDebug` | Install on a connected device or emulator |
| `./gradlew connectedDebugAndroidTest` | Run instrumented tests on a device or emulator |

GitHub Actions runs on pull requests and pushes to `master`. Download `norish-companion-debug` from a successful workflow run or find the local APK at `app/build/outputs/apk/debug/app-debug.apk`.

Debug builds install as **Norish Companion Debug** (`au.aidan.norishcompanion.debug`), separate from the release app (`au.aidan.norishcompanion`). Each has its own credentials and history. See the [release guide](RELEASING.md) for the first-install transition, signing and tag-based publication.

## Fast UI iteration

Select the **debug** variant in Android Studio and open [UiPreviews.kt](app/src/debug/java/au/aidan/norishcompanion/UiPreviews.kt) in **Split** view. Pin the light or dark preview you want to work on while editing the screen source. The previews use the app’s composables with fixed sample data and simulated actions.

For on-device changes, enable **Settings → Editor → Live Edit**. Duplicate the Android App run configuration, choose **Launch → Specified Activity** (`au.aidan.norishcompanion.UiPreviewActivity`), and set **Launch Flags** to `--es screen multiple`. Run once on your phone. Supported composable body edits made in Android Studio can update the running screen. Structural changes or edits outside the IDE may require a rerun.

To jump directly to a screen after installing the debug build:

```sh
adb shell am start -n au.aidan.norishcompanion.debug/au.aidan.norishcompanion.UiPreviewActivity --es screen multiple
```

Replace `multiple` with `history`, `details`, `empty`, `connect`, `settings`, `single`, `results` or `invalid`. Relaunch to reset the sample data.

## Testing text shares

Choose **Share → Norish Companion** in a browser or chat app. Confirm one link or select the recipes you want to send. Each selected link makes a separate request. **Queued** means Norish accepted the request. You can tap **Done** and follow progress in **Import history** while the app checks in the background.

Tap a share to see the original message, all detected links and individual attempts. This information is stored locally, including any private text in the message. Delete an entry or clear history to remove the local records. This stops pending work and leaves recipes already sent to Norish intact.

## Offline and error recovery

Imports wait for connectivity. WorkManager retries temporary submission failures up to five times, after roughly 30 seconds, 1, 2, 4 and 8 minutes. A longer `Retry-After` takes precedence. Once Norish returns a job ID, recovery checks that job instead of posting again.

Norish deduplicates imports by URL. **Already imported** means the recipe exists. **Import already in progress** means Norish returned a conflict without a trackable job ID; check Norish for the result. Use **Retry** on failed submissions or **Refresh status** when automatic status checks pause.

If Norish rejects credentials, open **Connection settings**, test and save the key. For a replacement key on the same server, explicitly select **Resume imports** only if it belongs to the same account. Changing servers or saving a different key without opting in stops the previous connection’s work.

Install the debug build and simulate a two-link share with:

```sh
adb shell 'am start -a android.intent.action.SEND -t text/plain --es android.intent.extra.TEXT "Recipes: https://example.org/soup and https://example.org/bread" -p au.aidan.norishcompanion.debug'
```

Omit `-p au.aidan.norishcompanion.debug` to let Android resolve the target.
