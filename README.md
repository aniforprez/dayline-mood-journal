<p align="center">
  <img src="docs/images/icon.svg" width="112" height="112" alt="Dayline icon">
</p>

<h1 align="center">Dayline</h1>

<p align="center">A private journal and mood diary for Android. Everything stays on your phone.</p>

> [!NOTE]
> **Built with AI.** This app, its tests and its docs were written by AI coding agents with me setting the requirements and making the design decisions along the way. This was done as an exercise to learn Android development, replace a journal app that I was using that went to shit, and to explore how well AI can actually code now. The answer is, reasonably well but needs heavy guidance. Read the code before trusting it with your journal.

<p align="center">
  <img src="docs/images/screenshots/home.png" width="200" alt="Home: today's timeline and the mood check-in">
  <img src="docs/images/screenshots/editor.png" width="200" alt="Writing an entry">
  <img src="docs/images/screenshots/calendar.png" width="200" alt="Calendar month view with moods">
  <img src="docs/images/screenshots/mood.png" width="200" alt="Mood trends">
</p>
<p align="center">
  <img src="docs/images/screenshots/widgets.png" width="200" alt="Home screen widgets">
  <img src="docs/images/screenshots/dark.png" width="200" alt="Dark theme">
  <img src="docs/images/screenshots/landscape.png" width="412" alt="Landscape layout with the navigation rail">
</p>

## What it does

- **Journal:** write entries for today or any past day, on a timeline you can swipe through day by day.
- **Mood:** check in with one of five faces as often as you like; each day gets a mood, and the Mood tab shows trends and a mix by week, month or year.
- **Calendar and search:** browse by week, month or year, and search every entry.
- **Quick capture:** a "New entry" shortcut, a quick-settings tile, a daily reminder with Write and mood buttons, and home screen widgets.
- **Private:** no account, no server, no network access. An optional app lock uses your phone's own screen lock. Your data leaves the phone only if you export a JSON backup or use Android's own backup and transfer.

"Dayline" and `com.dayline.app` are working names.

**New to Android?** The [lesson plan](docs/learning/android-for-web-devs.md) is a self-paced guide that teaches Android development to web developers using this codebase: 18 one-hour lessons, each with the files to read, official docs, an exercise and a capstone app.

## Requirements

- **Android Studio** (a recent stable release) with:
  - **Android SDK Platform 37.1** (Android 17) and **Build-Tools**, from the SDK Manager. Android Studio offers to install what's missing on the first sync.
  - An **emulator** with an API 37 system image, or a phone running **Android 8.0 (API 26) or newer**.
- **JDK 25** to run Gradle. Android Studio's bundled JDK works.
- **JDK 22**, only for `detekt` (it runs in a separate JVM because detekt doesn't support JDK 25 yet). Gradle finds it among your installed JDKs; it never downloads one.

The build uses Kotlin 2.4, Jetpack Compose, Room and Jetpack Glance; Gradle and every library version are pinned by the wrapper and `gradle/libs.versions.toml`.

## Getting started

### In Android Studio

1. Clone the repository:
   ```sh
   git clone https://github.com/aniforprez/dayline-mood-journal.git
   ```
2. **File → Open** the cloned folder and let Gradle sync.
3. Pick an emulator or a connected phone and press **Run**.

On first launch the app offers **Start fresh** or **Import a backup**.

### From the command line

Point `JAVA_HOME` at JDK 25 (on macOS, Android Studio's bundled one is at `/Applications/Android Studio.app/Contents/jbr/Contents/Home`) and make sure the SDK is found, either through `ANDROID_HOME` or a `local.properties` file with `sdk.dir=/path/to/Android/sdk` (Android Studio writes that file for you).

```sh
./gradlew assembleDebug     # build the debug APK (app/build/outputs/apk/debug/)
./gradlew installDebug      # install it on the running emulator or connected phone
```

With more than one device connected, choose one with `ANDROID_SERIAL`, for example `ANDROID_SERIAL=emulator-5554 ./gradlew installDebug`.

## Tests and checks

```sh
./gradlew testDebugUnitTest           # unit tests (JUnit and Robolectric, no device needed)
./gradlew connectedDebugAndroidTest   # UI and device tests (needs an emulator or phone)
```

Before every commit the project runs this check (CI runs the same one on every push and pull request):

```sh
./gradlew ktlintCheck detekt lintDebug testDebugUnitTest
```

If ktlint or Android lint complains, let the tools fix what they can first:

```sh
./gradlew ktlintFormat   # formatting
./gradlew lintFix        # Android lint quick fixes
```

To run a single test class on a device:

```sh
./gradlew connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.dayline.app.ui.home.HomeScreenTest
```

## Project layout

```
app/src/main/java/com/dayline/app/
  data/        Room database, repository, JSON backup
  domain/      day overview and mood rules
  ui/          Compose screens: home, day, editor, calendar, mood, search, settings, lock, quick drawers
  reminder/    the daily reminder and its actions
  shortcut/    app shortcuts, the quick-settings tile, deep links
  widget/      home screen widgets (Jetpack Glance)
  lock/        the app lock
app/src/test/          unit tests
app/src/androidTest/   UI and device tests
docs/                  the design spec, the implementation plan, and a lesson plan for learning Android with this code
```

## Learning from this project

[`docs/learning/android-for-web-devs.md`](docs/learning/android-for-web-devs.md) is a self-paced guide to Android development for web developers, built around this codebase.

## License

[MIT](LICENSE)
