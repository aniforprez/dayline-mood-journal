# Journal + Mood Implementation Plan

**Status (2026-12-09):** development is essentially complete. Tasks 1–16 and 18–23 are built, reviewed and merged (Task 23 in progress at the time of writing). Open: Task 17 (opt-in cloud backup), the final review, and the steps before the first Play Store release. The full per-task history is in git (`git log` and earlier versions of this file).

**Goal:** an Android journal + mood tracker that replaces Writeaday, local-first and free.

**Architecture:** native Kotlin + Jetpack Compose, Room for storage behind one repository, one ViewModel per screen, a single-activity nav host, settings in DataStore (`SettingsStore`), widgets in Jetpack Glance. No Realm dependency: Writeaday data came in once through a throwaway converter outside the repo, as a Dayline JSON backup.

**Spec:** `docs/superpowers/specs/2026-11-16-journal-mood-design.md`. Where they differ, the Spec Deviations below win.

## Global Constraints

- Package `com.dayline.app`, app name **Dayline** (both working names until the release rename).
- minSdk 26, compileSdk/targetSdk 37, bytecode JVM 17; latest stable Kotlin and AGP, bumped in their own `chore:` commits with the full check passing.
- No custom server, account, ads, subscription or network calls. Data leaves the device only through the user's JSON export, Android's opt-in cloud backup (Task 17) or Android's phone-to-phone transfer.
- Entry text is plain. Mood levels are `1..5` (`MoodLevels`), drawn as faces.
- Dates and times are `LocalDate`/`LocalTime` in the system zone at the moment of writing.
- Settings have one owner: `SettingsStore`.
- Full check before every commit: `./gradlew ktlintCheck detekt lintDebug testDebugUnitTest` (+ focused `connectedDebugAndroidTest`); run `ktlintFormat`/`lintFix` before hand-fixing lint.
- One branch per task off `main`, tests first, reviewed, then merged. Reuse platform or existing components before writing UI mechanics by hand.

## Spec Deviations

- **Settings** live in DataStore, not a `settings` table.
- **Reminder** uses AlarmManager (exact when allowed), re-armed on each fire and after reboot; not WorkManager.
- **Day mood:** clearing deletes the row (`level` non-null; no row = automatic from check-ins).
- **Day boundaries** use the system zone when written; the stored date never changes.
- **App lock** adds "Re-lock after" (immediately, 5 min, 15 min, app restart); it fails closed unless the phone has no screen lock at all.
- **JSON import merges** (duplicates skipped, existing data wins, re-import changes nothing).
- **Writeaday import** via an external converter producing a Dayline JSON backup.
- **Timelines:** Home and Day share one open timeline; a linked check-in appears only on its entry; Home's "How are you feeling now?" is a node at the end of today's timeline; a `timelineOrder` setting (oldest/newest first).
- **Home's strip** is the current week (week start setting), not the last seven days.
- **No donations.** **Export** uses the system "save to" picker.
- **Widgets always show data**, even with the app lock on (user decision); taps that open the app go through the lock.
- **Quick mood/entry from the reminder** skips the lock (they only write) — except when a quick-entry draft exists, which goes behind the lock.
- **Editor moods:** an entry's linked mood shows with Clear (deleted on save); the editor offers only check-ins not tied to another entry; check-ins never move between entries.

## Done

| Task | What it delivered |
|---|---|
| 1–4 | Scaffold and tooling; Room data layer; domain rules (day overview, effective mood); theme, settings store and navigation shell. |
| 5–9g | Home (week strip, today's timeline, now prompt), Day timeline and editor drawer, Calendar, Mood (grid, trend, mix), Search, style and motion passes, simple save, floating undo, editor polish. |
| 10–11 | Settings, themes and daily reminder; JSON export/import (merge). |
| 12 | Writeaday converter (outside the repo). |
| 13–14f | Reminder actions; shortcuts, tile, onboarding and deep links; drawn faces and Dayline palette; quick-entry and mood drawers; Day/Search transitions; week start setting; Home day pager. |
| 16, 16a | Device-credential app lock gating every way in; the reminder's Write opens the quick-entry drawer. |
| 15 | Glance widgets: Write, Mood, Mood check-in, Mood + write, Week strip, Today's entries; resizable; midnight refresh. |
| 18 | Adaptive layouts: navigation rail in wide windows, landscape editor, two-pane Home/Calendar/Mood, tablet sizes, fold-aware panes (RTL-safe). |
| 19 | Editor linked mood with Clear; day mood from a long press on the week strip; round press highlights; 24-hour time everywhere. |
| 20–21 | Calendar swipe between days with neighbour preview, fade on jumps, Today button; quick-entry drafts, keyboard after the drawer opens, ••+ for busy days. |
| 22–23 | Calendar swipe flash fix and audit fixes (widget double tap, restored editor choice, month order, dead code, one mood range, release build check); Calendar day swipe on `HorizontalPager`. |

## Open

### Task 17: Opt-in Android cloud backup

A "Back up to Google account" setting, off by default, using Android's own Auto Backup. Needs its own detailed plan, the user's decisions, and on-device testing.

- A `BackupAgent` checks `cloudBackupEnabled` on every full backup and backs up nothing to the cloud when it is off. Phone-to-phone transfer is unaffected.
- Offered on Android 12+ only, and only when the backup can be encrypted with the screen lock (`disableIfNoEncryptionCapabilities`).
- The agent can run without `DaylineApp`, so it must not rely on the `ServiceLocator`.
- Back up the Room database in a consistent state, including its WAL files.
- The setting says Android decides when backups run, the limit is 25 MB, and turning it off may not delete a copy already stored.
- Test with `bmgr`: opted out backs up nothing; opted in backs up and restores into a fresh install; transfer works with the setting off.

### Final review

One whole-app review, plus the deferred minor findings and the polish backlog kept in the local task ledger, and a full `connectedDebugAndroidTest` run.

### Before the first Play Store release

The application ID is permanent once published. Needs the user's decision.

- [ ] Choose the final app name and application ID; check both are free on Play.
- [ ] Rename on its own branch: `applicationId`, `namespace` and the Kotlin package, `app_name`, code names (`DaylineTheme`, `DaylineApp`, `DaylineTileService`, `DaylineShortcuts`), the export file name, and `AGENTS.md`.
- [ ] Keep the backup JSON format unchanged, so old backups still import.
- [ ] Move existing data: export from the old install, import into the new one, compare counts before uninstalling.
- [ ] Run the full check and `connectedDebugAndroidTest`; search the repo (ignoring case) for leftover `dayline`.
- [ ] Build the release variant and test export, import and every widget tap on a device (R8 can break reflection-based code).

### Backlog (not scheduled)

- The editor as a side panel on tablets.
- A Wear OS app (own plan; sync approach and check-in IDs to decide).
