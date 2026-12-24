# ThumbStitch

An offline Android cross-stitch game in playable testing form, centered on drawing
each diagonal leg rather than tapping cells to paint. Players can choose built-in
patterns, select thread colors, stitch and navigate the grid, and save and load
progress. The game is still under development.

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the ThumbStitch architecture and milestone plan.

## Build and test

Install JDK 17 and the Android SDK with platform 37.2, and configure `ANDROID_HOME`
or an Android Studio `local.properties` file. From the repository root:

```sh
./gradlew assembleDebug testDebugUnitTest
```

The debug APK is written to `app/build/outputs/apk/debug/`. The minimum supported
Android version is API 26; the app targets API 37. CI runs the same build and
unit tests. With an Android 37 emulator running, execute the instrumented UI and
gesture tests with:

```sh
ANDROID_SERIAL=emulator-5554 ./gradlew connectedDebugAndroidTest
```

Replace the serial with the intended emulator from `adb devices`. Espresso 3.7.0
uses the input system service instead of the removed reflective
`InputManager.getInstance` lookup used by earlier test dependencies. Android 17
also changes its message queue for API 37 targets; the instrumented tests exercise
the updated test stack without a compatibility opt-out. The offline app does not
currently use app widgets or local networking, so those Android 17 target changes
do not require migration. Compose remains on the existing BOM.

## Releases

Pushing a tag `vX.Y.Z` runs `.github/workflows/release.yml`, which checks the tag
matches `versionName` in `app/build.gradle.kts`, runs the unit tests, and publishes a
GitHub Release with `thumbstitch-vX.Y.Z.apk` attached. To release: bump
`versionName`/`versionCode`, merge to `main`, then
`git tag vX.Y.Z <main-commit> && git push origin vX.Y.Z`. The APK is currently
debug-signed (installable, not Play-ready); a release keystore is future work (#145).

The app is a single Kotlin/Compose module with `domain`, `input`, `rendering`,
`persistence`, and `ui` packages under `com.docsmooth.thumbstitch`. The domain
and recognition code must not depend on Android UI or Ink types. See
[docs/INK_SPIKE.md](docs/INK_SPIKE.md) for the AndroidX Ink spike.

The build uses Android Gradle Plugin 9.5.3, Kotlin 2.2.10, the Compose
compiler plugin, and the Compose BOM 2024.12.01. Compose provides the application
UI; AndroidX Activity hosts it; JUnit and AndroidX test libraries support unit and
instrumented tests. Update pinned versions deliberately and validate compatibility.
