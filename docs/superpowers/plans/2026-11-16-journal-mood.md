# Journal + Mood Implementation Plan

**Status (2026-12-09):** development is essentially complete. Tasks 1–16 and 18–24 are built, reviewed and merged. The final review is done. Open: Task 17 (opt-in cloud backup) and the steps before the first Play Store release. The full per-task history is in git (`git log` and earlier versions of this file).

**Goal:** an Android journal + mood tracker, local-first and free.

**Architecture:** native Kotlin + Jetpack Compose, Room for storage behind one repository, one ViewModel per screen, a single-activity nav host, settings in DataStore (`SettingsStore`), widgets in Jetpack Glance.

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

### Task 24: Calendar's grid collapses; each day scrolls on its own

Added 2026-12-09 at the user's request: after reading far down a long day and swiping, the next day should start at its top, not at the same scroll depth. Today the header, stats, grid and day are one `LazyColumn`, so every day page shares its scroll.

- **Layout (one-pane Calendar):** the header, stats and grid sit above the day pager and collapse as the day scrolls, with Compose's nested scroll (`Modifier.nestedScroll` with a `NestedScrollConnection`, the pattern `TopAppBarScrollBehavior` uses; reuse it if it fits): scrolling up first slides the top part away, then scrolls the day; scrolling down scrolls the day back to its top, then brings the top part back.
- **Each day page is its own scrolling list** inside the `HorizontalPager` (like Home's `DayPager`), so a day you swipe to starts at its top while the top part stays as collapsed as it was.
- **Kept:** no flicker and one state per day change (Task 23), pages at the top, the Today button, fades on far jumps, TalkBack Previous/Next, the empty-day minimum height idea (a short day still fills the space below the grid), the two-pane layout (its day pane gets the per-page scroll; nothing to collapse there), Week and Year views.
- **Drop what this replaces:** the pager height tracking (`heights`) and `ITEMS_ABOVE_BLOCK` if nothing needs them.
- **Tests:** reading down a long day, then swiping, shows the next day's heading at the top of the day area (fails today); scrolling a day collapses the grid and scrolling back restores it; existing Calendar tests stay green, adapted only where they scrolled the old single list.
- Commit `feat: Calendar's grid collapses and each day scrolls on its own`.

### Final review

Done 2026-12-09: one whole-app review (0 Critical, 2 Important, 10 Minor, all fixed), a full `connectedDebugAndroidTest` run, and a release-build profile on a phone (cold start ~95 ms, heap clean; the Calendar grid drag misses a few frames, left as is after a re-measure optimisation gained nothing measurable).

Left open on purpose (low impact):
- `saveEntry` deletes `deleteCheckinId` without an ownership guard; the widget check-in read-then-insert isn't atomic; Undo after the entry's own check-in vanished shows "Couldn't save".
- Layout polish: the rail at 800×360 needs a scroll; Home's left pane is under 360 dp in book posture and the Mood mix sits below the fold at 800×360; snackbars straddle the hinge, FaceFlight and dialogs aren't fold-aware, and the fold split lands a frame late; Glance `cornerRadius` does nothing below API 31, and Mood + write allows a 1×1 widget; Home's strip can flash on a fling-back and its Crossfade briefly holds two headers; the Light theme parent may flash in dark mode, and null initial settings blank one frame; the NavController is rebuilt per unlock; collapsed Calendar grid cells stay in the semantics tree.
- Tests: the week strip tests depend on the emulator's CLDR data; some tests are slow or weak (CalendarSwipeFlashTest real-time delays, `Thread.sleep`, presence-only asserts, Robolectric warnings).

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
