# Android for web developers: a lesson plan built on Dayline

A self-paced guide. Each lesson takes about an hour: read the Dayline code it points to, try the exercise, then answer the check questions. The goal is to be able to build new Android apps, not only Dayline, so the last lessons take you from an empty project to the Play Store.

## How to use this guide

- **Path shorthand.** `main/` means `app/src/main/java/com/dayline/app/`. `res/` means `app/src/main/res/`. `test/` and `androidTest/` mean `app/src/test/java/com/dayline/app/` and `app/src/androidTest/java/com/dayline/app/`.
- **Exercises go on a scratch branch.** Start each one with `git switch -c learn/<lesson-number> main` and throw the branch away afterwards (`git switch main && git branch -D learn/<n>`). Nothing you try there touches the real app.
- **Running things.** Open the project folder in Android Studio and press Run, or from a terminal: `./gradlew installDebug`. Unit tests: `./gradlew testDebugUnitTest`. Device tests: `./gradlew connectedDebugAndroidTest` (needs an emulator or phone). If a check fails on formatting, `./gradlew ktlintFormat` and `./gradlew lintFix` fix what they can.

Each lesson has the same parts:
- **Web analogy:** the closest thing you already know, and where the analogy breaks.
- **Read:** the Dayline files, in order.
- **Docs:** the official pages for the topic.
- **Concepts:** what to come away with.
- **Exercise:** a small change you make yourself.
- **Check yourself:** questions to answer without looking.

---

## Part 1: Foundations

### Lesson 1: Tools and a first run

- **Web analogy:** Android Studio is your editor plus devtools; Gradle is npm scripts plus the bundler; the emulator is a browser you can't open DevTools in directly, so you use `adb` and Logcat instead (Logcat ≈ the browser console).
- **Read:** `AGENTS.md`, `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`.
- **Docs:** [Meet Android Studio](https://developer.android.com/studio/intro) · [Run apps on the emulator](https://developer.android.com/studio/run/emulator) · [adb](https://developer.android.com/tools/adb) · [Logcat](https://developer.android.com/studio/debug/logcat) · [Build from the command line](https://developer.android.com/build/building-cmdline)
- **Concepts:**
  - Installing Android Studio, the SDK Manager and creating an emulator (AVD).
  - `adb devices`, `adb install`, `adb logcat`, and why `ANDROID_SERIAL` picks one device.
  - The Gradle wrapper (`./gradlew`) pins the build tool version, like `packageManager` in `package.json`.
  - Debug vs release builds.
- **Exercise:** run Dayline on an emulator. Add a `Log.d("Dayline", "hello")` in `MainActivity.onCreate`, rebuild, and find the line in Logcat.
- **Check yourself:** what does `./gradlew installDebug` actually produce and where does it go? Why does a project ship `gradlew` instead of relying on a global Gradle?

### Lesson 2: Kotlin for TypeScript developers

- **Web analogy:** Kotlin feels like TypeScript with stricter nulls, real classes everywhere and no `any`. Breaks down at runtime: Kotlin types exist at runtime (on the JVM), TypeScript's don't.
- **Read:** `main/data/JournalModels.kt`, `main/ui/mood/MoodLevels.kt`, `main/domain/MoodResolver.kt`, `main/domain/DayOverview.kt`.
- **Docs:** [Kotlin basic syntax](https://kotlinlang.org/docs/basic-syntax.html) · [Null safety](https://kotlinlang.org/docs/null-safety.html) · [Data classes](https://kotlinlang.org/docs/data-classes.html) · [Sealed classes](https://kotlinlang.org/docs/sealed-classes.html) · [Extensions](https://kotlinlang.org/docs/extensions.html) · [Scope functions](https://kotlinlang.org/docs/scope-functions.html) · [Collections](https://kotlinlang.org/docs/collections-overview.html) · [Learn Kotlin for Android](https://developer.android.com/kotlin/learn)
- **Concepts:**
  - `val`/`var` (≈ `const`/`let`), type inference, `String?` and the `?.`, `?:` and `!!` operators.
  - `data class` (≈ a typed object with structural equality and `copy` ≈ spread), `enum class`, `sealed interface` (≈ discriminated unions) and exhaustive `when` (≈ `switch` with `never`).
  - Extension functions, lambdas, trailing lambdas, scope functions (`let`, `also`, `apply`).
  - Collections: `map`, `filter`, `groupBy`, `associateBy`, and immutable vs mutable lists.
  - `object` (≈ a module-level singleton).
- **Exercise:** in a Kotlin scratch file in Android Studio, model a "habit" with a data class and a sealed `Frequency` (Daily, Weekly(days), EveryN(n)). Write a function that says whether a habit is due on a given `LocalDate`, using `when`.
- **Check yourself:** when does Kotlin force you to handle `null`? What does a sealed type give you that a plain interface doesn't?

### Lesson 3: Project anatomy and Gradle

- **Web analogy:** `gradle/libs.versions.toml` ≈ `package.json` dependencies in one place; `minSdk`/`targetSdk` ≈ `browserslist`; build types ≈ `NODE_ENV`; plugins ≈ Vite/Babel plugins. Unlike npm, there's no `node_modules` in the project: dependencies live in a shared cache (`~/.gradle`).
- **Read:** `gradle/libs.versions.toml`, `app/build.gradle.kts` (top to bottom), `config/detekt/`, `res/` folder layout.
- **Docs:** [Configure your build](https://developer.android.com/build) · [Version catalogs](https://developer.android.com/build/migrate-to-catalogs) · [SDK versions (`uses-sdk`)](https://developer.android.com/guide/topics/manifest/uses-sdk-element) · [Build variants](https://developer.android.com/build/build-variants) · [Lint](https://developer.android.com/studio/write/lint) · [KSP](https://kotlinlang.org/docs/ksp-overview.html)
- **Concepts:**
  - Modules (Dayline has one, `:app`), source sets (`main`, `test`, `androidTest`), and `res/` vs code.
  - `compileSdk` vs `targetSdk` vs `minSdk`, and what changes when you raise `targetSdk`.
  - The version catalog and `implementation(libs.…)`.
  - KSP (code generation, ≈ a build-time codegen step) for Room.
  - Lint, ktlint and detekt as the project's ESLint and Prettier, why the check runs before every commit, and which of them can fix things for you (`ktlintFormat`, `lintFix`; detekt can't).
- **Exercise:** add a `buildConfigField` for a debug-only flag and show it on the Settings screen in debug builds only (`BuildConfig.DEBUG`). Run `./gradlew ktlintCheck detekt lintDebug`, let `ktlintFormat`/`lintFix` fix what they can, and fix the rest yourself.
- **Check yourself:** where does a dependency's version live, and how would you upgrade one safely? What's the difference between `test/` and `androidTest/`?

### Lesson 4: The Android app model

- **Web analogy:** an Activity is roughly a browser tab running your single-page app; the Manifest is your app's registration with the OS (like a web app manifest plus your server's route table); an Intent is a message or URL the OS routes to whoever handles it. The big break: the OS can kill your process at any time and recreate it later, and you have to survive that.
- **Read:** `app/src/main/AndroidManifest.xml`, `main/DaylineApp.kt`, `main/MainActivity.kt`, `main/shortcut/DeepLinks.kt`.
- **Docs:** [App fundamentals](https://developer.android.com/guide/components/fundamentals) · [Activity lifecycle](https://developer.android.com/guide/components/activities/activity-lifecycle) · [Intents and intent filters](https://developer.android.com/guide/components/intents-filters) · [App manifest](https://developer.android.com/guide/topics/manifest/manifest-intro) · [Save UI state](https://developer.android.com/topic/libraries/architecture/saving-states) · [Deep links](https://developer.android.com/training/app-links/create-deeplinks)
- **Concepts:**
  - `Application` (one per process, ≈ app bootstrap), `Activity` (a screen host), `Service`, `BroadcastReceiver`.
  - The activity lifecycle (`onCreate` … `onDestroy`) and why rotation recreates the activity.
  - Explicit vs implicit intents, `exported`, intent filters, deep links.
  - Process death and saved state (≈ restoring an SPA from the URL and `sessionStorage` after the tab was discarded).
- **Exercise:** log every lifecycle callback in `MainActivity`, then rotate the emulator, press Home and come back, and turn on "Don't keep activities" in Developer options. Write down what you saw for each.
- **Check yourself:** why can't you keep important state only in an Activity field? What does `exported="false"` protect against?

---

## Part 2: Building UI with Compose

### Lesson 5: Composables are components

- **Web analogy:** a `@Composable` function ≈ a React function component; parameters ≈ props; `Modifier` chains ≈ inline styles plus event handlers; `Row`/`Column`/`Box` ≈ flexbox containers; `LazyColumn` ≈ a virtualised list.
- **Read:** `main/ui/mood/MoodFace.kt`, `main/ui/home/WeekStrip.kt`, `main/ui/common/DateHeader.kt`, `main/ui/mood/MoodChoiceRow.kt`.
- **Docs:** [Thinking in Compose](https://developer.android.com/develop/ui/compose/mental-model) · [Layout basics](https://developer.android.com/develop/ui/compose/layouts/basics) · [Modifiers](https://developer.android.com/develop/ui/compose/modifiers) · [Lists](https://developer.android.com/develop/ui/compose/lists) · [Previews](https://developer.android.com/develop/ui/compose/tooling/previews) · [Drawing](https://developer.android.com/develop/ui/compose/graphics/draw/overview) · [Accessibility](https://developer.android.com/develop/ui/compose/accessibility)
- **Concepts:**
  - Composition and recomposition (≈ rendering and re-rendering), and why composables must be side-effect free.
  - Modifier order matters (padding then background ≠ background then padding).
  - `@Preview` (≈ Storybook).
  - Drawing with `Canvas` (≈ `<canvas>` or SVG).
  - Accessibility through `semantics` (≈ ARIA).
- **Exercise:** build a small `StreakBadge(days: Int)` composable with a preview in light and dark, and give it a proper content description. Put it next to the date on Home.
- **Check yourself:** what triggers a recomposition? Why is `Modifier` passed in as a parameter instead of created inside?

### Lesson 6: State and side effects

- **Web analogy:** `remember { mutableStateOf(…) }` ≈ `useState`; `rememberSaveable` ≈ state that survives a reload (process death); `LaunchedEffect(key)` ≈ `useEffect` with deps; `derivedStateOf` ≈ `useMemo`; hoisting state ≈ lifting state up.
- **Read:** `main/ui/editor/EditorDrawerState.kt`, `main/ui/home/HomeScreen.kt` (the day pager and how it syncs with `selectDay`), `main/ui/home/NowPrompt.kt`, `main/ui/editor/EntryTextField.kt`.
- **Docs:** [State](https://developer.android.com/develop/ui/compose/state) · [State hoisting](https://developer.android.com/develop/ui/compose/state-hoisting) · [Side effects](https://developer.android.com/develop/ui/compose/side-effects) · [Animation](https://developer.android.com/develop/ui/compose/animation/introduction)
- **Concepts:**
  - Snapshot state and why reading state in a composable subscribes to it.
  - Stateless vs stateful composables, and the "state down, events up" rule.
  - `snapshotFlow` to turn Compose state into a stream (≈ subscribing to a store).
  - Animations: `animate*AsState`, `AnimatedContent`, `Crossfade`, and respecting "animations off" (`main/ui/common/Motion.kt`).
- **Exercise:** add a character counter under the quick-entry text box that fades in after 200 characters and survives rotation. Make it instant when animations are off.
- **Check yourself:** what's the difference between `remember` and `rememberSaveable`? When would a `LaunchedEffect` restart?

### Lesson 7: Theming, layout and resources

- **Web analogy:** a Material 3 `ColorScheme` ≈ CSS custom properties for colour tokens; `MaterialTheme` ≈ a theme provider; `dp` ≈ CSS px, `sp` ≈ `rem` (scales with the user's font size); `res/values/strings.xml` ≈ an i18n message file; vector drawables ≈ inline SVG; `values-night/` ≈ `prefers-color-scheme: dark`.
- **Read:** `main/ui/theme/Theme.kt`, `main/ui/theme/Color.kt`, `main/ui/theme/MoodColors.kt`, `main/ui/theme/Spacing.kt`, `main/ui/theme/Type.kt`, `res/values/strings.xml`, `res/drawable/ic_launcher_foreground.xml`.
- **Docs:** [Material 3 in Compose](https://developer.android.com/develop/ui/compose/designsystems/material3) · [Material Design 3](https://m3.material.io/) · [Resources and qualifiers](https://developer.android.com/guide/topics/resources/providing-resources) · [Localization](https://developer.android.com/guide/topics/resources/localization) · [Dark theme](https://developer.android.com/develop/ui/views/theming/darktheme) · [Adaptive icons](https://developer.android.com/develop/ui/compose/system/icon_design_adaptive)
- **Concepts:**
  - Light/dark schemes, dynamic colour (Material You) and the user's colour setting.
  - Resource qualifiers (`-night`, `-v31`, locales) as media queries for resources.
  - Contrast and touch targets (48 dp) as accessibility rules.
  - Adaptive icons and themed icons.
- **Exercise:** translate five strings into a second language (`res/values-<lang>/strings.xml`), switch the emulator's language, and check the screens. Then add a new colour token and use it somewhere in both themes.
- **Check yourself:** why use `sp` for text and `dp` for everything else? How does Android pick between `values/` and `values-night/`?

### Lesson 8: Navigation

- **Web analogy:** Navigation Compose ≈ React Router: a `NavHost` with routes, arguments in the route, a back stack ≈ browser history. The system back gesture ≈ the browser back button, except you can intercept it (`BackHandler`).
- **Read:** `main/ui/navigation/Routes.kt`, `main/ui/navigation/NavGraph.kt`, `main/ui/navigation/PageMotion.kt`, `main/ui/navigation/NotchedBottomBar.kt`, `main/ui/navigation/EditorDrawerHost.kt`.
- **Docs:** [Navigation](https://developer.android.com/guide/navigation) · [Type-safe routes](https://developer.android.com/guide/navigation/design/type-safety) · [The back stack](https://developer.android.com/guide/navigation/backstack)
- **Concepts:**
  - Destinations, typed arguments, `popUpTo`, single-top, saving and restoring tab state.
  - Bottom navigation with separate back stacks per tab.
  - Transitions between screens.
  - Deep links into a route from outside the app (from Lesson 4).
- **Exercise:** add an "About" screen reached from Settings, with a slide transition and a working back gesture. Add a test that navigates there and back (copy the pattern in `androidTest/…/NavGraphUiTest.kt`).
- **Check yourself:** what happens to a screen's state when you navigate away and come back? How do you pass an entry id to a screen?

### Lesson 9: Adaptive layouts: landscape, tablets and foldables

- **Web analogy:** responsive design. Window size classes ≈ CSS breakpoints (but for both width and height); a navigation rail on wide screens ≈ swapping a bottom tab bar for a sidebar at a breakpoint; list-detail panes ≈ a two-column layout at desktop widths; a foldable's hinge ≈ a gap you must not put content across. The break: Android windows also change size at runtime (split screen, unfolding, rotating), and the activity is recreated or reconfigured each time.
- **How Dayline does it:** one rule decides the layout for the whole app. A window is *wide* when it is at least 600 dp wide or under 480 dp tall, which covers a phone on its side, an unfolded foldable and a tablet. In a wide window the bottom bar becomes a navigation rail on the left, Home, Calendar and Mood split into a fixed left pane and a scrolling right pane, and the editor moves its controls into a side column when the window is short and wide enough, so the text box stays visible above the keyboard. On a half-open foldable the panes split exactly at the hinge. Portrait phones keep the original layout.
- **Read:** `main/ui/navigation/AppLayout.kt` (the rule, provided once to every screen), `main/ui/navigation/NavRail.kt` and `main/ui/navigation/NavGraph.kt` (bar or rail), `main/ui/common/PaneSplit.kt` and `main/ui/common/TwoPane.kt` (pane widths and the fold split), the two-pane branches in `main/ui/home/HomeScreen.kt` and `main/ui/calendar/CalendarScreen.kt`, and the short layout in `main/ui/editor/EditorScreen.kt`.
- **Docs:** [Get started with adaptive apps](https://developer.android.com/develop/ui/compose/layouts/adaptive/get-started-with-adaptive-apps) · [Window size classes](https://developer.android.com/develop/ui/compose/layouts/adaptive/use-window-size-classes) · [Adaptive navigation](https://developer.android.com/develop/ui/compose/layouts/adaptive/build-adaptive-navigation) · [Canonical layouts](https://developer.android.com/develop/ui/compose/layouts/adaptive/canonical-layouts) · [List-detail](https://developer.android.com/develop/ui/compose/layouts/adaptive/list-detail) · [Fold-aware apps](https://developer.android.com/develop/ui/compose/layouts/adaptive/foldables/make-your-app-fold-aware) · [Large screens](https://developer.android.com/guide/topics/large-screens)
- **Concepts:**
  - Compact, medium and expanded widths, and why a phone in landscape is "compact height" rather than "wide".
  - Deciding layout from the window, never from the device type or orientation.
  - Bottom bar vs navigation rail vs drawer, and keeping each tab's state when the layout switches.
  - Two-pane layouts that keep their state when the window shrinks back to one pane.
  - Foldables: tabletop and book postures, and keeping content off the hinge.
  - The keyboard in landscape takes almost half the height: design the editor for it.
  - Testing layouts at forced sizes instead of rotating a device.
- **Exercise:** pick the Settings screen, which still uses one column everywhere. In landscape, put the section list on the left and the chosen section's rows on the right. Make it decide from the window size class, keep the chosen section across rotation, and test it at a forced landscape size.
- **Check yourself:** why is "is the phone in landscape?" the wrong question? What has to happen to a screen's state when an unfolded foldable is folded shut?

---

## Part 3: Architecture and data

### Lesson 10: ViewModels and unidirectional data flow

- **Web analogy:** a `ViewModel` ≈ a per-screen store (think a Zustand or Redux slice) that outlives re-renders and rotation; `StateFlow` ≈ an observable store value; the screen collects it with `collectAsStateWithLifecycle` (≈ a `useStore` hook); events go up as function calls (≈ dispatching actions). `ServiceLocator` in `DaylineApp` ≈ a simple dependency container (like a context provider at the app root).
- **Read:** `main/ui/home/HomeViewModel.kt`, `main/ui/settings/SettingsViewModel.kt`, `main/ui/editor/EditorViewModel.kt`, `main/DaylineApp.kt` (the ServiceLocator), `main/ui/day/TimelineDeleter.kt`.
- **Docs:** [Guide to app architecture](https://developer.android.com/topic/architecture) · [UI layer](https://developer.android.com/topic/architecture/ui-layer) · [ViewModel](https://developer.android.com/topic/libraries/architecture/viewmodel) · [Saved state in ViewModels](https://developer.android.com/topic/libraries/architecture/viewmodel/viewmodel-savedstate) · [Dependency injection](https://developer.android.com/training/dependency-injection) · [Debug your app](https://developer.android.com/studio/debug)
- **Concepts:**
  - One `UiState` data class per screen, built from flows with `combine` and `stateIn`.
  - `SavedStateHandle` for state that must survive process death (≈ URL query params).
  - Why the ViewModel never holds a `Context` or a composable.
  - Manual dependency injection, and where Hilt/Koin would fit in a bigger app.
  - **Trace one mood tap end to end:** a face in `main/ui/home/NowPrompt.kt` → `HomeViewModel.checkIn` → `JournalRepository` → `MoodCheckinDao` → Room's query flow re-emits → `HomeViewModel` builds a new `HomeUi` → Home recomposes. Follow it with breakpoints in Android Studio's debugger.
- **Exercise:** add a "show only days with entries" toggle to the Calendar: the flag lives in `CalendarViewModel`, survives rotation, and filters the month. Write the ViewModel test first.
- **Check yourself:** why does the ViewModel expose a `StateFlow` and not a `MutableStateFlow`? What happens to a ViewModel when the user rotates the phone, and when they leave the screen for good?

### Lesson 11: Coroutines and Flow

- **Web analogy:** `suspend fun` ≈ `async function`; `launch` ≈ firing an async task you don't await; `viewModelScope` ≈ an `AbortController` tied to the screen; `Flow` ≈ an RxJS observable or async iterator; `StateFlow` ≈ a BehaviorSubject. The big break: Android has a real main thread that must never block, and `Dispatchers.IO`/`Default` move work off it (the browser does this for you with its event loop and fetch).
- **Read:** `main/data/JournalRepository.kt`, `main/ui/home/HomeViewModel.kt` (`observeWeek`, midnight rollover), `main/DeviceClock.kt`, `test/…/MainDispatcherRule.kt`.
- **Docs:** [Coroutines (Kotlin)](https://kotlinlang.org/docs/coroutines-overview.html) · [Coroutines on Android](https://developer.android.com/kotlin/coroutines) · [Flow](https://developer.android.com/kotlin/flow) · [StateFlow and SharedFlow](https://developer.android.com/kotlin/flow/stateflow-and-sharedflow) · [Testing coroutines](https://developer.android.com/kotlin/coroutines/test)
- **Concepts:**
  - Structured concurrency: child coroutines are cancelled with their scope.
  - Cold flows vs hot flows; `map`, `combine`, `flatMapLatest`, `distinctUntilChanged`.
  - Testing time with `runTest`, `StandardTestDispatcher` and an injected clock.
- **Exercise:** make the Home header show "Good morning/afternoon/evening" and switch on its own at noon and 6 pm while the screen is open, driven by the injected clock. Test it without waiting in real time.
- **Check yourself:** what does cancelling `viewModelScope` do to a running database query? Why inject a clock instead of calling `LocalDateTime.now()`?

### Lesson 12: Persistence: Room and DataStore

- **Web analogy:** Room ≈ an ORM over SQLite (think Prisma or Drizzle, with SQL you write in annotations); DAOs ≈ repository/query modules; entities ≈ table models; migrations ≈ schema migrations with exported JSON schemas; DataStore ≈ a typed, async `localStorage`; a repository ≈ your data-access layer that the UI talks to instead of the database.
- **Read:** `main/data/db/AppDatabase.kt`, `main/data/db/EntryEntity.kt`, `main/data/db/EntryDao.kt`, `main/data/db/Migrations.kt`, `main/data/db/Converters.kt`, `main/data/JournalRepository.kt`, `main/ui/settings/SettingsStore.kt`, `main/ui/editor/DraftStore.kt`, `androidTest/…/MigrationTest.kt`.
- **Docs:** [Room](https://developer.android.com/training/data-storage/room) · [DAOs](https://developer.android.com/training/data-storage/room/accessing-data) · [Migrations](https://developer.android.com/training/data-storage/room/migrating-db-versions) · [DataStore](https://developer.android.com/topic/libraries/architecture/datastore) · [Data layer](https://developer.android.com/topic/architecture/data-layer) · [Storage overview](https://developer.android.com/training/data-storage)
- **Concepts:**
  - Queries that return `Flow` re-emit when the table changes (≈ live queries).
  - Transactions, foreign keys, indexes, full-text search (`data/SearchText.kt`, `data/db/SearchResult.kt`).
  - Writing and testing a migration; never breaking an installed user's data.
  - When to use DataStore vs Room vs files.
- **Exercise:** add an optional "location" text column to entries: entity, migration, DAO, repository, and a migration test that upgrades a database with real rows. Don't show it in the UI yet.
- **Check yourself:** what happens to a user's data if you change an entity without a migration? Why does every setting go through `SettingsStore`?

### Lesson 13: Testing Android code

- **Web analogy:** JUnit unit tests ≈ Jest/Vitest; Robolectric ≈ jsdom (Android framework faked on the JVM, fast); Compose UI tests with `createComposeRule` ≈ Testing Library (find by text or test tag, click, assert); instrumented tests on an emulator ≈ Playwright end-to-end runs; fakes injected through constructors ≈ dependency-injected mocks.
- **Read:** `test/…/HomeViewModelTest.kt`, `test/…/JournalRepositoryTest.kt`, `test/…/AppLockManagerTest.kt`, `androidTest/…/HomeDaySwipeTest.kt`, `androidTest/…/LockScreenTest.kt`, `androidTest/…/FakeDeviceCredential.kt`.
- **Docs:** [Testing fundamentals](https://developer.android.com/training/testing/fundamentals) · [Local tests](https://developer.android.com/training/testing/local-tests) · [Robolectric](https://developer.android.com/training/testing/local-tests/robolectric) · [Testing Compose](https://developer.android.com/develop/ui/compose/testing) · [Instrumented tests](https://developer.android.com/training/testing/instrumented-tests) · [Test doubles](https://developer.android.com/training/testing/fundamentals/test-doubles)
- **Concepts:**
  - Test-first as practised in this repo: write the failing test, see it fail for the right reason, then the code.
  - Controlling time and the main dispatcher in tests.
  - Finding nodes by semantics, `useUnmergedTree`, and why tests double as accessibility checks.
  - Driving gestures (`swipe`, `performTouchInput`) and the animation clock (`mainClock.autoAdvance`).
  - Keeping runs fast: run only the affected classes while working, the full suite before merging.
- **Exercise:** pick a behaviour on the Mood screen that has no test, write one unit test and one UI test for it, and make each fail first by breaking the code on purpose.
- **Check yourself:** when would you choose Robolectric over an emulator test? How do you test something that depends on "today"?

---

## Part 4: The rest of the platform

### Lesson 14: Notifications, alarms, shortcuts and tiles

- **Web analogy:** notifications ≈ the Notifications API plus service-worker push, except scheduled locally; `AlarmManager` ≈ a timer the OS keeps even when your app is dead; `BroadcastReceiver` ≈ an event listener the OS can wake your app for; `PendingIntent` ≈ a signed, pre-filled request another process can fire later on your behalf; runtime permissions ≈ browser permission prompts.
- **Read:** `main/reminder/ReminderScheduler.kt`, `main/reminder/ReminderReceiver.kt`, `main/reminder/ReminderBootReceiver.kt`, `main/reminder/ReminderActions.kt`, `main/shortcut/DaylineTileService.kt`, `res/xml/shortcuts.xml`, `main/ui/quickentry/QuickEntryActivity.kt`, `main/ui/quickmood/QuickMoodActivity.kt`.
- **Docs:** [Notifications](https://developer.android.com/develop/ui/views/notifications) · [Notification permission](https://developer.android.com/develop/ui/compose/notifications/notification-permission) · [Alarms](https://developer.android.com/develop/background-work/services/alarms) · [Broadcasts](https://developer.android.com/develop/background-work/background-tasks/broadcasts) · [`PendingIntent`](https://developer.android.com/reference/android/app/PendingIntent) · [Shortcuts](https://developer.android.com/develop/ui/compose/system/shortcuts) · [Quick Settings tiles](https://developer.android.com/develop/ui/views/quicksettings-tiles)
- **Concepts:**
  - Notification channels, actions, the `POST_NOTIFICATIONS` permission.
  - Exact vs inexact alarms, re-arming after reboot.
  - `PendingIntent` mutability flags and why `FLAG_IMMUTABLE` matters for security.
  - App shortcuts, quick-settings tiles, and small "drawer" activities in their own task.
  - Home screen widgets are the next lesson.
- **Exercise:** add a second reminder time ("evening check-in") with its own notification text, scheduled through the same scheduler, and test the scheduling logic with the fake clock.
- **Check yourself:** why can't you just start a coroutine with a 24-hour delay for a daily reminder? What could go wrong with a mutable `PendingIntent`?

### Lesson 15: Home screen widgets with Glance

- **Web analogy:** a widget is like a server-rendered snippet embedded in someone else's page: your code runs briefly, produces a description of the UI, and the launcher (another process) displays it. You can't run animations or keep live state in it, and every tap is a pre-built `PendingIntent` (≈ a link or a form post), not a click handler running in your app. Glance lets you write that snippet with Compose-style code; it's translated to `RemoteViews` behind the scenes.
- **Read:** `main/widget/WidgetData.kt` (what a widget shows, built from the repository), `main/widget/WidgetUpdater.kt` (refreshing all widgets after any database write via Room's InvalidationTracker, and when settings change), `main/widget/MidnightAlarm.kt` and `main/widget/WidgetDayReceiver.kt` (rolling "today" over at midnight), `main/widget/WidgetTheme.kt`, `main/widget/WidgetParts.kt`, `main/widget/MoodWidget.kt`, `main/widget/TodayWidget.kt`, `main/widget/WeekWidget.kt`, `main/widget/WidgetCheckin.kt` (a tap that writes without opening the app), `main/widget/WidgetActions.kt`, `main/widget/DaylineWidgetReceiver.kt`, and the provider files `res/xml/widget_*.xml`.
- **Docs:** [Glance overview](https://developer.android.com/develop/ui/compose/glance) · [Create a widget with Glance](https://developer.android.com/develop/ui/compose/glance/create-app-widget) · [Build UI with Glance](https://developer.android.com/develop/ui/compose/glance/build-ui) · [Handle user interaction](https://developer.android.com/develop/ui/compose/glance/user-interaction) · [Responsive and resizable widgets](https://developer.android.com/develop/ui/views/appwidgets/layouts) · [Advanced widgets](https://developer.android.com/develop/ui/views/appwidgets/advanced) · [Testing Glance](https://developer.android.com/develop/ui/compose/glance/testing)
- **Concepts:**
  - `GlanceAppWidget` and its receiver, the provider XML (sizes, resize modes, previews, description), and the widget picker.
  - Glance's limits compared with Compose: no `Canvas`, a smaller set of layouts and modifiers, `LazyColumn` with unique item ids (a real Dayline bug: two check-ins logged in the same second shared an id, so a row could show the wrong mood).
  - Sessions: `provideGlance` runs once per session, so data must reload on each refresh.
  - Keeping a widget fresh: refresh on writes, on settings changes, and at midnight. Why `DATE_CHANGED` doesn't reach manifest receivers on modern Android, so an alarm is needed (another real Dayline bug: the widgets kept showing yesterday until the next write).
  - Resizing with `SizeMode.Responsive`: a designed layout per size, not stretching one layout.
  - Actions: opening a screen through a deep link vs running a callback that only writes (the check-in faces).
  - Privacy tradeoffs: Dayline's widgets show moods and text even with the app lock on. That was a deliberate product decision; discuss what it costs and who it serves.
- **Exercise:** add a "streak" widget (1x1, resizable to 2x1) that shows how many days in a row have an entry. Build its data in `WidgetData`, refresh it through the existing updater, give it a picker preview and a content description, and test the data mapping and the rendered text with Glance's test library.
- **Check yourself:** why can't a widget run a coroutine that updates it every minute? How does a tap on a widget reach the right screen in the app, and why must its `PendingIntent` be immutable and explicit?

### Lesson 16: Security, privacy and backup

- **Web analogy:** the app lock ≈ a re-auth wall (like "confirm your password" on sensitive pages) but using the phone's own screen lock; `FLAG_SECURE` ≈ preventing screenshots of a page; backup rules ≈ deciding what gets synced to the cloud; exported components ≈ public API endpoints you must lock down.
- **Read:** `main/lock/AppLockManager.kt`, `main/lock/LockViewModel.kt`, `main/ui/lock/LockScreen.kt`, `main/MainActivity.kt` (how content is hidden while locked), `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml`, `main/data/backup/`.
- **Docs:** [Biometric authentication](https://developer.android.com/identity/sign-in/biometric-auth) · [Security tips](https://developer.android.com/privacy-and-security/security-tips) · [Common security risks](https://developer.android.com/privacy-and-security/risks) · [Auto Backup](https://developer.android.com/identity/data/autobackup) · [Lifecycle-aware components](https://developer.android.com/topic/libraries/architecture/lifecycle)
- **Concepts:**
  - `BiometricPrompt` with device credential, and failing closed.
  - Process lifecycle (`ProcessLifecycleOwner`) vs activity lifecycle.
  - Why a lock overlay isn't enough when dialogs and sheets are separate windows.
  - Auto Backup, device-to-device transfer, JSON export/import, and keeping data on the device.
  - Threat-modelling your own app: what can another app, a shoulder-surfer, a widget on the home screen, or a backup reveal?
- **Real bugs Dayline's lock had, and their fixes** (find each fix in the code above):
  1. The lock screen was drawn on top of the app, but the editor sheet and dialogs are separate windows, so they showed entry text above it. Fix: while locked, draw nothing of the app at all, only the lock screen.
  2. Returning from a file picker shouldn't re-lock, but that exemption could stay switched on and skip a later, real absence. Fix: the exemption expires (leave within 10 seconds of opening the picker, come back within 10 minutes) and clears on every return.
  3. The app could draw one frame of unlocked content after coming back. Fix: decide "locked" before the first frame, in `onResume`.
  4. A passing fingerprint-hardware error was read as "no screen lock", which opened the app unlocked. Fix: fail closed; only a phone with no screen lock at all (`KeyguardManager.isDeviceSecure` false) turns the lock off.
  5. A quick-entry draft could be shown from the reminder's button, which skips the lock. Fix: when a draft exists, that path goes through the lock too.
- **Exercise:** for each bug above, explain how a user would hit it and why the fix works. Then add a test proving the Search screen shows nothing while locked.
- **Check yourself:** why does the lock check `isDeviceSecure` instead of trusting every biometric status code? What does the picker exemption protect, and why does it have a time limit?

---

## Part 5: Making your own app

### Lesson 17: From an empty project

- **Web analogy:** `npm create vite@latest` ≈ Android Studio's New Project wizard; deciding your stack (state library, router, ORM) is the same exercise here: Compose, Navigation, ViewModel, Room, DataStore.
- **How Dayline's scaffold was set up:** one `:app` module; every dependency version in `gradle/libs.versions.toml`, with Compose versions taken from the Compose BOM (≈ a pinned set of package versions); `compileSdk` 37, `minSdk` 26 (Android 8.0), bytecode for JVM 17; the Gradle wrapper pins Gradle itself, and `gradle/gradle-daemon-jvm.properties` pins the JDK it runs on; Room with KSP for the database, with its schemas exported to `app/schemas` so migrations can be tested; kotlinx.serialization for the JSON backup; ktlint, detekt and Android lint from the first commit, with lint warnings treated as errors; a GitHub Actions workflow running the same check on every push; and a release build with R8 shrinking turned on.
- **Read:** `app/build.gradle.kts`, `gradle/libs.versions.toml`, `.github/workflows/ci.yml`, and Dayline's first commits (`git log --reverse --oneline | head -20`).
- **Docs:** [Create a project](https://developer.android.com/studio/projects/create-project) · [Configure the app module](https://developer.android.com/build/configure-app-module) · [Architecture recommendations](https://developer.android.com/topic/architecture/recommendations) · [Now in Android (Google's sample app)](https://github.com/android/nowinandroid)
- **Concepts:**
  - Choosing `applicationId` (permanent once published), package name, `minSdk`.
  - Adding the version catalog, Compose, lint and formatting from day one.
  - A minimal architecture you can grow: one screen, one ViewModel, one repository.
- **Exercise:** start the capstone (below): create the project, get one screen running with a ViewModel and a passing test, and set up the same check command Dayline uses.
- **Check yourself:** which decisions are cheap to change later and which are expensive?

### Lesson 18: Shipping to the Play Store

- **Web analogy:** a release build with R8 ≈ a production bundle with minification and tree-shaking; signing keys ≈ your deploy credentials (lose them and you can't update the app); an Android App Bundle (`.aab`) ≈ your build artefact; the Play Console ≈ your hosting dashboard, with staged rollouts ≈ canary deploys; `versionCode` ≈ a monotonically increasing build number.
- **Read:** the `release` block in `app/build.gradle.kts` and `app/proguard-rules.pro`.
- **Dayline's own pre-release checklist** (a good template for any app):
  1. Choose the final app name and application ID, and check both are free on Play. The ID can never change after publishing.
  2. Rename everything in one go: `applicationId`, `namespace` and the Kotlin package, the app name, class names that carry the old name, the export file name.
  3. Keep the backup file format unchanged, so backups made before the rename still import.
  4. Move existing data: a new application ID installs as a separate app, so export from the old install, import into the new one, and compare the counts before uninstalling the old one.
  5. Run the full check and the device tests, then search the repo (ignoring case) for the old name.
  6. Build the release variant and test it on a device: export, import, and every widget tap, since R8 shrinking can break code that's reached by reflection.
- **Docs:** [App optimization (R8)](https://developer.android.com/topic/performance/app-optimization/enable-app-optimization) · [App signing](https://developer.android.com/studio/publish/app-signing) · [App bundles](https://developer.android.com/guide/app-bundle) · [bundletool](https://developer.android.com/tools/bundletool) · [Versioning](https://developer.android.com/studio/publish/versioning) · [Publish your app](https://developer.android.com/studio/publish)
- **Concepts:**
  - Building and testing a release build locally (R8 can break reflection-based code).
  - App signing by Google Play, upload keys, and keeping them safe.
  - Store listing, data-safety form, content rating, privacy policy (Dayline's answer: no data collected).
  - Internal testing track, then closed, then production.
- **Exercise:** build a signed release bundle of the capstone app with a throwaway key and install it on an emulator with `bundletool`. Don't upload it anywhere.
- **Check yourself:** what happens if you lose your upload key? Why test a release build before publishing?

---

## Capstone: a small app of your own

Build a habit tracker (or any small idea of yours) from an empty project, using what each lesson covered. Suggested milestones, each a branch you merge yourself:

1. Project scaffold, theme, one screen, the check command (Lessons 1–3, 17).
2. A list of habits and an add/edit screen (5–8).
3. A layout that works in landscape and on a tablet: rail instead of bottom bar, two panes on wide screens (9).
4. ViewModels, Room storage with one migration, settings in DataStore (10–12).
5. Tests for each layer, written first (13).
6. A daily reminder notification and a home screen shortcut (14).
7. A home screen widget: today's habits with a tap to tick one off (15).
8. Export to JSON and a privacy review of your own app, widget included (16).
9. A signed release build (18).

When you finish a milestone, review your own diff before merging: does it do what you meant, is every line needed, does a test fail when the code is wrong, and does it still work in landscape, dark mode and with a large font?

**Alongside the whole guide:** Google's free course [Android Basics with Compose](https://developer.android.com/courses/android-basics-compose/course) covers the same ground with its own small apps, if you want a second explanation of any topic.
