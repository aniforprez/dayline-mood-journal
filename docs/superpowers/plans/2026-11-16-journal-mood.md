# Journal + Mood Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** build an Android journal + mood tracker that replaces Writeaday, local-first and free.

**Architecture:** native Kotlin + Jetpack Compose, Room for storage, a repository over DAOs, one ViewModel per screen, and a single-activity nav host. The app has no Realm dependency. Writeaday data came in through a throwaway converter script outside the repo (Task 12) that turned a `.realm` file into a Dayline JSON backup, which the app then merges in.

**Tech stack:** Kotlin, Jetpack Compose (BOM), Navigation Compose, Room + KSP, Material 3, ViewModel + Coroutines/Flow, Jetpack DataStore (Preferences), androidx.biometric, AlarmManager (platform), kotlinx.serialization (JSON backup), ktlint + detekt + Android lint. Tests: JUnit, Robolectric, kotlinx-coroutines-test, Turbine, Compose UI test. Converter only (separate build): Realm Kotlin (Infomaniak fork) on the JVM.

**Spec:** `docs/superpowers/specs/2026-11-16-journal-mood-design.md`

## Global Constraints

- Package: `com.dayline.app`; app name **Dayline**.
- minSdk 26, compileSdk/targetSdk 37 (Android 17, stable since June 2026; above Play's current API 36 floor), JDK 17.
- Kotlin: latest stable (2.4.21 as of 2026-11), with the matching KSP, Compose compiler plugin, and the latest stable AGP that supports API 37. Keep Kotlin, AGP, and targetSdk current: when a new stable lands, bump in its own `chore:` commit with the full check passing. Nothing in the app may hold Kotlin back; anything that needs an older Kotlin lives outside the app build (see Task 12).
- No custom server, no app account, no ads, no subscription, no network calls from the app.
- Entry text is plain; no title, no rich text.
- Mood levels are `1..5`, rendered as 😞 😕 😐 🙂 🤩.
- Date/time are stored as `java.time.LocalDate` / `java.time.LocalTime` with TypeConverters; day boundaries use the system zone.
- Every task runs the full check before committing: `./gradlew ktlintCheck detekt lintDebug testDebugUnitTest`.
- Execution: subagent-driven, linear. One branch per task off `main`, a fresh subagent implements, a fresh reviewer approves, then merge. No worktrees.
- Settings have one owner: `SettingsStore` (DataStore). Nothing else persists settings.
- Data leaves the device only through the user's JSON export, Android's opt-in cloud backup (off by default; blocked until Task 17), or Android's phone-to-phone transfer (Android 12+).

## Spec Deviations

The plan departs from the spec in these places. The plan wins; update the spec when convenient.

- **Settings storage:** the spec lists a `settings` table. Settings live in DataStore instead (one small key-value record does not need a table, and keeping both would give two sources of truth).
- **Reminder scheduling:** the spec says "WorkManager with an exact daily alarm". WorkManager cannot fire at an exact time, so the reminder uses AlarmManager (`setExactAndAllowWhileIdle`), re-armed on each fire and after reboot. WorkManager is not used.
- **Clearing the day mood:** the spec's `day_moods.level` is nullable with "null = auto". Clearing deletes the row instead; `level` is non-null. A missing row means auto.
- **Day boundaries:** the spec says "explicit zone"; the plan uses the system zone at the moment of writing, and the stored `LocalDate` never changes afterwards.
- **App lock on return:** the spec only mentions the lock at start. The plan adds a "Re-lock after" setting: Immediately, 5 minutes (default), 15 minutes, or Only when the app restarts.
- **JSON import:** the spec says import "restores" the export file. Import merges into existing data instead. Duplicates are skipped, existing data wins on conflicts, and importing the same file twice changes nothing.
- **Writeaday import:** the spec has the app read the `.realm` file with the Realm SDK. The Realm Kotlin SDK stopped at 3.0.0 (Oct 2024, Kotlin 2.0.x), and the community forks reach Kotlin 2.2.x at most. So a separate converter (a throwaway Node script outside the repo, Task 12) reads the `.realm` file and writes a Dayline JSON backup, which the app merges in. The app stays on the latest Kotlin and ships no Realm native library.
- **Timelines:** the spec's Home shows today's mood and entries, and its Day timeline shows linked check-ins as their own items. Home and Day share one timeline, Home has no separate mood line, and a linked check-in appears only on its entry's card.
- **Open timeline, now node and order:** this replaces "oldest first only" and the mood row at the top of Home (Task 6's cards and Home mood row). The timeline is open: no cards, a line in a left gutter between the first and last nodes (check-in emoji and entry dots), nothing drawn for a single node. Home's "How are you feeling now?" faces are a "now" node at the end of Home's timeline (a ring on the line, with the question and five faces in a light border), not a row at the top; it never sets the day mood. A `timelineOrder` setting (`OLDEST_FIRST` default, `NEWEST_FIRST`) in `SettingsStore` applies to Home and Day; the now node is last when oldest first and first when newest first, and the order never changes which check-in is the latest. Home's header and week strip stay fixed while the timeline scrolls (they scroll with it on short screens, landscape and large fonts); Home opens at the now node. JSON format and DB schema are unchanged.
- **Home's strip is the current week, not the last seven days** (user, 2026-12-05). It runs from the first day of the week (the week start setting) and the days after today are disabled. See Task 14d.
- **No donations:** the spec mentions optional one-time donations and a Settings donate row. The app has neither (user, 2026-12-02).
- **Export destination:** the spec says the share sheet. Export uses the system "save to" picker (SAF `CreateDocument`), which reaches Drive, Files, and other providers without a `FileProvider`.

## Environment Setup (do this once, before Task 1)

The machine has nothing installed (macOS).

- [ ] Install JDK 17: `brew install --cask temurin@17`; set `JAVA_HOME` to the Temurin 17 path.
- [ ] Install Android Studio (stable) from developer.android.com.
- [ ] In Studio: SDK Platforms → Android 17 (API 37); SDK Tools → Android SDK Build-Tools 37 (latest), Platform-Tools, Android Emulator, Android SDK Command-line Tools.
- [ ] Accept licenses: `yes | ~/Library/Android/sdk/cmdline-tools/latest/bin/sdkmanager --licenses`.
- [ ] Create devices: an emulator on API 37 (Device Manager → Pixel 8) plus one on API 29, to cover the older lock authenticator path. A physical phone with USB debugging also works.
- [ ] Verify: `adb devices` lists the device and `java -version` reports 17. (`./gradlew --version` runs in Task 1, once the wrapper exists.)

## Review Focus

These are the conditions the spec implies but no single screen's happy path exercises. Each is pinned by a test in the task that owns the code.

- **Empty states:** a day with no entries and no check-ins renders a calm empty state, not a crash or a blank screen. *(Tasks 5, 6, 8, 9)*
- **Day boundary:** an entry written at 23:59 and one at 00:01 land on the correct `LocalDate`; a check-in's `date` matches its `time`; Home's "today" rolls over at midnight while the app is open. *(Tasks 2, 5)*
- **Auto day mood:** with no `day_moods` row, the effective mood is the latest check-in of the day; with a row, the explicit value wins; clearing (deleting the row) returns to auto. *(Task 3)*
- **One-to-one link:** linking a check-in to an entry that already has a different check-in removes the previous link (never two check-ins on one entry, never two entries on one check-in); deleting an entry unlinks its check-in. Enforced by a unique index, not only by repository code. *(Task 2)*
- **Import with odd data:** a backup or `.realm` row with a null/missing field or an unknown level imports without crashing and is skipped or defaulted, with the count shown to the user. *(Task 11 for JSON; the converter, Task 12, skips blank entries and reports what it skipped)*
- **Merge import:** importing into a non-empty database keeps everything already there. Duplicates are skipped and counted. Importing the same file twice adds nothing. *(Task 11)*
- **Lock:** enabling the lock never triggers the credential prompt on the settings screen, on a plain navigation, or on return from the app's own file pickers. It appears at cold start, and on return from the background once the "Re-lock after" period has passed. The lock cannot be enabled when the device has no screen lock. *(Task 16)*
- **Shortcut through the lock:** the app shortcut, the quick-settings tile, the widgets and the reminder's tap pass through the lock gate (when enabled) and then open their screen; the lock never swallows the deep link. *(Task 16)*
- **Export round-trip:** export → import on a clean database reproduces every entry, check-in, day mood, and link. *(Task 11)*
- **Reminder:** the reminder is re-armed after a device reboot and does not fire more than once per day. *(Task 10)*

---

### Task 1: Scaffold and tooling

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `.editorconfig`
- Create: `app/build.gradle.kts`, `app/proguard-rules.pro`, `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/java/com/dayline/app/MainActivity.kt`
- Create: `app/src/main/java/com/dayline/app/ui/theme/{Color,Theme,Type}.kt`
- Create: `app/src/main/java/com/dayline/app/ui/navigation/{Routes,NavGraph}.kt`
- Create: `app/src/main/res/values/{strings,themes}.xml`, `app/src/main/res/mipmap-*/ic_launcher.xml` (adaptive icon)
- Create: `.github/workflows/ci.yml`
- Modify: none

**Interfaces:**
- Produces: `Routes` with `HOME`, `CALENDAR`, `MOOD`, `SETTINGS`, `DAY`, `EDITOR`, `SEARCH`, `LOCK`, `IMPORT`, `EXPORT`, `ONBOARDING`; `NavGraph` composable; `DaylineTheme`.

- [ ] **Step 1: `git init` and add the tooling**

Create the Gradle project with Compose, Navigation, Room (KSP), Material 3, DataStore, androidx.biometric, kotlinx.serialization (plugin + JSON). Add test dependencies: JUnit, Robolectric, kotlinx-coroutines-test, Turbine, Compose UI test. Use the latest stable Kotlin, KSP, AGP, and Compose BOM per Global Constraints, declared in a version catalog (`gradle/libs.versions.toml`). Never add Realm to the app build. Add ktlint (`org.jlleitschuh.gradle.ktlint`), detekt (`io.gitlab.arturbosch.detekt`) with the compose ruleset, and Android lint config. Add `.editorconfig` (4-space indent, 120 col, trailing commas). Add a `ci.yml` that runs `./gradlew ktlintCheck detekt lintDebug testDebugUnitTest`.

- [ ] **Step 2: Skeleton app builds and runs**

`MainActivity` extends `FragmentActivity` (required by `BiometricPrompt` in Task 16), sets `DaylineTheme`, and hosts `NavGraph` with four empty destinations. `Routes` is defined. App installs on the emulator and shows an empty Today screen with the bottom nav.

- [ ] **Step 3: Verify the checks pass**

Run: `./gradlew ktlintCheck detekt lintDebug`
Expected: BUILD SUCCESSFUL (ktlint auto-format with `./gradlew ktlintFormat` if needed).

- [ ] **Step 4: Commit**

```bash
git add -A
git commit -m "chore: scaffold Dayline with Compose, Room, lint and detekt"
```

---

### Task 2: Data layer

**Files:**
- Create: `app/src/main/java/com/dayline/app/data/db/{EntryEntity,MoodCheckinEntity,DayMoodEntity}.kt`
- Create: `app/src/main/java/com/dayline/app/data/db/{EntryDao,MoodCheckinDao,DayMoodDao}.kt`
- Create: `app/src/main/java/com/dayline/app/data/db/{AppDatabase,Converters}.kt`
- Create: `app/src/main/java/com/dayline/app/data/JournalRepository.kt`
- Test: `app/src/test/java/com/dayline/app/data/db/*Test.kt`, `app/src/test/java/com/dayline/app/data/JournalRepositoryTest.kt`

**Interfaces:**
- Produces:
```kotlin
@Entity(tableName = "entries")
data class EntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val time: LocalTime,
    val text: String,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Entity(
    tableName = "mood_checkins",
    foreignKeys = [ForeignKey(
        entity = EntryEntity::class,
        parentColumns = ["id"],
        childColumns = ["entryId"],
        onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index(value = ["entryId"], unique = true)],  // one check-in per entry
)
data class MoodCheckinEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val time: LocalTime,
    val level: Int,            // 1..5
    val entryId: Long? = null,
)

@Entity(tableName = "day_moods", primaryKeys = ["date"])
data class DayMoodEntity(val date: LocalDate, val level: Int)  // no row = auto
```
- `JournalRepository` methods: `entriesFor(date): Flow<List<EntryEntity>>`, `checkinsFor(date): Flow<List<MoodCheckinEntity>>`, `allEntries(): Flow<List<EntryEntity>>`, `search(q): Flow<List<EntryEntity>>`, `addEntry(date, time, text, checkinId: Long? = null): Long`, `updateEntry(entry)`, `deleteEntry(entry)`, `addCheckin(date, time, level, entryId: Long? = null): Long`, `deleteCheckin(checkin)`, `setDayMood(date, level: Int)`, `clearDayMood(date)`, `link(entryId: Long, checkinId: Long?)`, `entryCount(): Int`, `checkinCount(): Int`, `entriesBetween(start, end): Flow<List<EntryEntity>>`, `checkinsBetween(start, end): Flow<List<MoodCheckinEntity>>`, `dayMood(date): Flow<DayMoodEntity?>`, `isEmpty(): Boolean`, `findEntry(date, time, text): EntryEntity?`, `findCheckin(date, time, level): MoodCheckinEntity?`, `inTransaction(block: suspend () -> T): T` (used by the merge import).
- Settings are not in Room; see `SettingsStore` (Task 4).

- [ ] **Step 1: Write the failing tests**

Room tests on an in-memory database, run under Robolectric (they live in `src/test`):
- Insert/read entry; `entriesFor(date)` returns only that date ordered by time.
- `search("move")` matches case-insensitively. (SQLite `LIKE` folds ASCII only; non-ASCII case-folding is out of scope and noted in a test comment.)
- `addCheckin` then `link(entryId, checkinId)` sets the link.
- Re-linking: link check-in A to entry 1, then check-in B to entry 1 → A is unlinked, B is linked. Link A to entry 2 after linking it to entry 1 → entry 1 has no check-in.
- Deleting an entry sets its check-in's `entryId` to null (the check-in survives).
- Day boundary: entries added for 23:59 on day N and 00:01 on day N+1 come back from `entriesFor` on the right dates.
- `setDayMood` then `clearDayMood` leaves no row.
- `entryCount`/`checkinCount` return totals.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest`
Expected: FAIL (entities/DAOs/repository do not exist).

- [ ] **Step 3: Implement the entities, DAOs, database, converters, repository**

Add `Converters` for `LocalDate`, `LocalTime`, `Instant`. `AppDatabase` includes the three entities and exposes the DAOs; foreign keys are enforced. `JournalRepository` wraps the DAOs; `link(entryId, checkinId)` clears any existing link on both sides before setting the new one, inside one transaction (the unique index is the backstop). Callers compute the `date` and `time` together from one `LocalDateTime.now()` in the system zone, so they cannot disagree.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: add Room entities, DAOs and JournalRepository"
```

---

### Task 3: Domain logic

**Files:**
- Create: `app/src/main/java/com/dayline/app/domain/MoodResolver.kt`
- Create: `app/src/main/java/com/dayline/app/domain/DayOverview.kt`
- Test: `app/src/test/java/com/dayline/app/domain/MoodResolverTest.kt`

**Interfaces:**
- Consumes: `MoodCheckinEntity`, `DayMoodEntity` from Task 2.
- Produces:
```kotlin
object MoodResolver {
    /** Explicit day mood wins; otherwise the latest check-in of the day. */
    fun resolveDayMood(checkins: List<MoodCheckinEntity>, dayMood: DayMoodEntity?): Int?
}

data class DayOverview(
    val date: LocalDate,
    val entryCount: Int,
    val moodLevel: Int?,      // effective day mood
    val isExplicit: Boolean,  // true when the user set it
)
```
- `DayOverviewBuilder.build(date, entries, checkins, dayMood): DayOverview` in the same file (used by Home, Calendar, Mood).

- [ ] **Step 1: Write the failing tests**

- No check-ins and no day mood → `null`.
- Two check-ins, no day mood → the latest one's level.
- Two check-ins and an explicit day mood → the explicit level, `isExplicit = true`.
- Explicit day mood cleared (row deleted, so `dayMood` is null) → falls back to latest, `isExplicit = false`.
- Two check-ins at the same time → the one with the higher `id` (written later) wins.
- `DayOverviewBuilder` counts entries and reports the effective mood.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest`
Expected: FAIL (no `MoodResolver`).

- [ ] **Step 3: Implement `MoodResolver` and `DayOverviewBuilder`**

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: resolve effective day mood and day overview"
```

---

### Task 4: Theme and navigation shell

**Files:**
- Modify: `app/src/main/java/com/dayline/app/ui/theme/Theme.kt`
- Modify: `app/src/main/java/com/dayline/app/ui/navigation/NavGraph.kt`
- Create: `app/src/main/java/com/dayline/app/ui/settings/SettingsStore.kt` (DataStore-backed; the only owner of settings)
- Create: `app/src/main/res/xml/{backup_rules,data_extraction_rules}.xml`
- Modify: `app/src/main/AndroidManifest.xml` (reference the backup rules)
- Test: `app/src/test/java/com/dayline/app/ui/settings/SettingsStoreTest.kt` (Robolectric)

**Interfaces:**
- Consumes: `Routes`, `DaylineTheme` from Task 1.
- Produces:
```kotlin
data class AppSettings(
    val reminderMinuteOfDay: Int? = null,  // null = off
    val lockEnabled: Boolean = false,
    val relockAfter: RelockAfter = RelockAfter.FIVE_MINUTES,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorTheme: ColorTheme = ColorTheme.WALLPAPER,
    val cloudBackupEnabled: Boolean = false,  // no effect until Task 17
    val onboardingDone: Boolean = false,
)

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class ColorTheme { WALLPAPER, DAYLINE }  // WALLPAPER = Material You, Android 12+

enum class RelockAfter(val minutes: Int?) {  // null = only on a cold start
    IMMEDIATELY(0), FIVE_MINUTES(5), FIFTEEN_MINUTES(15), APP_RESTART(null),
}
```
- `SettingsStore` with `settings(): Flow<AppSettings>`, `setThemeMode(value: ThemeMode)`, `setColorTheme(value: ColorTheme)`, `setCloudBackupEnabled(enabled: Boolean)`, `setReminderMinuteOfDay(minute: Int?)`, `setLockEnabled(enabled: Boolean)`, `setRelockAfter(value: RelockAfter)`, `setOnboardingDone()`. `MainActivity` collects the settings and passes `themeMode` and `colorTheme` into `DaylineTheme`, which wraps `NavGraph`.

- [ ] **Step 1: Write the failing test**

`SettingsStore` round-trips every `AppSettings` field through DataStore (Robolectric), including setting the reminder back to null. A fresh store returns the `AppSettings()` defaults. An unknown stored `relockAfter`, `themeMode` or `colorTheme` value falls back to its default. Theme resolution: every `ColorTheme` yields a light and a dark scheme, `WALLPAPER` falls back to Dayline below API 31, and each `ThemeMode` resolves to the right light/dark choice. The Dayline schemes' text/background pairs meet a 4.5:1 contrast ratio.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest`
Expected: FAIL.

- [ ] **Step 3: Implement theme and settings store**

`DaylineTheme(themeMode, colorTheme)` uses Material You dynamic color for `WALLPAPER` on API 31+ and the Dayline schemes otherwise. Both Dayline schemes are complete (backgrounds and surfaces too), as a stand-in until a proper palette is designed. Adding a theme means one new `ColorTheme` entry plus its light and dark schemes. `NavGraph` wires the four tabs plus the day/editor/search/lock/import/export routes. `SettingsStore` is injected via a simple `ServiceLocator` (`DaylineApp`). `backup_rules.xml` (API ≤30) and `data_extraction_rules.xml` (API 31+) exclude everything from cloud backup. Phone-to-phone transfer includes the Room database and DataStore files on Android 12+, and stays blocked on older versions. Task 17 adds opt-in cloud backup.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: add theme, settings store and navigation shell"
```

---

### Task 5: Home — week strip and today feed

**Files:**
- Create: `app/src/main/java/com/dayline/app/ui/home/{HomeViewModel,HomeScreen,WeekStrip}.kt`
- Test: `app/src/test/java/com/dayline/app/ui/home/HomeViewModelTest.kt`
- Test: `app/src/androidTest/java/com/dayline/app/ui/home/HomeScreenTest.kt`

**Interfaces:**
- Consumes: `JournalRepository` (Task 2), `DayOverviewBuilder` (Task 3), `Routes` (Task 1).
- Produces: `HomeViewModel` with `state: StateFlow<HomeUi>`; `data class HomeUi(val week: List<DayOverview>, val todayEntries: List<EntryEntity>, val todayMood: Int?, val todayMoodIsExplicit: Boolean, val todayDate: LocalDate)`; `HomeViewModel.checkIn(level: Int)` and `undoCheckIn(id: Long)`; `WeekStrip` composable taking `week: List<DayOverview>` and `onDayClick: (LocalDate) -> Unit`.

- [ ] **Step 1: Write the failing tests**

ViewModel: given a repository with entries/check-ins across the last 7 days, `state.week` has 7 `DayOverview`s ending today, pips reflect entry counts, and the effective mood is correct. With an injected `Clock`, advancing past midnight moves `todayDate` and the strip forward by one day without recreating the ViewModel. An empty repository yields an empty-state `HomeUi`. A mood tap adds a check-in with the clock's date and time (both from one reading) and never writes `day_moods`; Undo deletes exactly that check-in; a tap while the day mood is explicit leaves the day's mood unchanged. UI test: the strip shows 7 days; tapping a day emits the date; the empty state renders with no data; tapping a mood shows the confirmation with Undo, and no emoji stays selected; the + button shows on the four tabs only and opens the editor.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: FAIL.

- [ ] **Step 3: Implement `HomeViewModel`, `WeekStrip`, `HomeScreen`**

Week strip cells: weekday letter, mood emoji, entry pips (one per entry, capped at three, empty days show a faint pip). Below: the day's mood ("Today: 😐 · set by you" or "Today: 🤩 · latest check-in"; tapping opens the Day screen), then a "How are you feeling now?" row of five emoji that each add a check-in for the current time, confirmed with "Checked in 🤩 at 20:00" and Undo. The row never shows a selection. Then today's entries. Empty state when there are no entries. The bottom bar has a notched center + button (two tabs on each side) that opens the editor; it shows on the four tab screens only. On Home it starts an entry for today. `HomeViewModel` takes a `java.time.Clock` and re-derives "today" when the date changes (a ticker that wakes at the next midnight, plus a check on resume).

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: home screen with week strip and today feed"
```

---

### Task 6: Day timeline and editor

**Files:**
- Create: `app/src/main/java/com/dayline/app/ui/day/{DayViewModel,DayScreen,Timeline}.kt`
- Create: `app/src/main/java/com/dayline/app/ui/editor/{EditorViewModel,EditorScreen}.kt`
- Test: `app/src/test/java/com/dayline/app/ui/day/DayViewModelTest.kt`, `app/src/test/java/com/dayline/app/ui/editor/EditorViewModelTest.kt`
- Test: `app/src/androidTest/java/com/dayline/app/ui/day/DayScreenTest.kt`

**Interfaces:**
- Consumes: `JournalRepository`, `MoodResolver` (Tasks 2–3).
- Produces:
```kotlin
data class DayUi(
    val date: LocalDate,
    val dayMood: Int?,
    val isExplicit: Boolean,
    val items: List<DayItem>,   // sealed: MoodCheckinItem(level, time, linkedEntryId) | EntryItem(entry, moodLevel)
)
class DayViewModel(repository, date): StateFlow<DayUi>; fun setDayMood(level: Int); fun clearDayMood(); fun deleteEntry(id); fun deleteCheckin(id)
class EditorViewModel(repository): fun load(entryId: Long); fun save(date, time, text, checkinId: Long?); fun attachCheckin(entryId, checkinId)
```

- [ ] **Step 1: Write the failing tests**

Timeline builder: merges check-ins and entries into one chronological list (ties in a stable order); linked entries carry the check-in level and the linked check-in has no row. Home shows it too. Delete and Undo of an entry or check-in restore the row, its ID and its link. Repository: linking to a missing check-in throws and keeps the existing link; `updateEntry` bumps `updatedAt`. `setDayMood` writes `day_moods`; `clearDayMood()` deletes the row. EditorViewModel: `save` inserts and links; `attachCheckin` enforces one-to-one; changing an existing entry's date moves its linked check-in to the same date (time unchanged). DayViewModel on an empty day yields `items = []` and the UI test shows the empty state.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest`
Expected: FAIL.

- [ ] **Step 3: Implement the day screen and editor**

Timeline (shared by Home and Day, oldest first): unlinked check-ins are small rows (emoji, time) and entries are cards (time, text), interleaved by time. A linked check-in shows as the emoji on its entry's card and has no row of its own. Long-press on either offers delete, immediate with Undo that also restores the link; deleting an entry keeps its check-in, which then shows as a row. Tapping an entry opens it in the editor. Home drops the "Today: 😐 · set by you / latest check-in" line and shows today's timeline instead of entries only, with the empty state only when there are no check-ins or entries. When the day mood is explicit, Home's confirmation adds "today stays 😐".

Day: a day-mood card (effective emoji, "auto · from last check-in" or "set for the day", tappable to override or clear) above the timeline. The day screen can also add a check-in with a chosen time, so past days can be backfilled. Editor: date/time, plain text, mood row (attach an existing check-in or add a new one), and a Save button. Leaving with unsaved changes asks before discarding. Unsaved text survives rotation and process death. A blank entry can't be saved, and future dates or times aren't allowed. Empty day state.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: day timeline with day mood and entry editor"
```

---

### Task 7: Calendar

**Files:**
- Create: `app/src/main/java/com/dayline/app/ui/calendar/{CalendarViewModel,CalendarScreen}.kt`
- Test: `app/src/test/java/com/dayline/app/ui/calendar/CalendarViewModelTest.kt`
- Test: `app/src/androidTest/java/com/dayline/app/ui/calendar/CalendarScreenTest.kt`

**Interfaces:**
- Consumes: `JournalRepository.entriesBetween/checkinsBetween`, `DayOverviewBuilder`.
- Produces: `CalendarUi(month: YearMonth, weeks: List<List<DayOverview?>>, selected: LocalDate?, selectedEntries: List<EntryEntity>)`; `CalendarViewModel.setMonth(YearMonth)`, `select(date)`.

- [ ] **Step 1: Write the failing tests**

Builds a month grid (nulls for days outside the month); a day with 2 entries shows 2 pips and its emoji; selecting a day emits its entries.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: FAIL.

- [ ] **Step 3: Implement the calendar**

Month pager (`‹ November 2026 ›`), 7-column grid, each cell shows the date number, a small mood emoji, and entry pips. Below: the selected day's entries. Tapping an empty day opens the editor for that date (backfill). The bar's + button uses the selected day here. Tapping a day with entries opens the day screen.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: calendar month grid with pips, mood and backfill"
```

---

### Task 8: Mood screen

**Files:**
- Create: `app/src/main/java/com/dayline/app/ui/mood/{MoodViewModel,MoodScreen,TrendLine}.kt`
- Test: `app/src/test/java/com/dayline/app/ui/mood/MoodViewModelTest.kt`
- Test: `app/src/androidTest/java/com/dayline/app/ui/mood/MoodScreenTest.kt`

**Interfaces:**
- Consumes: `JournalRepository`, `MoodResolver`.
- Produces: `MoodUi(month: YearMonth, days: List<Pair<LocalDate, Int?>>, selected: LocalDate?, trend: List<Int?>)`; `TrendLine` composable taking `levels: List<Int?>`.

- [ ] **Step 1: Write the failing tests**

`days` maps each date of the month to its effective mood (null when none); `trend` is the ordered list of levels for the month; a month with no data yields all nulls without crashing.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: FAIL.

- [ ] **Step 3: Implement the mood screen**

Emoji month grid (each day its emoji, empty days blank), selected day detail, trend line (SVG/Canvas) for the visible month, pager. No averages.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: mood emoji grid with month trend line"
```

---

### Task 9: Search

**Files:**
- Create: `app/src/main/java/com/dayline/app/ui/search/{SearchViewModel,SearchScreen}.kt`
- Test: `app/src/test/java/com/dayline/app/ui/search/SearchViewModelTest.kt`
- Test: `app/src/androidTest/java/com/dayline/app/ui/search/SearchScreenTest.kt`

**Interfaces:**
- Consumes: `JournalRepository.search`.
- Produces: `SearchUi(query: String, results: List<EntryEntity>)`.

- [ ] **Step 1: Write the failing tests**

Empty query → empty results; query "move" → matching entries newest first; no match → empty state.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: FAIL.

- [ ] **Step 3: Implement search**

One text field, results with date, time, and mood emoji; tapping a result opens the day screen.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: search across entries"
```

---

### Task 9a: Style pass

Added 2026-11-27 from the user's review of `.superpowers/mockups/style-pass.html` and `style-directions.html`. Directions A, B and C are all approved, combined. Fonts are deferred (possibly a later setting).

**Files:** `ui/theme/` (spacing and type tokens, mood colours), `ui/day/Timeline.kt`, `ui/home/{HomeScreen,NowPrompt,WeekStrip}.kt`, `ui/day/DayScreen.kt`, `ui/search/SearchScreen.kt`, `ui/navigation/NotchedBottomBar.kt`, plus their tests.

- [ ] **Step 1: Write the failing tests**

- **Tokens:**
  - Spacing comes only from the 4, 8, 16, 24 and 32 dp steps.
  - Type: tab title 28, screen title 22, entry text 16 on a 24 line, section label 14 medium, time 13 medium and muted.
  - Five mood colours, each with a strong and a soft variant, defined in light and dark. Text and faces on the soft variants meet contrast (extend the existing contrast test).
- **Date-led headers (B):**
  - Today: a big day number with the weekday and month beside it. Search sits on the right of that header row.
  - Day: a slim back bar above the same date header.
  - Both still fit at 320 dp and font scale 2. The header scrolls with the list there, as it does now.
- **Mood colours (A):**
  - Check-in nodes are soft discs with the face inside.
  - An entry's dot takes its linked mood's strong colour; no mood keeps `primary`.
  - Today's cell in the week strip and Day's mood row are tinted with the day mood.
  - The now prompt's faces sit on soft discs.
  - Calendar shows no mood (see Task 9b).
- **Entry cards (C):**
  - Entries sit in borderless tinted blocks with 16 dp corners on the timeline. With a linked mood, the block takes that mood's soft tint; otherwise a neutral tint.
  - Check-ins stay small rows.
  - The time sits 4 dp above the text.
- **Now prompt:** its border box is exactly as wide as the entry cards (same start and end edges). Test this with bounds.
- **Day:**
  - The mood card and the separate "Add check-in" button become one mood row with "Change" and "Check in" chips.
  - The counts line moves into the mood row's caption.
- **Search:**
  - The field is a filled pill, 4 dp after the 48 dp back target.
  - Results are grouped under a day heading, in the timeline style.
  - Matched words are highlighted, using the same normalization as the query: highlight the original text's ranges, mapped from `searchText` matches.
- **Bottom bar:** keep the current notched shape and icons. If any label would not fit on one line in its slot at the current width and font scale, only the selected tab shows its label. TalkBack always reads every tab's name. Test at 320 dp and font scale 2, and at 411 dp and font scale 1.

- [ ] **Step 2: Implement.** Light and dark screenshots of Today, Day, Search and the bar go on a local page next to the mockups.

- [ ] **Step 3: Commit** `feat: style pass with mood colours, date headers and entry cards`

---

### Task 9b: Mood and Calendar redesign

Added 2026-11-27 from `.superpowers/mockups/mood-redesign.html` and `calendar-redesign.html`, built in Task 9a's style. This replaces Task 8's month grid on Mood.

- [ ] **Step 1: Write the failing tests**

- **Both screens:**
  - Shared tab header: a 28 title, then a Week / Month / Year switch, then the period label with ‹ › on the right.
  - Paging never goes into the future, and quick taps step from the requested period.
  - Weeks start on the locale's first day of the week.
- **Year layout:** two weeks per row (14 squares with a gap between the weeks), with a month name on rows where a month starts. All squares fit at 320 dp. Tapping a square opens that day.
- **Mood:**
  - The month calendar grid is removed.
  - Days recorded ("N of M") and the current run of days in a row.
  - Mood mix: days per day-mood level, as counts, never averages.
  - Week and Month: a trend line that breaks at days with no mood, coloured with the Task 9a mood colours.
  - Year: year in pixels, coloured by day mood.
  - Tapping a point opens that day.
  - Fix the flaky `MoodScreenTest.theDetailShowsTheDaysMoodHowItWasSetAndItsCheckins`, or delete it if its screen goes away.
- **Calendar (the journal view, no mood emoji or colours):**
  - Days written ("N of M") and the entry count.
  - Week: a list of the seven days with their entries' times and first lines.
  - Month: the current grid with entry pips only, and the selected day's timeline below it.
  - Year: squares shaded by the number of entries (0, 1, 2, 3+).
  - Open: whether the Calendar timeline still shows check-ins. The user decides from the implementation screenshots, so build it showing them and keep it one switch to change.
- **Timeline pips (added 2026-11-28, replaces Task 9a's dot rule):** an entry's dot on the shared timeline (Home, Day and Calendar) is always one neutral colour, `onSurfaceVariant`, in light and dark. It no longer takes its linked mood's strong colour or `primary`. The dot stays distinct from the line (`outline`). Entry cards keep their mood tint, and check-in discs keep their soft colours.
- The single range query per period, `BUTTON_PROTRUSION`, 320 dp at font scale 2, and landscape.

- [ ] **Step 2: Implement.** Screenshots go on local pages.

- [ ] **Step 3: Commit** `feat: mood and calendar periods with year view`

---

### Task 9c: Entry drawer and motion

Added 2026-11-27. The entry drawer was added on 2026-11-28 at the user's request.

- [ ] **Step 1: Write the failing tests**

- **Entry drawer:**
  - The editor becomes a drawer (bottom sheet) over the current screen instead of its own full-screen route. It opens for new entries (the + button, deep links over Home) and for existing ones (tapping an entry on Home, Day, Calendar or Search).
  - It's built in-layout, with a scrim plus a draggable panel inside the same `SharedTransitionLayout` as the NavHost, not `ModalBottomSheet` (a separate window).
  - It fits its content above the keyboard and can be dragged to full height.
  - Dragging it down, tapping the scrim or pressing Back closes it. With unsaved changes, each one asks before discarding.
  - The open state survives rotation and process death. Content behind the scrim is hidden from TalkBack.
  - `EditorViewModel` is unchanged. Only the container changes.
- **Mood flies to the timeline:** tapping a face in Home's now prompt animates that face from the prompt into the new check-in's node on the timeline. Use the face's bounds to the node's bounds in an overlay.
- **Entry text morphs into the timeline (replaced by Task 9d, 2026-12-02):** saving from the drawer plays a shared-element transition (`sharedBounds` keyed by entry id). The drawer's text container morphs into that entry's card on the screen underneath (Home, Day or Calendar). If the entry isn't on that screen, the drawer just slides away.
- **Device feedback (2026-11-28, from the user's phone):**
  - **Drawer motion:** the drawer slides up from the bottom to open, and slides down out of the screen to close. It never fades, though the scrim behind it may.
  - **Drawer component:** the drawer is Material 3's `ModalBottomSheet`, with its own drag handle, heights, scrim, Back and keyboard handling, replacing the custom in-layout drawer. Unsaved text vetoes hiding (`confirmValueChange`) and asks first. The save flight is drawn in a layer above the sheet's window.
  - **Mood flight:** check-ins must visibly fly into the timeline. Timeline items animate in, out and into place: a new row grows in and the rows below and the prompt slide, instead of jumping.
  - **Entry morph (replaced by Task 9d, 2026-12-02):** saved entry text must visibly travel into its card. Save hides the keyboard first, then the text container animates its bounds, corners and colour to the card's position while the drawer slides down.
  - **Delete confirmation:** pressing and holding an entry or a check-in asks for confirmation in a dialog (Delete / Cancel) instead of showing a dropdown menu.
  - **Delete transition:** a deleted item animates out (it fades and collapses while the rows below slide up), and Undo animates it back in.
  - **Page transitions:** they're fast slides, never slow fades.
    - Switching tabs slides by the tabs' order in the bar: picking a tab to the right of the current one slides the new page in from the right, and picking one to the left slides it in from the left.
    - Day and Search slide in from the right, and slide back out to the right on Back.
  - **Verification:** every motion is checked on a device or emulator from screen-recording frames, not only by tests.
- **Both:**
  - Respect the system "remove animations" setting (animator duration scale 0): no motion, same end state.
  - Nothing blocks input or delays the data write. The write happens first and the animation only decorates it.
  - Short durations (about 300–450 ms) with standard easing.
- **Tests:** the end state is identical with animations off (`mainClock.autoAdvance`), the flown face lands on the new node, and the morph runs only when the entry is present.

- [ ] **Step 2: Implement.** Record a short screen capture of each motion for the user (adb `screenrecord`, kept locally).

- [ ] **Step 3: Commit** `feat: mood check-in and entry save transitions`

---

### Task 9d: Simple save

Added 2026-12-02, at the user's request. It replaces 9c's entry morph.

- **Rule:** save writes the entry, the keyboard hides, the drawer slides down, and the entry appears in the timeline through the list's own item animation (fade in, rows slide). Nothing flies from the drawer.
- The mood face flight and the keyboard-first drawer close stay as they are.
- **Tests:** `SimpleSaveNavTest` runs the real editor and the real graph over an in-memory database: editing an entry and creating one (animations on and off) never show a flying box, and the list shows the new text.
- **Commit** `refactor: replace the entry save morph with the list's item animation`

---

### Task 9e: Navigation and settings polish

Added 2026-12-02, at the user's request.

- Page and tab slides are 150 ms (replaced by 150 ms fades in Task 9f).
- A Back swipe uses the same motion as a Back press (no scale).
- Theme, color theme and timeline order are dropdowns.
- The Calendar's selected day slides by date direction (a fade since Task 9f), and its block is at least the viewport space left below the header, stats and grid (and the list's spacing and bottom padding), measured, so a short or empty day fills the screen and the list cannot scroll, and a long day scrolls only to its last row (changed 2026-12-05, user: it was a whole viewport, which let everything scroll off the top; switching to a shorter day now eases the height change and the scroll settles at a valid place).

---

### Task 9f: Floating undo bars and page fades

Added 2026-12-05, at the user's request.

- The undo and confirmation bars on Home and Calendar float over the content, above the + button and the bar; they never change the list's size or scroll.
- A new delete replaces the bar on screen at once and commits the older deletion, so only the newest can be undone. The bar is Short.
- Every page change is a plain 150 ms fade, with no slide (a Back swipe too). The Calendar's selected day fades at 150 ms the same way. (100 ms read as an instant change on the user's phone, 2026-12-05.)

---

### Task 9g: Editor drawer polish

Added 2026-12-05, at the user's request.

- **Date and time:** the two buttons show just the value (no "Date:" or "Time:"), in 16 sp `titleMedium` on one line (ellipsis, never wrapped). Each button keeps "Date: …" / "Time: …" as its accessible name for TalkBack.
- **No autofocus:** the drawer opens with no field focused and no keyboard; the user taps the text field to type. This replaces any earlier behavior where the drawer focused the text field once settled (2026-12-05). The keyboard-first close still applies once the user has tapped into the field. Search's autofocus is unchanged.
- **Settings dropdowns:** the menu opens 16 dp in, so its left edge lines up with the row's text, just below the row. The row shows a ▾ arrow at its end.
- **Commit** `fix: bare editor date and time, no editor autofocus, inset settings menus`

---

### Task 10: Settings, theme and reminder

**Files:**
- Create: `app/src/main/java/com/dayline/app/ui/settings/{SettingsViewModel,SettingsScreen}.kt`
- Create: `app/src/main/java/com/dayline/app/reminder/{ReminderScheduler,ReminderReceiver,ReminderBootReceiver}.kt`
- Modify: `app/src/main/AndroidManifest.xml` (receivers; `USE_EXACT_ALARM`, `SCHEDULE_EXACT_ALARM` with `maxSdkVersion="32"`, `RECEIVE_BOOT_COMPLETED`, `POST_NOTIFICATIONS`)
- Test: `app/src/test/java/com/dayline/app/ui/settings/SettingsViewModelTest.kt`, `app/src/test/java/com/dayline/app/reminder/ReminderSchedulerTest.kt` (Robolectric `ShadowAlarmManager`)

**Interfaces:**
- Consumes: `SettingsStore` (Task 4), `JournalRepository`.
- Produces: `ReminderScheduler.schedule(minuteOfDay: Int?)`, `ReminderScheduler.cancel()`; `SettingsViewModel` exposing `state` and `setReminder(minute: Int?)`, `setThemeMode(value)`, `setColorTheme(value)`, `setTimelineOrder(value)`, `export()`, `openImport()`. (`setLockEnabled` and `setRelockAfter` come with the app lock task.)

- [ ] **Step 1: Write the failing tests**

- `ReminderScheduler.schedule(21*60)` stores the value and sets one alarm for the next 21:00 (today if still ahead, else tomorrow); `cancel()` clears both.
- The receiver posts a notification and arms exactly one alarm for the next day.
- Once per day: firing the receiver twice for the same date posts one notification (the last-fired date is recorded). Rescheduling replaces the alarm (same `PendingIntent` request code) rather than adding a second.
- The boot receiver re-arms from the stored value, and does nothing when the reminder is off.
- When exact alarms are unavailable, the scheduler falls back to an inexact alarm and still arms.
- SettingsViewModel round-trips reminder, theme mode and color theme. The color theme options leave out Wallpaper below API 31.
- Timeline order selector (Oldest first, Newest first): `SettingsViewModel` round-trips `timelineOrder` through `SettingsStore.setTimelineOrder` (the store, Home and Day already use it, from Task 6); the selector sits next to the theme options.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest`
Expected: FAIL.

- [ ] **Step 3: Implement settings and reminder**

Settings rows: daily reminder time (time picker), theme mode, color theme (the selector lists the `ColorTheme` entries), import, export, version. No donate row (user, 2026-12-02). The app never mentions Writeaday or the converter (user, 2026-12-02). Reminder via AlarmManager `setExactAndAllowWhileIdle`, one alarm at a time, re-armed by `ReminderReceiver` after each fire; `ReminderBootReceiver` (`BOOT_COMPLETED`) re-arms after reboot. A reminder app qualifies for `USE_EXACT_ALARM` on API 33+; on API 31–32 declare `SCHEDULE_EXACT_ALARM` and check `canScheduleExactAlarms()`, falling back to `setAndAllowWhileIdle` when it is denied. Notification permission requested on API 33+ when the user turns the reminder on. Tapping the notification opens the editor for today (the app lock task later routes it through the lock gate). No WorkManager.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: settings, theme switching and daily reminder"
```

---

### Task 11: Backup — export and import JSON

**Files:**
- Create: `app/src/main/java/com/dayline/app/data/backup/{BackupFormat,JournalExporter,JsonImporter}.kt`
- Create: `app/src/main/java/com/dayline/app/data/backup/BackupFiles.kt`, `app/src/main/java/com/dayline/app/ui/settings/{ImportDialog,ImportViewModel}.kt` (export and import run from Settings itself, with no separate screens: the `import` and `export` routes are gone)
- Test: `app/src/test/java/com/dayline/app/data/backup/RoundTripTest.kt`

**Interfaces:**
- Consumes: `JournalRepository`.
- Produces:
```kotlin
data class Backup(val version: Int, val entries: List<BackupEntry>, val checkins: List<BackupCheckin>, val dayMoods: List<BackupDayMood>)
object JournalExporter { fun export(repository): String /* JSON */ }
object JsonImporter { fun parse(json: String): Backup; suspend fun import(repository, backup): ImportResult }
data class ImportResult(
    val entries: Int, val checkins: Int, val dayMoods: Int,  // newly added
    val duplicates: Int,                                      // already present, skipped
    val skipped: Int,                                         // invalid rows
)
```
- File fields (version 1). Every row field but `version` may be missing; a row that can't be used is skipped and counted. `searchText` is never in the file.
```json
{
  "version": 1,
  "entries":  [{ "id": 1, "date": "2019-11-18", "time": "00:21:07", "text": "…",
                 "createdAt": "2019-11-17T18:51:07.765Z", "updatedAt": "2019-11-17T18:51:07.765Z" }],
  "checkins": [{ "id": 1, "date": "2019-11-18", "time": "21:00:00", "level": 3, "entryId": 1 }],
  "dayMoods": [{ "date": "2019-11-18", "level": 3 }]
}
```
  `date` is an ISO `LocalDate`. `time` is an ISO `LocalTime`: the app writes the full precision it stores (`11:26:14.610088`), so a re-import matches exactly, and it reads `HH:mm`, `HH:mm:ss` and fractions. `createdAt`/`updatedAt` are ISO instants (`Z` or an offset). `level` is 1..5. `entryId` is nullable. IDs are file-local.
- Serialization: kotlinx.serialization, with `ignoreUnknownKeys = true`. Dates and times are ISO-8601 strings. `version = 1`. This format is the contract with the Writeaday converter (Task 12). A sample file lives at `app/src/test/resources/backup-v1-sample.json` and is the shared fixture.
- Import semantics are a merge. It never deletes or overwrites existing data. It all runs in one `inTransaction` block, so a failure writes nothing.
  - **Entries:** a duplicate is an existing entry with the same `date`, `time` and exact `text`. Duplicates are skipped, but their file ID is mapped to the existing entry's ID. Every other entry is inserted with a new ID.
  - **Check-ins:** a duplicate is an existing check-in with the same `date`, `time` and `level`. Duplicates are skipped and mapped, the same as entries. Every other check-in is inserted with a new ID.
  - **Links:** each link is rewritten through the old→new ID maps. If either side already has a different link in the database, the existing link wins and the file's link is dropped.
  - **Day moods:** a file day mood is added only where the database has no row for that date. The existing row wins.
  - The confirm dialog shows the counts before anything is written. For example: "Add 812 entries, 640 check-ins, 30 day moods · 12 already here · 2 invalid".

- [ ] **Step 1: Write the failing tests**

- Round-trip: seed a repository with entries, check-ins, a link, and a day mood; export to JSON; create a clean repository; import; assert counts and that the link and day mood survived.
- Merge: import into a repository that already holds some of the same entries, plus different ones. Existing rows are untouched, new rows are added, and `duplicates` counts the overlap.
- Idempotent: importing the same file twice → the second import adds 0 rows and reports everything as duplicates.
- Conflicts: a file day mood for a date that already has one → the existing value stays. A file link onto an entry that already has a check-in → the existing link stays.
- Malformed JSON → `parse` throws a typed exception that the ViewModel turns into an error message (not a crash).
- Odd data: a check-in with level 0 or 7, an entry missing `text`, and a check-in linking to an entry ID not in the file → the bad rows are counted in `skipped`, a dangling link becomes unlinked, and the rest import.
- A newer `version` than the app knows → a clear "update the app" error, nothing written.
- A failure mid-import (forced in the test) leaves the database exactly as it was.
- The shared fixture `backup-v1-sample.json` parses and imports.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest`
Expected: FAIL.

- [ ] **Step 3: Implement export and JSON import**

Export writes one JSON file (version, entries, checkins, dayMoods) through SAF `ActivityResultContracts.CreateDocument("application/json")`, named `dayline-backup-YYYY-MM-DD.json`. No `FileProvider` is needed. Import picks the file with `OpenDocument`, parses it, and runs a dry-run merge to compute the counts. It confirms with the user, then writes in a transaction. The app lock task later calls `AppLockManager.expectExternalActivity()` right before both pickers.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: JSON export and import with round-trip"
```

---

### Task 12: Writeaday converter (done outside the repo)

Done on 2026-12-05 as a throwaway Node script (`realm` 20.2.0) in `~/Code/writeaday-converter`, outside this repo. It wrote `dayline-import.json` in Task 11's format (`version = 1`): 3858 entries (3820 written plus 38 days of five-minute-exercise answers folded into one entry each), 0 check-ins (Writeaday has no timed check-ins), and 2245 day moods, from 2019-11-18 to 2026-11-30. It skipped 2 entries with blank text. The app never mentions Writeaday or the converter.

Verified on 2026-12-05 (user's request: check only that the JSON matches the expected shape):
- Structure: the top-level keys, the field set of every row, and the types and formats. `date` is an ISO date, `time` is `HH:mm:ss`, and `createdAt`/`updatedAt` are ISO instants with `Z`. Every level is 1..5, every entry ID is unique, and the file has no duplicate rows. No problems.
- The app's own `JsonImporter`, run on the file against an in-memory database in a local test that was never committed: the dry run and the real import both add 3858 entries and 2245 day moods with 0 skipped, the dry run writes nothing, re-importing adds 0 (6103 already here), and re-exporting gives the same counts.

There's no converter code, CI job or `tools/` folder in this repo.

---

### Task 13: Reminder notification actions

Added 2026-11-28 at the user's request; renumbered from 14 on 2026-12-05, when the app lock moved to Task 16. Builds on the reminder (Task 10).

**Files:**
- Create: `app/src/main/java/com/dayline/app/reminder/{ReminderActions,QuickReplyReceiver}.kt`
- Create: `app/src/main/java/com/dayline/app/ui/quickmood/{QuickMoodActivity,QuickMoodSheet}.kt`
- Modify: `reminder/ReminderReceiver.kt` (add the actions), `AndroidManifest.xml` (receiver, activity)
- Test: `app/src/test/java/com/dayline/app/reminder/QuickReplyReceiverTest.kt`, `app/src/androidTest/java/com/dayline/app/ui/quickmood/QuickMoodSheetTest.kt`

**Interfaces:**
- Consumes: `JournalRepository.addEntry` and `addCheckin`, an injected `Clock`, `SettingsStore`.
- Produces: `ReminderActions.build(context): List<NotificationCompat.Action>`; `QuickMoodActivity`, reused by Task 15's widgets.
- The app has no lock yet (Task 16 adds it). Nothing here may assume one.

- [ ] **Step 1: Write the failing tests**

- **Inline reply ("Write"):**
  - The reminder notification has a "Write" action with a `RemoteInput`. A reply saves one entry for today, using the clock's date and time from one reading, with no check-in.
  - Afterwards the notification updates to "Saved" and is then dismissed.
  - A blank or whitespace-only reply saves nothing and leaves the notification as it was.
  - Two replies to the same notification save two entries. The receiver never saves the same reply twice.
  - The reply text never appears in the notification, and nor does any entry text.
- **Mood ("How are you feeling?"):**
  - A second action opens `QuickMoodActivity`. It is a small dialog-styled sheet with the five faces and nothing from the journal.
  - Tapping a face adds a check-in for now, like Home's now prompt. It never sets the day mood. The sheet closes with "Checked in 🙂 at 20:00".
  - Back or a tap outside closes it without writing.
- **Privacy:**
  - Neither action opens the app. Both only write, and show no journal data. (When Task 16 adds the app lock, they stay outside it.)
  - On API 31+ both actions use `setAuthenticationRequired(true)`, so the phone must be unlocked to use them from the lock screen.
  - Tapping the notification body still opens the editor for today (Task 10). Task 16 later routes it through the lock gate.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: FAIL.

- [ ] **Step 3: Implement.** The reply runs in a `BroadcastReceiver` with `goAsync()`, so the write finishes before the receiver returns. The mood action's `PendingIntent` is immutable. The reply's must be mutable for `RemoteInput`, with an explicit component. All strings go in `strings.xml`. Screenshots: the notification expanded with both actions, the inline reply field, and the mood sheet in light and dark.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit** `feat: write and mood actions on the reminder`

---

### Task 14: Shortcut, tile and onboarding

Renumbered from 16 on 2026-12-05: the user moved quick entry before the widgets. This task now creates the deep links and their handling in `MainActivity`, which the widgets reuse. There is no lock yet; Task 16 puts every deep link behind it.

**Files:**
- Create: `app/src/main/java/com/dayline/app/shortcut/{DeepLinks,DaylineShortcuts,DaylineTileService}.kt`
- Create: `app/src/main/res/xml/shortcuts.xml`
- Create: `app/src/main/java/com/dayline/app/ui/onboarding/{OnboardingScreen,OnboardingViewModel}.kt`
- Modify: `MainActivity.kt` (handle deep links in `onCreate` and `onNewIntent`), `app/src/main/AndroidManifest.xml` (shortcuts meta-data, deep-link intent filter, `TileService` with `BIND_QUICK_SETTINGS_TILE`)
- Test: `app/src/test/java/com/dayline/app/ui/onboarding/OnboardingViewModelTest.kt`, `app/src/test/java/com/dayline/app/shortcut/DeepLinksTest.kt`
- Test: `app/src/androidTest/java/com/dayline/app/shortcut/NewEntryDeepLinkTest.kt`

**Interfaces:**
- Consumes: `Routes`, `JsonImporter` and the Settings import flow (Task 11), `SettingsStore`.
- Produces: `DeepLinks.newEntryIntent(context)`, `dayIntent(context, date)`, `entryIntent(context, id)`, `homeIntent(context)` and `DeepLinks.parse(intent): Route?`; a static app shortcut "New entry" and a `DaylineTileService`, both firing `DeepLinks.newEntryIntent(context)`; `OnboardingViewModel` with `shouldImport(): Boolean`, `finish()` (calls `SettingsStore.setOnboardingDone()`).

- [ ] **Step 1: Write the failing tests**

- `DeepLinks.parse` maps each intent to its route (the editor for today, a Day, an entry, Home) and returns null for anything else.
- `shouldImport` is true on first run (no data, onboarding not done) and false after `finish()`.
- Instrumented: launching the new-entry intent opens the editor for today, both at cold start (`onCreate`) and while the app is running (`onNewIntent`). A deep link on first run skips onboarding and opens the editor.

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew testDebugUnitTest`
Expected: FAIL.

- [ ] **Step 3: Implement shortcut, tile and onboarding**

App shortcut ("New entry") and a quick-settings tile that deep-link to `EDITOR` for today. The tile launches with `startActivityAndCollapse(PendingIntent)` on API 34+ and `startActivityAndCollapse(Intent)` below. `MainActivity` routes deep links in one place, so Task 16 can hold them behind the lock. First-run onboarding offers "Import a backup" or "Start fresh"; otherwise the app opens on Home. "Import a backup" opens the Task 11 JSON import, with no mention of Writeaday or the converter.

- [ ] **Step 4: Run test to verify it passes**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: app shortcut, quick-settings tile and onboarding"
```

---

### Task 14a: Mood faces and the Dayline palette

Added 2026-12-05 at the user's request, after the new app icon (b71f985). It comes before the widgets, so they're built with the new faces. Mockups: `.superpowers/mockups/faces-and-palette.html` (style A, "brighter" discs) and `app-icon.html`.

**Files:**
- Create: `app/src/main/java/com/dayline/app/ui/mood/MoodFace.kt` (the face composable, drawn on a `Canvas`; no image assets)
- Modify: `ui/mood/MoodLevels.kt` (drop `emoji`; add the face colours), every user of `.emoji` (WeekStrip, NowPrompt, FaceFlight, HomeScreen, Timeline, DayScreen, SearchScreen, MoodScreen, MoodMix, MoodChoiceRow, EditorScreen, QuickMoodActivity), `ui/theme/{Color,Theme}.kt`, `ui/settings/SettingsStore.kt` (default `ColorTheme.DAYLINE`), `strings.xml`
- Test: `app/src/test/java/com/dayline/app/ui/mood/MoodFaceTest.kt` (shape data per level), `app/src/androidTest/java/com/dayline/app/ui/mood/MoodFaceTest.kt`, and the existing tests that look for emoji text

**Faces (one set for light and dark):**
- A filled disc with two eyes and a mouth, in the level's colours. Levels 1–5 are a frown, a slight frown, flat, a smile, and a wide smile with happy (arc) eyes. Drawn on a 24-unit grid: disc r 10.3; eyes r 1.15 at (9.1, 10.2) and (14.9, 10.2); stroke 1.5, round caps. Mouths:
  - 1: `M8.2 16.4 q3.8 -3.6 7.6 0`
  - 2: `M8.6 15.8 q3.4 -1.8 6.8 0`
  - 3: `M8.6 15.2 h6.8`
  - 4: `M8.4 14.4 q3.6 3 7.2 0`
  - 5: `M7.8 13.6 q4.2 5.2 8.4 0 z`, filled. Its eyes are `M7.9 10.4 q1.2 -1.4 2.4 0` and `M13.7 10.4 q1.2 -1.4 2.4 0`, stroked.
- Disc colours 1–5: `#FBCFC5 #FBD3A3 #F6E38A #CDEBA8 #B2EBD3`. Feature colours: `#B02E1A #C2610A #8A7300 #4F8A14 #13804A`. The same in both themes.
- `MoodFace(level, size, modifier)` has no text. Its accessible name is the level's name (`nameRes`), unless the caller hides it because a merged row already says the mood.
- Wherever the app drew an emoji as a picture (timeline nodes, the now prompt, the faces flight, the week strip, Day's mood, search results, the Mood screen's mix and its detail, the mood choice rows, the editor's mood row, the quick-mood sheet), it draws a `MoodFace` instead, at the size the emoji had. The Mood screen's charts and grid keep `MoodColors`.
- Wherever an emoji sat inside text (the check-in snackbar and toast, "the day mood stays", the delete-check-in question, the editor's mood option labels), the mood's **name** takes its place: "Checked in: Good, at 8:10 PM". No emoji is left anywhere in the app.

**Palette (`ColorTheme.DAYLINE`):**
- Light: primary `#2F5D62`, primaryContainer `#D3E6E4`, onPrimaryContainer `#0F3236`, secondary (sand) `#7A5C2E` with secondaryContainer `#F1DEBE`, tertiary (amber accent) `#A0661F` with tertiaryContainer `#F6DDB8`, background/surface `#F7F3EA`, surfaceContainerLowest `#FFFFFF`, surfaceContainerLow `#FBF8F1`, surfaceContainer `#FFFCF6`, surfaceContainerHigh `#F1EBDF`, surfaceContainerHighest `#EAE3D5`, onSurface `#1F1E1A`, onSurfaceVariant `#6E6A60`, outline `#8A8476`, outlineVariant `#DCD4C3`.
- Dark: primary `#A7D3D8`, onPrimary `#0C2F33`, primaryContainer `#1F4549`, onPrimaryContainer `#CFE8EB`, secondary `#D9B884` with secondaryContainer `#4E3E22`, tertiary `#F0B46A` with tertiaryContainer `#5A3E17`, background/surface `#121817`, surfaceContainerLowest `#0D1211`, surfaceContainerLow `#161D1C`, surfaceContainer `#1C2423`, surfaceContainerHigh `#222B2A`, surfaceContainerHighest `#2A3433`, onSurface `#ECE7DC`, onSurfaceVariant `#A2ABA8`, outline `#7C8784`, outlineVariant `#34403E`.
- Every other role (error, inverse, scrim) keeps its current value unless a contrast test fails, in which case adjust it and say so.
- `ColorTheme.DAYLINE` becomes the default. Wallpaper colours stay in Settings.
- Text box: a soft card, no border (mockup `text-input.html` B). The editor's `OutlinedTextField` becomes a `BasicTextField` on `surfaceContainer`, 14 dp corners, 12 dp padding, no label; "What's going on?" (was "What happened?") is the placeholder in `onSurfaceVariant` and the field's accessible label; cursor `primary`, text in the entry text style; the `entryText` tag, 200 dp minimum height and keyboard options stay.

- [ ] **Step 1: Write the failing tests**
- Each level's face has its disc and feature colours, mouth and eyes. Level 5 has arc eyes and a filled mouth, and the other levels have dot eyes.
- Every former emoji spot shows a `MoodFace` with the level's accessible name, and no node anywhere contains an emoji (sweep the screens' semantics text for emoji code points).
- Text messages use the mood's name ("Checked in: Good, at …").
- A fresh `AppSettings` has `colorTheme == DAYLINE`.
- The existing contrast tests pass with the new palette. Add pairs for the new containers and for each face's features on its disc (≥ 3:1, as graphics).

- [ ] **Step 2: Run tests to verify they fail**
- [ ] **Step 3: Implement**
- [ ] **Step 4: Run tests to verify they pass** (focused instrumented runs for now, user 2026-12-05)
- [ ] **Step 5: Commit** `feat: drawn mood faces and the Dayline palette`

---

### Task 14b: Quick drawers

Added 2026-12-05 at the user's request, after 14a. The "New entry" shortcut and the tile stop opening the app, and the mood dialog becomes a drawer.

**Quick-entry drawer** (`ui/quickentry/QuickEntryActivity`):
- Opened by the "New entry" app shortcut and the quick-settings tile. The reminder notification's tap is not included: it still opens the app's editor.
- A bottom-sheet drawer over whatever is on screen; the app's screens do not open. A new translucent activity hosting a Material 3 `ModalBottomSheet`, with `excludeFromRecents`, `taskAffinity=""`, `windowSoftInputMode="adjustResize"` and a transparent window background. It never brings the app's task forward. Closing the sheet finishes the activity.
- Content: only the journal text box (the editor's soft card: `surfaceContainer`, 14 dp corners, placeholder "What's going on?"), autofocused with the keyboard up as soon as the sheet opens, a **Save** button (disabled while the text is blank) and a quiet **More** text button beside it.
- Save: one entry for now (date and time from one clock reading), no mood, through the same `JournalRepository.addEntry` call the reminder's quick reply uses; then a "Saved" toast and close.
- More: opens `MainActivity` with the typed text carried over (`DeepLinks.newEntryIntent(context, text)`), and closes the drawer. The link's text extra survives `parse` and is cleared once handled, like the other links. `EditorViewModel` takes an initial text for a new entry; it counts as changed, so leaving the editor asks to discard.
- Dismissing with text (swipe down, Back, tap outside) asks "Discard this entry?" with Keep editing / Discard, the editor's own dialog (shared composable and strings). With no text it just closes.
- The editor's soft-card text field moves to a shared `ui/editor/EntryTextField.kt`, used by both editors.
- `res/xml/shortcuts.xml` and `DaylineTileService` target `QuickEntryActivity`. The "New entry" `DeepLinks` link to `MainActivity` stays: the reminder tap and More use it.
- No lock yet; Task 16 puts this drawer behind the lock gate.

**Mood drawer:** `QuickMoodActivity` (the "Check in mood" shortcut and the reminder's mood action; the widgets reuse it) becomes a small bottom-sheet drawer instead of the centred dialog. Same behaviour: five `MoodFace`s, a tap adds a check-in for now, a toast, close; dismissing writes nothing. Title "How are you feeling?".

**Tests:** unit: `DeepLinksTest` (new entry with text round-trips and is consumed once), `EditorViewModelTest` (initial text, counts as changed), `ShortcutsXmlTest` and `TileLaunchTest` (target `QuickEntryActivity`). Instrumented: `QuickEntryTest` (sheet with focused field and IME, Save disabled while blank, Save writes one entry and finishes, dismiss with text asks and Keep editing / Discard work, dismiss empty finishes, More starts `MainActivity` with the text), `QuickMoodSheetTest` (faces in a bottom sheet, tap writes one check-in, dismiss writes nothing).

Commit `feat: quick-entry and mood drawers over any screen`

---

### Task 14c: Nested pages slide in

Added 2026-12-05 at the user's request. It follows 14a (14b isn't written yet) and refines Task 9f's plain page fade.

- **Detail pages** are `Routes.DAY_PATTERN` and `Routes.SEARCH`. Opening one (from a tab, or Search to Day), the page fades in and slides in from the end side by a tenth of the container width (`slideIntoContainer(Start)`, so right-to-left mirrors); the page underneath only fades out.
- Going back from one (Back, Up, or a Back swipe), the detail page fades out sliding a tenth of the width towards the end, and the page underneath fades in.
- Every other change (tab switches, onboarding to Home) stays the plain `Motion.PAGE_MILLIS` fade.
- Detail transitions use `Motion.DETAIL_MILLIS` (200 ms) for the fade and the slide, with `Motion.spec` easing. `pageMotion(initialRoute, targetRoute, pop)` in `NavGraph.kt` picks `FADE`, `PUSH` or `POP`. With animations off the page is just there.
- Tests: `NavGraphTest` (`pageMotion`), `NavGraphUiTest` (the slide by hand-stepped clock, in and out, for Day and Search; at rest on the first frame with animations off).
- Commit `feat: day and search slide in a little as they fade`

---

### Task 14d: Week start setting

Added 2026-12-05 at the user's request ("I want to start on Monday").

- **Setting:** `weekStart` in `SettingsStore`/`AppSettings` (`WeekStart { SYSTEM, MONDAY, SUNDAY }`, default `SYSTEM`), a "Week starts on" dropdown in Settings, Appearance, after Timeline order ("Phone's setting", "Monday", "Sunday").
- **One resolver:** `WeekStart.firstDay(locale)` in `ui/calendar/MonthSupport.kt` (SYSTEM follows the locale's `WeekFields`). Every first-day-of-week use goes through it. `MainActivity` provides the setting as `LocalWeekStart`; Calendar and Mood read it with `currentFirstDay()` and key their view model on the resolved day, so a change shows the new layout at once (their period cursor starts again from today). Home's view model reads the setting as a flow.
- **Applies to:** the Calendar month grid, Week and Year, Mood's week, month and year, Home's week strip, and the date picker (its state is made with the same first day through the locale's `fw` keyword).
- **Home's strip is the current week**, from the first day of the week, not the last seven days. Days after today are plain cells: no mood, no pips, no click action, muted, described as the date plus "not yet". Today keeps its highlight.
- Tests: `WeekStartTest`, `SettingsStoreTest`, `SettingsViewModelTest`, `HomeViewModelTest`, `CalendarViewModelTest`; `SettingsScreenTest`, `HomeScreenTest`, `CalendarWeekStartTest`, `DatePickerWeekStartTest`.
- Commit `feat: week start setting (phone, Monday or Sunday)`

---

### Task 14e: Home swipes through the week

Added 2026-12-05 at the user's request.

- **Swipe:** on Home, a horizontal swipe on the timeline changes the day shown: right goes to the previous day, left to the next (mirrored in RTL). It is a horizontal `draggable` with a distance (56dp) or fling threshold, not a `HorizontalPager`, so the change is the same crossfade as tapping a day and it does not fight the timeline's vertical scroll.
- **Range:** only the days of the strip's week (from the week start setting), never past today. A swipe beyond either end does nothing: no wrap, no overscroll jump.
- **In place:** the header (big date and weekday), the timeline and the strip's highlight switch to the selected day; no navigation. The day's content and the header date crossfade in `Motion.PAGE_MILLIS`, and change at once with animations off.
- **Strip taps** select the day on Home and no longer open the Day screen (still reached from Calendar, Mood and Search). Future days stay unclickable. The selected cell carries the highlight (tinted with its mood); today's letter stays bold. There is no "Today" button: tapping today in the strip goes back.
- **Now prompt:** "How are you feeling now?" shows only when today is selected. An empty past day says "Nothing on this day" (the Calendar's string).
- **+ button:** while a past day is selected, + opens the editor for that day (backfill), as on Calendar; on today, today.
- **State:** `HomeViewModel.selectDay(date)`, with the selection in the `SavedStateHandle` (survives rotation; leaving the tab keeps it; a fresh start is on today). Past midnight, today selected follows the new today; a past day stays selected while it is still in the week.
- **Accessibility:** the strip's day taps are TalkBack's way to change the day; the timeline region also has "Previous day" / "Next day" custom actions.
- Tests: `HomeViewModelTest`; `HomeDaySwipeTest`, `HomeDayNavTest`, `NavGraphUiTest`, plus `HomeScreenTest`, `HomeTimelineTest`, `HomeMotionTest`, `FaceFlightTest`, `TabContentUnderBarTest` for the renamed parameters.
- Commit `feat: swipe or tap through this week's days on Home`

---

### Task 14f: Home day pager

Added 2026-12-05 at the user's request. Replaces Task 14e's crossfade with a real page slide. Task 14e's range, state, strip, now prompt, + button and accessibility rules stay unless changed here.

**Files:**
- Modify: `ui/home/HomeViewModel.kt` (each selectable day's timeline in `HomeUi`), `ui/home/HomeScreen.kt` (pager replaces the hand-written `draggable` in `DaySwipe` and the content `DayFade`)
- Test: `app/src/test/java/com/dayline/app/ui/home/HomeViewModelTest.kt`, `app/src/androidTest/java/com/dayline/app/ui/home/HomeDaySwipeTest.kt`; update `HomeScreenTest`, `HomeTimelineTest`, `HomeMotionTest`, `FaceFlightTest`, `HomeDayNavTest`, `TabContentUnderBarTest` as needed

**Behaviour:**
- **Pager:** a `HorizontalPager` holds this week's selectable days, from the first day of the week (week start setting) up to today. Page order follows the dates; RTL mirrors as the platform does. No pages after today, no wrap.
- **Drag:** the day follows the finger, the neighbouring day slides in beside it, and on release the pager snaps to a day (standard pager fling/snap). Dragging past either end does not move to a missing day.
- **Strip taps:** tapping a day animates the pager to it (`animateScrollToPage`), sliding past any days in between.
- **Header and highlight:** the big date header and the strip's highlight never change mid-drag. They switch to the day the pager is heading for as soon as the finger lifts (the pager's `targetPage` once it is no longer dragged), and at the start of a strip-tap slide, without waiting for the snap to finish. If a slide is retargeted, they follow the new target. The header date crossfades in `Motion.PAGE_MILLIS`; with animations off it changes at once. (Changed 2026-12-06 at the user's request: switching on `settledPage` felt slow.)
- **Animations off** (`Motion` / animator scale 0): strip taps and other selection changes jump to the page at once (`scrollToPage`).
- **One source of truth:** `HomeViewModel.selectDay` stays the only place the selection changes. The pager reports the page it settles on through `selectDay`; when the selection changes elsewhere (strip tap, TalkBack action, midnight rollover, restored state) the pager moves to it. No feedback loop and no double animation.
- **Content ready while dragging:** `HomeUi` carries each selectable day's timeline (`itemsByDate`, from the week query `HomeViewModel` already runs), so the neighbouring page shows its content during the drag, not after settle.
- **Inside a page:** vertical scrolling of the timeline keeps working. Today's page holds the now prompt ("How are you feeling now?") and FaceFlight's landing target; other days don't. An empty past day says "Nothing on this day"; empty today keeps its Task 6 layout. Today's page keeps its scroll-to-now behaviour (`ScrollToNowNode`/`KeepAtEnd`); each page keeps its own scroll state.
- **+ button:** opens the editor for the selected (settled) day, as in 14e.
- **Accessibility:** the timeline region keeps its label (dcb447c) and the "Previous day" / "Next day" custom actions; they call `selectDay` and the pager follows. Strip taps stay TalkBack's main way to change the day.

- [ ] **Step 1: Write the failing tests**
  - `HomeViewModelTest`: `itemsByDate` holds each selectable day's items (none for future days), updates when an entry or check-in changes on a non-selected day, and follows the week across midnight.
  - `HomeDaySwipeTest` (instrumented): a partial drag shows both days side by side (the neighbour's content is displayed mid-drag); a drag past half or a fling snaps to the neighbour, a short drag snaps back; no movement past today or before the week start; a strip tap several days away animates to that day and the header changes once settled; with animations off a strip tap jumps; TalkBack Previous/Next actions move the pager; vertical scroll still scrolls the timeline; the now prompt appears only on today's page; + after settling on a past day opens that day's editor.
- [ ] **Step 2: Run them and watch them fail.** `./gradlew testDebugUnitTest`, then the focused instrumented classes on the headless emulator.
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew ktlintCheck detekt lintDebug testDebugUnitTest` and focused `connectedDebugAndroidTest` runs of `HomeDaySwipeTest`, `HomeScreenTest`, `HomeTimelineTest`, `HomeMotionTest`, `FaceFlightTest`, `HomeDayNavTest`, `TabContentUnderBarTest`, `NavGraphUiTest`.
- [ ] **Step 5: Commit** `feat: slide between this week's days on Home with a pager`

---

### Task 15: Home screen widgets

Added 2026-11-28 at the user's request. Since 2026-12-05 it comes after the shortcut task (14), whose deep links it reuses. Since 2026-12-06 it runs after the app lock (16), whose gate and lock setting it uses. Five widgets, built with Jetpack Glance (`androidx.glance:glance-appwidget`, `glance-material3`; tests with `glance-appwidget-testing`).

**Files:**
- Create: `app/src/main/java/com/dayline/app/widget/{WriteWidget,MoodWidget,WeekWidget,TodayWidget,MoodWriteWidget,WidgetData,WidgetUpdater,WidgetTheme}.kt`, one `GlanceAppWidgetReceiver` per widget
- Create: `app/src/main/res/xml/widget_*.xml` (provider info: sizes, resize modes, previews)
- Modify: `AndroidManifest.xml` (receivers), `gradle/libs.versions.toml`, `app/build.gradle.kts`, `data/JournalRepository.kt` (call `WidgetUpdater` after writes)
- Test: `app/src/test/java/com/dayline/app/widget/*Test.kt`, `app/src/androidTest/java/com/dayline/app/widget/WidgetDeepLinkTest.kt`

**Interfaces:**
- Consumes: `JournalRepository`, `DayOverviewBuilder` (Task 3), `QuickMoodActivity` (Task 13), `DeepLinks` and its routing in `MainActivity` (Task 14), the Task 9a mood colours, the lock gate and the `SettingsStore` lock flag (Task 16).
- Produces: `WidgetData.load(today): WidgetSnapshot` (pure mapping, unit-tested), and `WidgetUpdater.refreshAll()`, called after every repository write, at midnight, and when the lock setting changes.

- [ ] **Step 1: Write the failing tests**

- **Deep links:** every widget tap fires a `DeepLinks` intent (Task 14). Instrumented: a widget's intents open the right screen (the editor for today, a Day, an entry, Home).
Look approved by the user on 2026-12-06 from the local mockup `.superpowers/mockups/widgets.html`; match it. Every "write" action in a widget opens the quick-entry drawer for today (`DeepLinks.quickEntryIntent`, gated by Task 16 like the shortcut and the tile).

- **Write icon:** the app's notebook page with a pencil, as in the mockup's `PEN` drawing: the icon's two pages (front `#F5EFE3`, the tilted page behind `#E8C99A`), three short wavy lines in `#2F5D62`, and a pencil writing the last line: a plain teal body and point (`#2F5D62`, in light and dark) with a sun-coloured eraser (`#E0A85A`); no band, no wood, no graphite, no outline. The drawing is centred in its box. Made as a vector drawable (`ic_widget_write.xml`).
- **Write (1x1):** the write icon on a `primaryContainer` tile.
- **Mood check-in (4x1):** today's effective mood on the left (a dashed empty circle when there is none) with "Today" under it, a thin divider, then the five faces spread across. A face adds a check-in for now, with no app launch, as in Task 13. The widget then shows the new mood.
- **Week strip (4x1):** the last seven days ending today: weekday letter, day number, the drawn mood face (a dashed empty circle when none) and an entry pip in the neutral pip colour. Today's cell has the highlight. Tapping a day opens that Day screen.
- **Today's entries (4x2, resizable):** a header with the big day number and "Sunday · December", and a round + (quick entry) on the right; then today's timeline: a thin line with small nodes, times, a small face for check-ins, first lines (one line, ellipsised; a check-in without text says "Checked in"). Tapping an entry opens it in the editor, and tapping the header opens Home. With no entries: "Nothing yet today" and a Write button (write icon + "Write").
- **Mood + write (1x2: one cell wide, two tall):** the top cell shows the app's drawn "Good" face (always the same, not today's mood) and opens the mood drawer (`QuickMoodActivity`) **without the lock gate**, like the reminder's mood action (USER 2026-12-06: it only writes and shows no data). The bottom cell is the write icon on `primaryContainer`. Resizable to 2x1 (mood and write side by side).
- **Mood (1x1, added 2026-12-06):** the "Good" face on a tile; opens the mood drawer without the lock gate. Resizable like Write.
- **Resizing (USER 2026-12-06):** Week strip 3–5 cells wide (still seven days); at 2 rows tall each day also shows its entry count. Write and Mood (1x1) grow to 2x1 or 2x2 with a label next to the icon ("Write", "Check in"). Mood + write can be 1x2 or 2x1. Today's entries stays freely resizable. The Mood check-in (4x1) stays fixed. Use Glance's responsive sizes so each size has a designed layout.
- **Faces:** the app's drawn `MoodFace` shapes and colours (`MoodLevels`), the same set in light and dark. Glance can't draw a Canvas, so render each level as a vector drawable (or bitmap) generated from the same shape data, with one test that the drawable's colours match `MoodLevels`.
- **Colours:** follow the app's colour theme setting (`SettingsStore`): the Dayline palette (widget background `surfaceContainer`, accent tiles `primaryContainer`, as in the mockup), or Material You (dynamic) on API 31+ when the user picked it.
- **Split:** two implementation passes on branch `task-15-widgets`. **15a:** the shared parts (`WidgetData`, `WidgetUpdater`, `WidgetTheme`, the face and write drawables, lock hiding, refresh on writes/midnight/lock change, Glance dependencies) plus Write, Mood check-in, and Mood + write. **15b:** Week strip and Today's entries. Each pass gets its own review.
- **Lock (Task 16 runs first since 2026-12-06):** **changed by the user on 2026-12-06: widgets always show their moods and text, whether or not the app lock is on** ("the lock protects the app"; hiding them even after unlocking was confusing). So there is no locked widget state and no "Open Dayline to see today". The quick mood actions (the check-in faces, the 1x1 mood and the mood half of Mood + write) work without unlocking. Widget taps that open the app go through Task 16's gate (instrumented: with the lock on, each widget intent shows the gate, then the right screen after unlock). The widget's mood faces still only write, with no app launch, and stay usable with the lock on (Task 13's rules). Tests: the widget gate cases are in `WidgetDeepLinkTest` and `DeepLinkThroughLockTest`; `WidgetLockTest` was removed with the lock hiding.
- **Freshness:** writing an entry or check-in in the app, the notification or a widget refreshes every widget. "Today" rolls over at midnight.
- **Look:** Material 3 colours via Glance (see Colours above), light and dark. Corners follow the system widget radius. Every widget has a preview in the picker, and every tappable element has a content description.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest`
Expected: FAIL.

- [ ] **Step 3: Implement.** The widgets read the database directly through the repository (no network, no extra storage), and Glance state holds no journal data. Screenshots: each widget on the home screen in light and dark.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit** `feat: home screen widgets`

---

### Task 16: App lock

Renumbered from 13 on 2026-12-05: the user moved the lock to just before cloud backup. On 2026-12-06 the user moved it ahead of the widgets: **Task 16 runs before Task 15** (numbers kept). The widgets don't exist yet, so their lock handling moved into Task 15. This task puts every way into the app that exists by then behind the lock: the reminder notification's tap (Task 10), the shortcut and the tile (Task 14), and the import and export pickers (Task 11). The quick-entry drawer (Task 14b), opened by the shortcut and the tile, must also go behind the lock gate. Keep the pending-deep-link handling general (any `DeepLinks` intent), so the widgets' taps go through the same gate with no extra lock code.

**Files:**
- Create: `app/src/main/java/com/dayline/app/lock/{AppLockManager,LockViewModel}.kt`
- Create: `app/src/main/java/com/dayline/app/ui/lock/LockScreen.kt`
- Modify: `MainActivity.kt` (show the lock gate before the nav host when enabled; hold a pending deep link while locked)
- Modify: `ui/settings/{SettingsViewModel,SettingsScreen}.kt` (the "App lock" and "Re-lock after" rows), the import/export picker launches (Settings and onboarding) and the exact-alarm settings launch (call `expectExternalActivity()` first)
- Test: `app/src/test/java/com/dayline/app/lock/AppLockManagerTest.kt`
- Test: `app/src/androidTest/java/com/dayline/app/ui/lock/LockScreenTest.kt`, `app/src/androidTest/java/com/dayline/app/lock/DeepLinkThroughLockTest.kt`

**Interfaces:**
- Consumes: `androidx.biometric.BiometricPrompt`, `SettingsStore`, `DeepLinks` and its routing in `MainActivity` (Task 14).
- Produces: `AppLockManager.isLocked(): StateFlow<Boolean>`, `AppLockManager.unlock(activity)`, `AppLockManager.canEnable(context): Boolean`, `AppLockManager.onBackground()`, `AppLockManager.onForeground()`, `AppLockManager.expectExternalActivity()` (called right before the app launches its own picker or system screen); `LockScreen` triggers the device-credential prompt. The enabled flag is read from and written to `SettingsStore` only; `AppLockManager` has no `setEnabled` of its own.

Settings gets an "App lock" row and a "Re-lock after" row: a single-choice dialog, shown only while the lock is on. `SettingsViewModel` gets `setLockEnabled(enabled)` and `setRelockAfter(value)`, round-tripped through `SettingsStore` and tested.

- [ ] **Step 1: Write the failing tests**

- `isLocked` is true at cold start when the lock is enabled, false when disabled.
- The prompt uses `DEVICE_CREDENTIAL` (no custom PIN); authenticators are `BIOMETRIC_WEAK or DEVICE_CREDENTIAL` below API 30 and `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` on API 30+.
- Enabling the lock does not prompt on the settings screen, and navigating between screens never locks.
- Re-lock period, tested with an injected `Clock` for each `RelockAfter` value:
  - `FIVE_MINUTES`: back after 4:59 → unlocked; back after 5:00 → locked.
  - `IMMEDIATELY`: any return from the background → locked.
  - `APP_RESTART`: a 1-hour background → unlocked; a new process → locked.
  - Changing the setting applies to the next background period.
- After `expectExternalActivity()`, returning from the import/export picker does not lock, even with `IMMEDIATELY`. The exemption covers that one return only.
- `canEnable` is false when `BiometricManager.canAuthenticate` reports no credential, and the Settings toggle stays off with an explanation.
- `lockEnabled` restored or transferred onto a device with no screen lock: the user is not locked out. The app opens and explains that the lock is inactive until a screen lock is set.
- **Every way in goes through the gate** (instrumented, with the lock on): the new-entry intent from the shortcut and the tile, the "Check in mood" shortcut's drawer, and the reminder notification's tap each show the gate first, then, after unlock, the right screen. The lock never swallows a deep link. With the lock off, each opens its screen directly.
- **Outside the lock:** the reminder's Write and mood actions still only write, with no app launch, and stay usable with the lock on (Task 13's rules).
- **Lock setting is observable:** the enabled flag is a `SettingsStore` flow that Task 15's widgets can watch to hide their data and refresh.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: FAIL.

- [ ] **Step 3: Implement the lock**

`LockScreen` shows a lock icon and calls `BiometricPrompt` with the API-dependent authenticators above (`BIOMETRIC_STRONG or DEVICE_CREDENTIAL` is unsupported on API 28–29). `MainActivity` (a `FragmentActivity`) shows the gate when `lockEnabled` is true and `isLocked` is true. `onBackground`/`onForeground` are driven by `ProcessLifecycleOwner`, so in-app navigation never counts as backgrounding. Opening a SAF picker or the exact-alarm settings screen does stop the app's activity. So every place the app launches one calls `expectExternalActivity()` first, which exempts the next return from re-locking. `onBackground` records the time, and `onForeground` locks when `relockAfter.minutes` is non-null and has elapsed. The prompt is never shown on navigation or settings. `FLAG_SECURE` is set whenever the lock is enabled (not only while locked), so the recents thumbnail never shows entries. A pending deep link (shortcut, tile, notification, and later the widgets) is held while locked and opened after unlock.

- [ ] **Step 4: Run tests to verify they pass**

Run: `./gradlew testDebugUnitTest connectedDebugAndroidTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add -A
git commit -m "feat: device-credential app lock"
```

---

### Task 16a: The reminder's Write opens the quick-entry drawer

Added 2026-12-06 at the user's request ("typing in the notification is a little cumbersome"). Runs after Task 16 and before Task 15.

**Files:**
- Modify: `reminder/ReminderActions.kt` (Write action), `ui/quickentry/QuickEntryActivity.kt` (lock rule by source), `AndroidManifest.xml`
- Delete: `reminder/QuickReplyReceiver.kt`, `app/src/test/java/com/dayline/app/reminder/QuickReplyReceiverTest.kt`, and strings or resources only they use
- Test: `app/src/test/java/com/dayline/app/reminder/ReminderActionsTest.kt` (create or extend), `app/src/androidTest/java/com/dayline/app/lock/DeepLinkThroughLockTest.kt`, the existing `QuickEntryTest`

**Behaviour:**
- The reminder's **Write** action no longer has an inline text box (`RemoteInput`). Tapping it opens the quick-entry drawer (`QuickEntryActivity`) for today, the same drawer the "New entry" shortcut and the tile open. The notification is dismissed when the drawer opens.
- The **mood** action is unchanged (it already opens the mood drawer).
- **Lock:** opened from the reminder's Write, the drawer does not ask for unlock, like the mood action. It shows no journal data. The drawer's "More" link into the full editor still goes through the lock gate, and the draft is carried over after unlock. Opened from the shortcut or the tile, the drawer stays behind the gate (Task 16). Mark the reminder's intent with its own action, `ReminderActions.ACTION_WRITE`, as Task 16 did with `ACTION_MOOD`. `QuickEntryActivity` is not exported, so only the app can set it.
- `QuickReplyReceiver`, its manifest entry and its tests are removed.

- [ ] **Step 1: Write the failing tests**
  - The Write action's `PendingIntent` targets `QuickEntryActivity` with `ACTION_WRITE` and has no `RemoteInput`.
  - With the lock on: the reminder's Write opens the drawer with no gate; saving writes the entry for today; "More" shows the gate, then the editor with the text after unlock. The shortcut's and tile's drawer still shows the gate first.
- [ ] **Step 2: Run them and watch them fail.**
- [ ] **Step 3: Implement.**
- [ ] **Step 4: Run** `./gradlew ktlintCheck detekt lintDebug testDebugUnitTest` and focused `connectedDebugAndroidTest` runs of `DeepLinkThroughLockTest`, `QuickEntryTest` and any reminder test touched.
- [ ] **Step 5: Commit** `feat: the reminder's Write opens the quick-entry drawer`

---

### Task 17: Opt-in Android cloud backup (run after Tasks 11 and 16)

**Goal:** a "Back up to Google account" setting, off by default, using Android's own Auto Backup. Needs its own detailed plan and on-device testing.

- A `BackupAgent` checks `cloudBackupEnabled` on every full backup and backs up nothing to the cloud when it is off. Phone-to-phone transfer is unaffected by the setting.
- Cloud backup is offered on Android 12+ only, and only when the backup can be encrypted with the screen lock (`disableIfNoEncryptionCapabilities`).
- The agent can run without `DaylineApp`, so it must not rely on the `ServiceLocator`. Confirm that at the current targetSdk.
- Back up the Room database in a consistent state, including its WAL files.
- The setting's text says that Android decides when backups run, that the limit is 25 MB, and that turning it off may not delete a copy already stored.
- Test on a device with `bmgr`: opted out backs up nothing; opted in backs up, and restores into a fresh install; transfer works with the setting off.

---

### Task 18: Landscape layouts

Added 2026-12-06 at the user's request ("the landscape layout could use improvement"); runs before Task 17. Mockup: `.superpowers/mockups/landscape.html`, with today's real landscape screenshots in `.superpowers/mockups/landscape-now/` (local, git-ignored). A phone on its side is about 800 × 360 dp: height is the scarce thing. Today the bottom bar takes about a quarter of it, Home's header scrolls away, Calendar and Mood show only their title, switch and stat cards, and the editor pushes the text box off screen.

Four passes on branch `task-18-landscape`, each reviewed. Portrait phones must look and behave exactly as before. Tablet and foldable extras (taller panes, the editor as a side panel, hinge and tabletop postures) and Settings are not in this task.

**One rule for the whole app (18a):**
- The layout is decided from the window, never from the device type or orientation, using Material 3's adaptive window size classes (`currentWindowAdaptiveInfo()`, `androidx.compose.material3.adaptive`; add the latest stable version to the catalog). **Wide layout** = width class at least medium (≥ 600 dp) **or** height class compact (< 480 dp). Everything else is today's layout.
- Expose it once (e.g. a `LocalAppLayout` / `AppLayout` value provided in `NavGraph`) so screens don't each read size classes.

**18a: navigation rail.**
- In the wide layout the notched bottom bar becomes a navigation rail on the left: the + button at its top (same action: the editor for the selected day, as the bar's + does today), then Today, Calendar, Mood, Settings with icons and labels, the selected tab highlighted as in the bar.
- The rail shows on the same destinations as the bar does today (`showsBottomBar`), and hides with the same rules (editor, Day, Search, lock, onboarding).
- Switching layouts (rotating, resizing) keeps the current tab, its back stack and its scroll state, and doesn't reopen or close the editor.
- Content no longer reserves bottom-bar space in the wide layout (`LocalBottomBarPadding` is zero there); it sits right of the rail, clear of the system bars and the display cutout.
- Tests: forced sizes (Compose test with a forced window size; no emulator rotation needed): portrait phone shows the bar and no rail; 800 × 360 and 840 × 900 show the rail and no bar; tab taps and + work from the rail; switching size keeps the tab and back stack. Existing UI tests that assume the bar stay green (update them only where they meant "the bar").

**18b: the editor in a short window.**
- When the window height class is compact (phone in landscape), the full editor (`EditorScreen`/`EditorDrawer`) uses a short layout: a slim top bar with back, the date and time, and Save; the mood chips and the check-in faces in a narrow column on the right; the text box fills all the remaining height and stays visible with the keyboard up (no field pushed off screen). Every editor feature stays reachable (date/time pickers, linked mood, new check-in, discard dialog).
- Tall windows keep today's editor.
- Tests: at 800 × 360 the text box is displayed, above the keyboard area, and typing keeps the caret visible; Save, mood chips and faces are reachable; portrait unchanged.

**18c: Home in two panes.**
- In the wide layout Home has two panes: on the left a fixed column with the big date header and the week strip (tapping a day still selects it; the search button stays with the header); on the right the day pager and its timeline at full height. The header never scrolls away in this layout.
- Everything from Tasks 14e/14f keeps working: swiping days, strip taps animating the pager, header and highlight following the target day, the now prompt only on today, FaceFlight landing on today's timeline, scroll-to-now, the TalkBack Previous/Next day actions and the timeline label.
- Tests: at 800 × 360 both panes are displayed and the header stays put while the timeline scrolls; a swipe in the right pane changes the day and the left header follows; FaceFlight lands; portrait unchanged.

**18d: Calendar and Mood in two panes.**
- In the wide layout Calendar and Mood each have a left column with the Week/Month/Year switch, the period title and arrows, and the stat cards (stacked), and the right pane gets the content: Calendar's grid (and the chosen day's entries below it, as today); Mood's trend and grid side by side, and the mood mix in the left column.
- Tests: at 800 × 360 the grid (Calendar) and the trend (Mood) are displayed without scrolling; switching period and paging still work; portrait unchanged.

**18e: tablets and foldables (added 2026-12-06 at the user's request, the cheap parts only).**
- Check every screen with the rail (Home, Calendar, Mood, Settings, Day, Search, the editor) at tablet and unfolded sizes, e.g. 840 × 900, 1280 × 800 and 840 × 700, and fix what looks off: pane proportions, content that stretches too wide (cap reading widths), and Calendar and Mood using the extra height (e.g. the chosen day's entries beside or under the grid).
- **Foldables:** read the fold with `androidx.window` (`WindowInfoTracker` / `FoldingFeature`; add the latest stable version). In book posture (a vertical fold that separates or occludes), two-pane screens split exactly at the fold so nothing sits across the hinge. In tabletop posture (a horizontal fold), no content sits across the fold (pad or split around it). Without a fold, nothing changes.
- Tests: forced tablet sizes (inject `AppLayout` as in 18b/18c) checking bounds; fold cases with the `androidx.window:window-testing` library (`WindowLayoutInfoPublisherRule` / a fake `FoldingFeature`), since there's no foldable emulator here.
- Not in this task: the editor as a side panel on tablets (backlog).

**Each pass:** tests first; `./gradlew ktlintCheck detekt lintDebug testDebugUnitTest` plus focused `connectedDebugAndroidTest` runs of the touched classes; real landscape screenshots on the emulator next to the mockup. Commits: `feat: navigation rail in wide windows`, `feat: the editor fits a landscape phone`, `feat: Home in two panes in wide windows`, `feat: Calendar and Mood in two panes in wide windows`, `feat: tablet sizes and fold-aware panes`.

---

### Task 19: Mood polish

Added 2026-12-06 at the user's request. Mockup: `.superpowers/mockups/polish-task19.html` (local). Two passes on branch `task-19-polish`, then one review of both (the user asked for one review).

**19a: the editor's mood, and two time-format fixes.**
- **Entry with a linked mood:** the editor's mood section shows only that mood (its face, its name and time) with a **Clear** button, instead of the day's check-in chips and the five new faces. Works in the tall editor and in 18b's short (landscape) layout. Keep it inside the self-contained `MoodSection`.
- **Clear:** shows the usual choices again (No mood selected, the day's other check-ins, five new faces) and a note "‹Mood› at ‹time› will be deleted when you save" with **Undo**, which restores the linked mood. On **Save**, the cleared check-in is deleted (whatever else is chosen: no mood, another check-in, or a new face); discarding the edit keeps it. The deletion and the entry update happen in one transaction.
- **New entries and entries without a mood:** unchanged.
- **Time format:** Settings → reminder time follows the phone's 24-hour switch (use `TimeOfDayFormatter` / `rememberTimeFormatter`, not `ofLocalizedTime`); the Today's entries widget re-reads the 24-hour switch on each render instead of keeping its formatter until the locale changes.
- Tests: unit (EditorViewModel: clear → save deletes the check-in and keeps the entry; clear → undo; clear → discard keeps it; clear → pick another check-in or a new face) and UI (linked mood row with Clear; after Clear the warning and Undo; short layout too); time format in 12- and 24-hour modes for Settings and the widget.
- Commit `feat: the editor shows an entry's mood with Clear, and times follow the 24-hour switch`.

**19b: day mood from the week strip, and the press highlight.**
- **Long press a day in Home's week strip** (today or a past day of the strip's week, in portrait and in the two-pane layout) opens the day-mood drawer, which reuses the existing mood drawer's sheet (`ui/quickmood/QuickMoodSheet.kt`) shown in-app over Home (not the separate `QuickMoodActivity`): title "‹Weekday›, ‹d› ‹Month›", the five faces, and a line saying where the day's mood comes from — "From its check-ins: ‹Mood›. Pick a face to set the day's mood yourself." when automatic, or "You set this day's mood. Its check-ins said ‹Mood›." when set by hand (omit the check-ins part when there are none). Picking a face sets the day mood (`setDayMood`) and closes; **Use check-ins** (only when set by hand) clears it (`clearDayMood`). A tap still just selects the day. TalkBack: the strip cell gets a "Set day mood" custom action doing the same.
- **Future days:** a long press shows a toast "You can't set a mood for a future day." and nothing else.
- **Press highlight:** every mood face that's a button (Home's now prompt, the editor's new-check-in faces, the Day screen, the mood drawers including the new day-mood one, the mood check-in widget if Glance allows) shows its pressed/hold highlight as a circle just around the face, not the whole cell; touch targets stay ≥ 48 dp. Prefer one shared modifier or component.
- Tests: long press opens the drawer with the right title/state; picking a face sets the day mood and the strip/Home show it; Use check-ins clears it; future-day long press shows the toast and no drawer; TalkBack action; the face buttons' indication is bounded to a circle (check via a shared component's test or semantics/bounds as practical).
- Commit `feat: set a day's mood from the week strip, and round press highlights on mood faces`.

**19c: the editor suggests only free check-ins (added 2026-12-06 at the user's request).**
- The editor's mood choices list only the day's check-ins that aren't tied to any entry. A check-in already linked to another entry is never offered (no more "· moves from another entry" chips, and no moving a check-in from one entry to another). The entry's own linked mood still shows through 19a's Clear row; after Clear, the cleared check-in isn't offered either (it will be deleted on save).
- Remove what becomes unused: the "moves from another entry" string(s), the `linkedElsewhere` flag and the move-on-attach path, unless something else still needs them (say so if it does).
- Tests: a day with a check-in linked to entry A — editing entry B doesn't offer it; free check-ins are offered; attaching a free one links it; existing editor tests updated where they relied on moving.
- Commit `feat: the editor offers only check-ins not tied to another entry`.

**19d (merged 2026-12-07):** the day-mood drawer highlights the day's effective mood instead of explaining it ("Use check-ins" only when set by hand); its title follows the locale's date order; the strip offers "Set day mood" once to TalkBack.

---

### Task 20: Calendar polish

Added 2026-12-07 at the user's request. One implementation pass (two if it grows), one review. Calendar code: `ui/calendar/` (CalendarScreen, MonthGrid, CalendarViewModel, CalendarPeriods), shared period pieces in `ui/common/`. Portrait, the two-pane layout (Task 18d) and tablets keep working.

- **Swipe between days:** the chosen day's section (its date heading and timeline under or beside the grid) can be swiped left/right to the next/previous day, like Home's day pager (Task 14f): the day follows the finger, the neighbour slides in, it snaps; RTL mirrored; no days after today. Moving to a day in another week/month moves the grid's period with it. The grid's selected day follows.
- **Jumps fade (Calendar only):** a change of more than one day (tapping a far day in the grid, the Today button, changing period) crossfades the day section in `Motion.PAGE_MILLIS` instead of sliding through the days in between; a one-day change (swipe, or tapping an adjacent day) slides. Animations off → instant. Home's strip is unchanged (it keeps sliding through days).
- **Day cell press highlight:** pressing/holding a day cell in the grid (Week, Month and Year views where cells are tappable) shows its indication in the same rounded shape and size as the selected-day indicator, not the whole rectangular cell; touch targets stay ≥ 48 dp.
- **Today button:** a "Today" text button next to the period arrows, shown only when the screen isn't on today's period or today isn't the chosen day; it moves the period and the chosen day to today (with the fade rule above). Hidden when already on today. Calendar only (not Mood, not Home).
- Tests: swipe to the neighbouring day (incl. across a month boundary moving the grid, and no day after today); far tap crossfades (no intermediate days composed), adjacent tap slides; Today shows/hides correctly and jumps; the cell indication is bounded to the indicator shape; two-pane layout too.
- Commit `feat: swipe between days in Calendar, fade on jumps, rounded day highlights and a Today button`.
- **Added in review (USER):** while dragging, the neighbouring day slides in beside the dragged one; the day block has TalkBack "Previous day"/"Next day" actions (no Next on today).

---

### Task 21: Quick entry drafts, keyboard timing, entry-count dots

Added 2026-12-08 at the user's request. One small pass, one review. Smallest complete change.

- **Drafts instead of "Discard?":** leaving the quick-entry drawer (`ui/quickentry/`) with text in it — swipe down, scrim, Back, or switching away from the app — keeps the text as a draft instead of asking "Discard these changes?". Reopening the drawer (from the shortcut, the tile or the reminder's Write) shows the draft in the text box with a **Clear** button that empties it and deletes the draft. Save and More work as now and delete the draft. Empty text leaves no draft. Store the draft with the existing `DraftStore` (one fixed id for the quick drawer, under `noBackupFilesDir`), not in settings.
- **Keyboard waits for the drawer:** when the drawer opens, focus the text box and show the keyboard only once the sheet has finished opening (its state settled at expanded/partially expanded), so the keyboard never covers the box mid-animation.
- **Entry-count dots:** a day's entry dots (Home's week strip and Calendar's grid, shared `MAX_PIPS` in `ui/home/WeekStrip.kt`): 1 entry → •, 2 → ••, 3 or more → ••+ (the row never gets wider than three dots). TalkBack text keeps stating the count.
- Tests: leaving with text keeps it and reopening restores it; Clear empties and deletes; Save/More delete the draft; empty text leaves none; keyboard shown only after the sheet settles; 1/2/3/5 entries draw •/••/••+/••+.
- Commit `feat: quick entry keeps a draft, waits for the drawer before the keyboard, and shows ••+ for busy days`.
- **Added in review:** a saved draft puts the drawer behind the lock gate on every path, the reminder's Write included (no draft: the reminder's Write stays ungated); the draft is read when the drawer is shown, so it survives a relock; the editor's draft pruning keeps the quick-entry draft.

---

### Task 22: Calendar swipe flash and audit fixes

Added 2026-12-08 at the user's request. Two passes (22a, 22b), one review. Smallest complete change.

**22a: the flash when swiping days in Calendar.** On a real phone, swiping between days in Calendar briefly shows older content. Reproduce it first on the emulator with a frame-by-frame test (paused clock: commit a swipe, step frames, assert no frame shows the previous day's entries or an empty/stale block where the new day should be), then fix the cause. Suspects: on commit the chosen day's items and its neighbours reload (the `beside` flow restarts per selection and first emits without neighbours; the "waiting for the period" gate keeps the old state; the `previewing` flag skips the slide-in). Also run the neighbour queries only for the Month body. Commit `fix: no flash of the old day when swiping in Calendar`.

**22b: audit fixes (2026-12-08 audit).**
1. Widget double tap: `WidgetCheckin.add` skips a check-in of the same level added in the last 2 seconds.
2. A restored editor choice is checked again after `load()` (the "picked check-in still offered?" check), falling back to No mood, so Save can't keep failing.
3. Month-year headings use the locale's order: `DateFormat.getBestDateTimePattern(locale, "LLLLy")` in `ui/common/DateHeaderParts.kt` (applied with ICU, as `TimeOfDayFormatter` does).
4. Delete `JournalRepository` methods only tests use: `allEntries`, `updateEntry`, `deleteEntry`, `deleteCheckin`, `findEntry`, `findCheckin`, `getDayMood`; move their tests to `saveEntry`, the `*Once` readers or the DAOs, keeping the same cases.
5. One source for the 1–5 mood range (`MoodLevels`) instead of the constants in `JournalRepository`, `JsonImporter`, `MoodStats`, `MoodColors`.
6. Build `./gradlew assembleRelease` once (no signing) and report whether R8 completes; fix only what breaks the build.
Commit `fix: audit fixes — widget double tap, restored editor choice, month order, dead repository methods, one mood range`.

---

### Task 23: Calendar's day swipe on HorizontalPager

Added 2026-12-09 at the user's request, after the grid/header still flickered on a phone when swiping to a day for the first time. Task 20 hand-built the swipe (`ui/calendar/DaySwipe.kt`, a `draggable`); replace it with Compose's `HorizontalPager`, the way Home's day pager does (`ui/home/HomeScreen.kt` `DayPager`, Task 14f), and delete the custom code. One pass, one review. Smallest complete change.

- **Pager:** pages are days, up to and including today (no future pages; page count from a fixed early start date to today, mapped by date). The page shown follows the chosen day; the chosen day follows the page the pager settles on (reuse Home's settle reporting, `restsOn`). Moving to a day in another week/month moves the grid's period. Drag, snap, fling, the neighbour sliding in and RTL come from the pager.
- **Jumps fade (kept from Task 20):** a change of more than one day (a far tap in the grid, the Today button, changing period) moves the pager without sliding through the days in between (`scrollToPage`) and crossfades the day section in `Motion.PAGE_MILLIS`; a one-day change slides. Animations off → instant.
- **Kept:** the Today button, the TalkBack "Previous day"/"Next day" actions, the rounded day-cell highlight, the two-pane layout and tablets, `CalendarSwipeFlashTest` passing (adapt it to the pager if needed).
- **The bug:** no frame where the month grid, the selected-day highlight, the stats or the header disappear or change to the wrong value while swiping to a day never visited before. A frame-by-frame test for this must fail on the current code.
- **Delete:** `DaySwipe.kt` and whatever only it used; keep the neighbour-day loading only if the pager's adjacent pages need it.
- Commit `refactor: Calendar's day swipe uses HorizontalPager`.

---

## Before the first Play Store release

"Dayline" and `com.dayline.app` are working names. These steps are blocking: the application ID is permanent once the app is published. Needs the user's decision; not part of the Task 1–17 run.

- [ ] Choose the final app name and application ID with the user. Check that the name is free on Play and the ID is not already taken.
- [ ] Rename in its own branch: `applicationId`, `namespace` and the Kotlin package, `app_name`, code names (`DaylineTheme`, `DaylineApp`, `DaylineTileService`, `DaylineShortcuts`), the export file name, and `AGENTS.md`.
- [ ] Keep the backup JSON format unchanged, so backups made under the old name still import.
- [ ] Move existing data: a new application ID installs as a separate app. Export a JSON backup from the old install, import it into the new one, and check the counts before uninstalling the old app.
- [ ] Run the full check and `connectedDebugAndroidTest`. Search the repo, ignoring case, for leftover `dayline` references.

---

## Self-Review

- **Spec coverage:** goals map to tasks — entries (2, 6), mood + day mood (2, 3, 6, 8), home/week strip (5), calendar (7), mood grid + trend (8), search (9), reminder (10, 13), JSON portability (11), Writeaday import via converter (12), shortcut/tile (14), widgets (15), lock (16), cloud backup (17). Non-goals are absent by design.
- **Step scan:** each step is one action; UI code is described by signature and test, not transcribed.
- **Type consistency:** `JournalRepository`, `SettingsStore`/`AppSettings`/`RelockAfter`/`ThemeMode`/`ColorTheme`, `MoodResolver`, `DayOverview`, `DayUi`, `MoodUi`, `Backup`/`ImportResult` are named identically across tasks. Settings exist only in `SettingsStore`. Day mood is set with `setDayMood(level: Int)` and cleared with `clearDayMood`.
- **Review Focus → tests:**
  - Empty states: Tasks 5, 6 (UI tests), 8 (all-null month), 9 (no match).
  - Day boundary: Task 2 (23:59/00:01), Task 5 (midnight rollover).
  - Auto day mood: Task 3.
  - One-to-one link: Task 2 (re-link, delete unlinks), Task 6 (`attachCheckin`).
  - Import with odd data: Task 11 (JSON).
  - Merge import: Task 11 (merge, idempotent re-import, conflicts keep existing data).
  - Lock: Task 16 (no prompt on settings, navigation, or picker return; every `RelockAfter` value; no credential).
  - Shortcut through the lock: Task 16 (instrumented deep-link tests for the shortcut, tile, widgets and notification).
  - Export round-trip: Task 11.
  - Reminder: Task 10 (boot re-arm, once per day).
- **Spec deviations:** listed in their own section, so the spec can be brought in line.
- **Proportion:** the plan is task-level; the code is not transcribed.
